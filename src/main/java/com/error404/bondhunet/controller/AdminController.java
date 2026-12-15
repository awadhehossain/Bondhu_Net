package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.AdminException;
import com.error404.bondhunet.service.AdminService;
import com.error404.bondhunet.service.StatsService;
import com.error404.bondhunet.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.function.Supplier;

/**
 * The admin panel. AdminInterceptor already let only admins in;
 * AdminService checks the rules again for every action.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;
    private final UserService userService;
    private final StatsService statsService;

    public AdminController(AdminService adminService, UserService userService, StatsService statsService) {
        this.adminService = adminService;
        this.userService = userService;
        this.statsService = statsService;
    }

    // ---------- Overview ----------

    @GetMapping
    public String overview(Model model) {
        model.addAttribute("stats", statsService.current());
        model.addAttribute("counts", adminService.counts());
        model.addAttribute("pending", adminService.pendingApprovals());
        model.addAttribute("recent", adminService.recentActions());
        model.addAttribute("tab", "overview");
        return "admin/index";
    }

    // ---------- Users ----------

    @GetMapping("/users")
    public String users(@SessionAttribute(SessionKeys.USER_ID) Long adminId,
                        @RequestParam(required = false, defaultValue = "") String q, Model model) {
        model.addAttribute("users", userService.search(q));
        model.addAttribute("q", q);
        model.addAttribute("allRoles", Role.values());
        model.addAttribute("meId", adminId);
        model.addAttribute("tab", "users");
        return "admin/users";
    }

    @PostMapping("/users/{id}/approve")
    public String approve(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                          @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.approve(admin(adminId), id));
    }

    @PostMapping("/users/{id}/reject")
    public String reject(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                         @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.reject(admin(adminId), id));
    }

    @PostMapping("/users/{id}/role")
    public String changeRole(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                             @RequestParam Role role, @RequestParam(required = false) String back,
                             RedirectAttributes flash) {
        return act(flash, back, () -> adminService.changeRole(admin(adminId), id, role));
    }

    @PostMapping("/users/{id}/block")
    public String block(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                        @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.setBlocked(admin(adminId), id, true));
    }

    @PostMapping("/users/{id}/unblock")
    public String unblock(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                          @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.setBlocked(admin(adminId), id, false));
    }

    // ---------- Helpers ----------

    private User admin(Long adminId) {
        return userService.findById(adminId).orElseThrow(() -> new AdminException("Please log in again."));
    }

    /** Runs one admin action, shows its result (or error) on the next page, and goes back. */
    static String act(RedirectAttributes flash, String back, Supplier<String> action) {
        try {
            flash.addFlashAttribute("notice", action.get());
        } catch (AdminException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + backTo(back);
    }

    static String backTo(String back) {
        if (back == null) {
            return "/admin/users";
        }
        return switch (back) {
            case "overview" -> "/admin";
            case "channels" -> "/admin/channels";
            default -> "/admin/users";
        };
    }
}
