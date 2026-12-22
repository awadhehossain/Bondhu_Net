package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.Peer;
import com.error404.bondhunet.entity.PeerStatus;
import com.error404.bondhunet.network.HelloPacket;
import com.error404.bondhunet.repository.PeerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Keeps the peers table up to date. Called by the discovery threads:
 * the MulticastListener thread records HELLOs and the PeerCleaner thread marks silent peers offline.
 * Each call runs in its own transaction, and node_id is UNIQUE, so the two threads cannot create duplicates.
 */
@Service
public class PeerService {

    private final PeerRepository peerRepository;
    /** nodeId -> online users in its last beacon; written by the UDP listener thread, read by web threads. */
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> onlineByNode =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** nodeId -> did its last beacon carry a valid HMAC (same network key)? */
    private final java.util.concurrent.ConcurrentHashMap<String, Boolean> beaconOkByNode =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** nodeId -> web port from its last beacon (failover). */
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> webPortByNode =
            new java.util.concurrent.ConcurrentHashMap<>();

    public PeerService(PeerRepository peerRepository) {
        this.peerRepository = peerRepository;
    }

    /** verified: the beacon's HMAC matches our network key. */
    @Transactional
    public void recordHello(HelloPacket hello, String ipAddress, boolean verified) {
        beaconOkByNode.put(hello.nodeId(), verified);
        Peer peer = peerRepository.findByNodeId(hello.nodeId()).orElseGet(Peer::new);
        peer.setNodeId(hello.nodeId());
        peer.setNodeName(trim(hello.nodeName()));
        peer.setIpAddress(ipAddress);
        peer.setTcpPort(hello.tcpPort());
        peer.setLastSeen(LocalDateTime.now());
        peer.setStatus(PeerStatus.ONLINE);
        peerRepository.save(peer);
        onlineByNode.put(hello.nodeId(), Math.max(0, Math.min(hello.onlineUsers(), 10_000)));
        if (hello.webPort() > 0 && hello.webPort() < 65_536) {
            webPortByNode.put(hello.nodeId(), hello.webPort());
        }
    }

    /** False when its beacon was signed with another network key: never synced with, shown as Rejected. */
    public boolean beaconVerified(Peer peer) {
        return beaconOkByNode.getOrDefault(peer.getNodeId(), false);
    }

    /** Where a browser opens that laptop, e.g. http://192.168.0.105:8080 (null if unknown or offline). */
    public String webUrl(Peer peer) {
        Integer port = webPortByNode.get(peer.getNodeId());
        if (port == null || peer.getStatus() != PeerStatus.ONLINE || peer.getIpAddress() == null
                || !beaconVerified(peer)) {
            return null; // browsers (and their resume tokens) only ever move to a verified laptop
        }
        String ip = peer.getIpAddress();
        return "http://" + (ip.contains(":") ? "[" + ip + "]" : ip) + ":" + port;
    }

    /** People using BondhuNet through that laptop, from its last HELLO beacon (0 when it's offline). */
    public int onlineUsers(Peer peer) {
        return peer.getStatus() == PeerStatus.ONLINE ? onlineByNode.getOrDefault(peer.getNodeId(), 0) : 0;
    }

    /** Marks peers OFFLINE when no HELLO arrived within the timeout. Returns how many changed. */
    @Transactional
    public int markStale(long timeoutMs) {
        LocalDateTime cutoff = LocalDateTime.now().minusNanos(timeoutMs * 1_000_000L);
        return peerRepository.markStalePeers(cutoff, PeerStatus.ONLINE, PeerStatus.OFFLINE);
    }

    @Transactional(readOnly = true)
    public List<Peer> all() {
        return peerRepository.findAllByOrderByStatusAscNodeNameAsc();
    }

    /** Online laptops to sync with (gossip picks from these). */
    @Transactional(readOnly = true)
    public List<Peer> online() {
        return peerRepository.findAll().stream()
                .filter(p -> p.getStatus() == com.error404.bondhunet.entity.PeerStatus.ONLINE)
                .toList();
    }

    /** Node ID -> laptop name, to show where a synced message came from. */
    @Transactional(readOnly = true)
    public java.util.Map<String, String> namesById() {
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (Peer p : peerRepository.findAll()) {
            names.put(p.getNodeId(), p.getNodeName());
        }
        return names;
    }

    @Transactional(readOnly = true)
    public long onlineCount() {
        return peerRepository.countByStatus(PeerStatus.ONLINE);
    }

    private static String trim(String name) {
        if (name == null || name.isBlank()) {
            return "Unnamed node";
        }
        return name.length() > 50 ? name.substring(0, 50) : name;
    }
}
