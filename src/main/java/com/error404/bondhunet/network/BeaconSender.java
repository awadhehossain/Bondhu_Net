package com.error404.bondhunet.network;

import com.error404.bondhunet.repository.MessageRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Scheduled every 3 seconds on the "bn-beacon" thread.
 * Sends one HELLO packet to the multicast group so every BondhuNet node on the Wi-Fi knows we exist.
 */
public class BeaconSender implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(BeaconSender.class);

    private final MulticastSocket socket;
    private final InetAddress group;
    private final int port;
    private final NodeIdentity self;
    private final MessageRepository messageRepository;
    private final ObjectMapper mapper;
    private final AtomicLong lastSentAt;
    private final java.util.function.IntSupplier onlineUsers;
    private final int webPort;
    private final com.error404.bondhunet.sync.PeerAuth auth;

    public BeaconSender(MulticastSocket socket, InetAddress group, int port, NodeIdentity self,
                        MessageRepository messageRepository, ObjectMapper mapper, AtomicLong lastSentAt,
                        java.util.function.IntSupplier onlineUsers, int webPort,
                        com.error404.bondhunet.sync.PeerAuth auth) {
        this.auth = auth;
        this.onlineUsers = onlineUsers;
        this.webPort = webPort;
        this.socket = socket;
        this.group = group;
        this.port = port;
        this.self = self;
        this.messageRepository = messageRepository;
        this.mapper = mapper;
        this.lastSentAt = lastSentAt;
    }

    @Override
    public void run() {
        // Catch everything: an exception escaping a scheduled task silently cancels all future runs.
        try {
            HelloPacket unsigned = new HelloPacket(HelloPacket.TYPE, self.getNodeId(), self.getNodeName(),
                    self.getTcpPort(), messageRepository.count(), onlineUsers.getAsInt(), webPort, null);
            HelloPacket hello = unsigned.signed(auth.beaconMac(unsigned));
            byte[] bytes = mapper.writeValueAsBytes(hello);
            socket.send(new DatagramPacket(bytes, bytes.length, group, port));
            lastSentAt.set(System.currentTimeMillis());
        } catch (Exception e) {
            log.warn("Could not send HELLO beacon: {}", e.getMessage());
        }
    }
}
