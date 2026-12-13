package com.error404.bondhunet.controller;

import com.error404.bondhunet.service.StatsService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    private final StatsService statsService;

    public HomeController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/")
    public String landing(Model model) {
        model.addAttribute("stats", statsService.current());
        return "index";
    }
}
