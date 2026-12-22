package com.error404.bondhunet.network;

import com.error404.bondhunet.config.NetworkProperties;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.service.PeerService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.StandardSocketOptions;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * UDP peer discovery. Starts with Spring Boot and stops with it (SmartLifecycle).
 *
 * Threads it owns:
 *  - bn-multicast-listener : blocks on receive() for HELLO packets      (MulticastListener)
 *  - bn-beacon             : sends our HELLO every 3 s                   (BeaconSender)
 *  - bn-peer-cleaner       : marks peers OFFLINE after 15 s of silence   (PeerCleaner)
 */
@Component
public class DiscoveryService implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);

    private final NetworkProperties props;
    private final NodeIdentity self;
    private final PeerService peerService;
    private final MessageRepository messageRepository;
    private final ObjectMapper mapper;

    private final AtomicLong lastBeaconAt = new AtomicLong();
    private volatile boolean running;
    private volatile String status = "Not started";

    private MulticastSocket socket;
    private Thread listenerThread;
    private ScheduledExecutorService beaconExecutor;
    private ScheduledExecutorService cleanerExecutor;

    private final com.error404.bondhunet.service.PresenceService presence;

    private final int webPort;
    private final com.error404.bondhunet.sync.PeerAuth auth;

    public DiscoveryService(NetworkProperties props, NodeIdentity self, PeerService peerService,
                            MessageRepository messageRepository, ObjectMapper mapper,
                            com.error404.bondhunet.service.PresenceService presence,
                            @org.springframework.beans.factory.annotation.Value("${server.port:8080}") int webPort,
                            com.error404.bondhunet.sync.PeerAuth auth) {
        this.auth = auth;
        this.presence = presence;
        this.webPort = webPort;
        this.props = props;
        this.self = self;
        this.peerService = peerService;
        this.messageRepository = messageRepository;
        this.mapper = mapper;
    }

    @Override
    public synchronized void start() {
        if (!props.discovery().enabled()) {
            status = "Turned off in application.properties";
            log.info("UDP discovery is turned off");
            return;
        }
        NetworkProperties.Udp udp = props.udp();
        try {
            InetAddress group = InetAddress.getByName(udp.group());
            NetworkInterface netIf = chooseInterface(udp.networkInterface());

            socket = new MulticastSocket(udp.port()); // binds 0.0.0.0:port with SO_REUSEADDR
            socket.setTimeToLive(1);                  // stay on the local network
            socket.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true); // nodes on one laptop hear each other
            if (netIf != null) {
                socket.setNetworkInterface(netIf);
            }
            socket.joinGroup(new InetSocketAddress(group, udp.port()), netIf);

            running = true;
            status = "Listening on " + udp.group() + ":" + udp.port()
                    + (netIf != null ? " via " + netIf.getDisplayName() : "");

            listenerThread = Thread.ofPlatform()
                    .name("bn-multicast-listener")
                    .daemon(true)
                    .start(new MulticastListener(socket, self, peerService, mapper, () -> running, auth));

            beaconExecutor = Executors.newSingleThreadScheduledExecutor(named("bn-beacon"));
            beaconExecutor.scheduleAtFixedRate(
                    new BeaconSender(socket, group, udp.port(), self, messageRepository, mapper, lastBeaconAt,
                            presence::count, webPort, auth),
                    0, props.discovery().beaconIntervalMs(), TimeUnit.MILLISECONDS);

            cleanerExecutor = Executors.newSingleThreadScheduledExecutor(named("bn-peer-cleaner"));
            cleanerExecutor.scheduleWithFixedDelay(
                    new PeerCleaner(peerService, props.discovery().peerTimeoutMs()),
                    5, 5, TimeUnit.SECONDS);

            log.info("UDP discovery started: {}", status);
        } catch (IOException e) {
            running = false;
            status = "Unavailable: " + e.getMessage();
            log.warn("UDP discovery could not start ({}). The rest of BondhuNet keeps working.", e.getMessage());
            closeSocket();
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        closeSocket(); // unblocks receive() in the listener thread
        shutdown(beaconExecutor);
        shutdown(cleanerExecutor);
        if (listenerThread != null) {
            try {
                listenerThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        status = "Stopped";
        log.info("UDP discovery stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    public String getStatus() {
        return status;
    }

    public long getBeaconIntervalMs() {
        return props.discovery().beaconIntervalMs();
    }

    /** Milliseconds until the next HELLO beacon, used by the countdown ring on the dashboard. */
    public long getNextBeaconInMs() {
        if (!running || lastBeaconAt.get() == 0) {
            return getBeaconIntervalMs();
        }
        long elapsed = System.currentTimeMillis() - lastBeaconAt.get();
        return Math.max(0, getBeaconIntervalMs() - elapsed);
    }

    /** Uses the configured interface, or the first real Wi-Fi/Ethernet adapter with an IPv4 address. */
    private NetworkInterface chooseInterface(String configured) throws SocketException {
        if (configured != null && !configured.isBlank()) {
            NetworkInterface byName = NetworkInterface.getByName(configured.trim());
            if (byName != null) {
                return byName;
            }
            log.warn("Network interface '{}' not found; choosing one automatically", configured);
        }
        List<String> skip = List.of("virtual", "vmware", "hyper-v", "vethernet", "docker", "wsl", "loopback", "bluetooth");
        for (NetworkInterface nif : NetworkInterface.networkInterfaces().toList()) {
            String label = (nif.getName() + " " + nif.getDisplayName()).toLowerCase(Locale.ROOT);
            boolean looksVirtual = skip.stream().anyMatch(label::contains);
            boolean hasIpv4 = nif.inetAddresses().anyMatch(a -> a instanceof Inet4Address);
            if (nif.isUp() && !nif.isLoopback() && !nif.isVirtual() && nif.supportsMulticast()
                    && hasIpv4 && !looksVirtual) {
                return nif;
            }
        }
        log.warn("No Wi-Fi or Ethernet adapter found for multicast; letting the OS choose");
        return null;
    }

    private void closeSocket() {
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }

    private static void shutdown(ScheduledExecutorService executor) {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static java.util.concurrent.ThreadFactory named(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }
}
