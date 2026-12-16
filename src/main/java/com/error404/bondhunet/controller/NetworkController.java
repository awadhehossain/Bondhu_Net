package com.error404.bondhunet.controller;

import com.error404.bondhunet.sync.SyncService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Full-page view of the mesh: this laptop, discovery, sync and every peer seen so far. */
@Controller
public class NetworkController {

    private final NetworkModel networkModel;
    private final SyncService syncService;

    public NetworkController(NetworkModel networkModel, SyncService syncService) {
        this.networkModel = networkModel;
        this.syncService = syncService;
    }

    @GetMapping("/network")
    public String network(Model model) {
        networkModel.addTo(model);
        return "network";
    }

    /** "Sync now": one gossip round right away instead of waiting for the timer. */
    @PostMapping("/network/sync")
    public String syncNow(RedirectAttributes flash) {
        int started = syncService.syncNow();
        flash.addFlashAttribute("notice", started == 0
                ? "No laptop to sync with right now (none online, or already syncing)."
                : "Sync started with " + started + (started == 1 ? " laptop." : " laptops."));
        return "redirect:/network";
    }
}
