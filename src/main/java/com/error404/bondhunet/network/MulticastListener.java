package com.error404.bondhunet.network;

import com.error404.bondhunet.service.PeerService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.MulticastSocket;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;

/**
 * Runs on its own thread ("bn-multicast-listener").
 * It blocks on socket.receive() until a HELLO packet arrives from another laptop,
 * then saves or refreshes that peer in MySQL. Closing the socket ends the loop.
 */
public class MulticastListener implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(MulticastListener.class);

    private final MulticastSocket socket;
    private final NodeIdentity self;
    private final PeerService peerService;
    private final ObjectMapper mapper;
    private final BooleanSupplier running;
    private final com.error404.bondhunet.sync.PeerAuth auth;

    public MulticastListener(MulticastSocket socket, NodeIdentity self, PeerService peerService,
                             ObjectMapper mapper, BooleanSupplier running, com.error404.bondhunet.sync.PeerAuth auth) {
        this.auth = auth;
        this.socket = socket;
        this.self = self;
        this.peerService = peerService;
        this.mapper = mapper;
        this.running = running;
    }

    @Override
    public void run() {
        log.info("Multicast listener started on thread {}", Thread.currentThread().getName());
        byte[] buffer = new byte[2048];
        while (running.getAsBoolean()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet); // blocks until a packet arrives
            } catch (IOException e) {
                if (running.getAsBoolean()) {
                    log.warn("Multicast receive failed: {}", e.getMessage());
                }
                break; // the socket was closed during shutdown
            }
            handle(packet);
        }
        log.info("Multicast listener stopped");
    }

    private void handle(DatagramPacket packet) {
        try {
            String json = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
            HelloPacket hello = mapper.readValue(json, HelloPacket.class);
            if (!hello.isValid() || self.getNodeId().equals(hello.nodeId())) {
                return; // ignore junk and our own beacon
            }
            // Kept even with a wrong HMAC, so the Network page can show it as "Rejected"; it is never synced with
            peerService.recordHello(hello, packet.getAddress().getHostAddress(), auth.checkBeacon(hello));
        } catch (Exception e) {
            log.debug("Ignored a bad packet: {}", e.getMessage());
        }
    }
}
