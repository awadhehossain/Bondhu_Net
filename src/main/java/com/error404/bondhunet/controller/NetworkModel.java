package com.error404.bondhunet.controller;

import com.error404.bondhunet.entity.Peer;
import com.error404.bondhunet.network.DiscoveryService;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.PeerService;
import com.error404.bondhunet.sync.SyncService;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fills in the Network panel (this node, discovery, sync, peers). Used by the dashboard and /network. */
@Component
public class NetworkModel {

    private final PeerService peerService;
    private final NodeIdentity nodeIdentity;
    private final DiscoveryService discoveryService;
    private final SyncService syncService;
    private final com.error404.bondhunet.service.PresenceService presence;

    public NetworkModel(PeerService peerService, NodeIdentity nodeIdentity, DiscoveryService discoveryService,
                        SyncService syncService, com.error404.bondhunet.service.PresenceService presence) {
        this.presence = presence;
        this.peerService = peerService;
        this.nodeIdentity = nodeIdentity;
        this.discoveryService = discoveryService;
        this.syncService = syncService;
    }

    public void addTo(Model model) {
        List<Peer> peers = peerService.all();
        model.addAttribute("peers", peers);
        model.addAttribute("node", nodeIdentity);
        model.addAttribute("discoveryRunning", discoveryService.isRunning());
        model.addAttribute("discoveryStatus", discoveryService.getStatus());
        model.addAttribute("beaconIntervalMs", discoveryService.getBeaconIntervalMs());
        model.addAttribute("syncRunning", syncService.isRunning());
        model.addAttribute("syncStatus", syncService.getStatus());
        model.addAttribute("syncIntervalMs", syncService.getGossipIntervalMs());
        model.addAttribute("syncSent", syncService.getTotalSent());
        model.addAttribute("syncReceived", syncService.getTotalReceived());
        model.addAttribute("syncText", syncText(peers));
        // People using BondhuNet through this laptop, and through each other laptop (from its beacon)
        model.addAttribute("onlineHere", presence.count());
        Map<String, Integer> onlineByPeer = new HashMap<>();
        Map<String, String> trustByPeer = new HashMap<>();
        for (Peer p : peers) {
            onlineByPeer.put(p.getNodeId(), peerService.onlineUsers(p));
            trustByPeer.put(p.getNodeId(), syncService.trustOf(p));
        }
        model.addAttribute("onlineByPeer", onlineByPeer);
        // Peer verification: VERIFIED / REJECTED / CHECKING per laptop, and this laptop's key fingerprint
        model.addAttribute("trustByPeer", trustByPeer);
        model.addAttribute("keyFingerprint", syncService.networkKeyFingerprint());
        model.addAttribute("defaultNetworkKey", syncService.usesDefaultNetworkKey());
    }

    /** "4 s ago · sent 3, got 5" for each laptop we have synced with. */
    private Map<String, String> syncText(List<Peer> peers) {
        Map<String, String> text = new HashMap<>();
        long now = System.currentTimeMillis();
        for (Peer p : peers) {
            syncService.lastSync(p.getNodeId()).ifPresent(s -> {
                if (!s.ok() && s.at() == 0) {
                    text.put(p.getNodeId(), "couldn't connect");
                } else {
                    String when = Math.max(0, (now - s.at()) / 1000) + " s ago";
                    text.put(p.getNodeId(), s.ok() ? when + " · sent " + s.sent() + ", got " + s.received()
                            : "last ok " + when + " · now failing");
                }
            });
        }
        return text;
    }
}
