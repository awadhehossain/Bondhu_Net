package com.error404.bondhunet.controller;

import com.error404.bondhunet.network.DiscoveryService;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.PeerService;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/** Fills in the Network panel (this node, discovery status, peers). Used by the dashboard and /network. */
@Component
public class NetworkModel {

    private final PeerService peerService;
    private final NodeIdentity nodeIdentity;
    private final DiscoveryService discoveryService;

    public NetworkModel(PeerService peerService, NodeIdentity nodeIdentity, DiscoveryService discoveryService) {
        this.peerService = peerService;
        this.nodeIdentity = nodeIdentity;
        this.discoveryService = discoveryService;
    }

    public void addTo(Model model) {
        model.addAttribute("peers", peerService.all());
        model.addAttribute("node", nodeIdentity);
        model.addAttribute("discoveryRunning", discoveryService.isRunning());
        model.addAttribute("discoveryStatus", discoveryService.getStatus());
        model.addAttribute("beaconIntervalMs", discoveryService.getBeaconIntervalMs());
    }
}
