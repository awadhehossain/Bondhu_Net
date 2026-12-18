package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.entity.BlockReason;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.VerificationMode;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.NotAllowedException;
import com.error404.bondhunet.service.AdminService;
import com.error404.bondhunet.service.LoginCodeService;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.Permissions;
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

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final ChannelService channelService;
    private final LoginCodeService loginCodes;

    public AdminController(AdminService adminService, UserService userService, StatsService statsService,
                           ChannelService channelService, LoginCodeService loginCodes) {
        this.loginCodes = loginCodes;
        this.adminService = adminService;
        this.userService = userService;
        this.statsService = statsService;
        this.channelService = channelService;
    }

    // ---------- Overview ----------

    @GetMapping
    public String overview(Model model) {
        model.addAttribute("stats", statsService.current());
        model.addAttribute("counts", adminService.counts());
        model.addAttribute("pending", adminService.pendingApprovals());
        model.addAttribute("recent", adminService.recentActions());
        model.addAttribute("login", loginCodes.settings());
        model.addAttribute("modes", VerificationMode.values());
        model.addAttribute("tab", "overview");
        return "admin/index";
    }

    // ---------- Login check: campus code or SMS code ----------

    @PostMapping("/login-check/mode")
    public String loginMode(@SessionAttribute(SessionKeys.USER_ID) Long adminId,
                            @RequestParam(required = false) VerificationMode mode, RedirectAttributes flash) {
        return act(flash, "overview", () -> loginCodes.setMode(admin(adminId), mode));
    }

    @PostMapping("/login-check/code")
    public String campusCode(@SessionAttribute(SessionKeys.USER_ID) Long adminId,
                             @RequestParam(required = false) String code, RedirectAttributes flash) {
        return act(flash, "overview", () -> loginCodes.setCampusCode(admin(adminId), code));
    }

    @PostMapping("/login-check/new-code")
    public String randomCampusCode(@SessionAttribute(SessionKeys.USER_ID) Long adminId, RedirectAttributes flash) {
        return act(flash, "overview", () -> loginCodes.newRandomCode(admin(adminId)));
    }

    // ---------- Users ----------

    @GetMapping("/users")
    public String users(@SessionAttribute(SessionKeys.USER_ID) Long adminId,
                        @RequestParam(required = false, defaultValue = "") String q, Model model) {
        model.addAttribute("users", userService.search(q));
        model.addAttribute("q", q);
        model.addAttribute("allRoles", Role.values());
        model.addAttribute("blockReasons", BlockReason.values());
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
                        @RequestParam(required = false) BlockReason reason,
                        @RequestParam(required = false) String note,
                        @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.block(admin(adminId), id, reason, note));
    }

    @PostMapping("/users/{id}/unblock")
    public String unblock(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                          @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.unblock(admin(adminId), id));
    }

    @PostMapping("/users/{id}/reset-password")
    public String resetPassword(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                                @RequestParam(required = false) String back, RedirectAttributes flash) {
        return act(flash, back, () -> adminService.resetPassword(admin(adminId), id));
    }

    // ---------- Channels ----------

    @GetMapping("/channels")
    public String channels(Model model) {
        List<Channel> channels = adminService.channels();
        model.addAttribute("channels", channels);
        model.addAttribute("messageCounts", channelService.messageCounts(channels));
        model.addAttribute("memberCounts", channelService.memberCounts(channels));
        model.addAttribute("tab", "channels");
        return "admin/channels";
    }

    @PostMapping("/channels/{id}/private")
    public String makePrivate(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                              RedirectAttributes flash) {
        return act(flash, "channels", () -> adminService.setPrivate(admin(adminId), id, true));
    }

    @PostMapping("/channels/{id}/public")
    public String makePublic(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                             RedirectAttributes flash) {
        return act(flash, "channels", () -> adminService.setPrivate(admin(adminId), id, false));
    }

    @PostMapping("/channels/{id}/code")
    public String resetCode(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                            RedirectAttributes flash) {
        return act(flash, "channels", () -> adminService.resetJoinCode(admin(adminId), id));
    }

    @PostMapping("/channels/{id}/delete")
    public String deleteChannel(@SessionAttribute(SessionKeys.USER_ID) Long adminId, @PathVariable Long id,
                                RedirectAttributes flash) {
        return act(flash, "channels", () -> adminService.deleteChannel(admin(adminId), id));
    }

    // ---------- Roles and their fixed tasks ----------

    @GetMapping("/roles")
    public String roles(Model model) {
        Map<Role, Set<Permissions.Task>> matrix = new EnumMap<>(Role.class);
        for (Role role : Permissions.matrixRoles()) {
            matrix.put(role, Permissions.tasksFor(role));
        }
        model.addAttribute("roles", Permissions.matrixRoles());
        model.addAttribute("tasks", Permissions.allTasks());
        model.addAttribute("matrix", matrix);
        model.addAttribute("tab", "roles");
        return "admin/roles";
    }

    // ---------- Helpers ----------

    private User admin(Long adminId) {
        return userService.findById(adminId).orElseThrow(() -> new NotAllowedException("Please log in again."));
    }

    /** Runs one admin action, shows its result (or error) on the next page, and goes back. */
    static String act(RedirectAttributes flash, String back, Supplier<String> action) {
        try {
            flash.addFlashAttribute("notice", action.get());
        } catch (NotAllowedException e) {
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
