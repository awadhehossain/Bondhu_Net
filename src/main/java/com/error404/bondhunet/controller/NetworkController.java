package com.error404.bondhunet.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Full-page view of the mesh: this laptop, the UDP discovery status and every peer seen so far. */
@Controller
public class NetworkController {

    private final NetworkModel networkModel;

    public NetworkController(NetworkModel networkModel) {
        this.networkModel = networkModel;
    }

    @GetMapping("/network")
    public String network(Model model) {
        networkModel.addTo(model);
        return "network";
    }
}
