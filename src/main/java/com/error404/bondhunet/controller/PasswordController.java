package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.PasswordForms;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.AuthFlowService;
import com.error404.bondhunet.service.LoginCodeService;
import com.error404.bondhunet.service.ProfileService;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Optional;

/**
 * Forgot password, in three steps (SMS mode):
 * 1. /forgot-password: the university email
 * 2. /verify: the 6-digit code texted to the phone on that account (same code tiles as login)
 * 3. /reset-password: a new password, allowed for 10 minutes after the code was accepted
 * In campus-code mode nothing can be texted, so the forgot page sends the user to the admin, who gives a
 * temporary password. Logging in with it leads to /reset-password too, and then straight into the app.
 */
@Controller
public class PasswordController {

    private final UserService userService;
    private final AuthFlowService authFlow;
    private final ProfileService profileService;
    private final LoginCodeService loginCodes;

    public PasswordController(UserService userService, AuthFlowService authFlow, ProfileService profileService,
                              LoginCodeService loginCodes) {
        this.loginCodes = loginCodes;
        this.userService = userService;
        this.authFlow = authFlow;
        this.profileService = profileService;
    }

    @ModelAttribute("campusMode")
    public boolean campusMode() {
        return loginCodes.campusMode();
    }

    @GetMapping("/forgot-password")
    public String forgotPage(@RequestParam(required = false) String expired, Model model) {
        model.addAttribute("form", new PasswordForms.Forgot());
        if (expired != null) {
            model.addAttribute("formError", "That took more than 10 minutes. Please start again (with a temporary password from the admin, just log in again).");
        }
        return "forgot";
    }

    @PostMapping("/forgot-password")
    public String forgot(@Valid @ModelAttribute("form") PasswordForms.Forgot form, BindingResult errors,
                         HttpServletRequest request) {
        if (loginCodes.campusMode()) {
            return "forgot"; // the page explains how the admin resets it
        }
        if (errors.hasErrors()) {
            return "forgot";
        }
        Optional<User> user = userService.findByEmail(form.getEmail());
        if (user.isEmpty()) {
            errors.rejectValue("email", "unknown", "No BondhuNet account uses this email.");
        } else if (user.get().isBlocked()) {
            String reason = user.get().getBlockReason();
            errors.rejectValue("email", "blocked", "This account was blocked by the admin."
                    + (reason == null ? "" : " Reason: " + reason));
        } else if (user.get().isPendingApproval()) {
            errors.rejectValue("email", "pending", "This account is still waiting for admin approval.");
        }
        if (errors.hasErrors()) {
            return "forgot";
        }
        authFlow.startPasswordReset(user.get(), request.getSession(true));
        return "redirect:/verify";
    }

    @GetMapping("/reset-password")
    public String resetPage(HttpServletRequest request, Model model) {
        if (resetUserId(request.getSession(false)) == null) {
            return "redirect:/forgot-password?expired";
        }
        model.addAttribute("form", new PasswordForms.NewPassword());
        model.addAttribute("forced", isForced(request.getSession(false)));
        return "reset";
    }

    @PostMapping("/reset-password")
    public String reset(@Valid @ModelAttribute("form") PasswordForms.NewPassword form, BindingResult errors,
                        HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        Long userId = resetUserId(session);
        if (userId == null) {
            return "redirect:/forgot-password?expired";
        }
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "mismatch", "The two passwords don't match.");
        }
        boolean forced = isForced(session);
        if (errors.hasErrors()) {
            model.addAttribute("forced", forced);
            return "reset";
        }
        profileService.resetPassword(userId, form.getPassword());
        session.removeAttribute(SessionKeys.RESET_USER_ID);
        session.removeAttribute(SessionKeys.RESET_UNTIL);
        session.removeAttribute(SessionKeys.RESET_FORCED);
        if (forced) {
            // Password + campus/SMS code were already checked at login; now the login finishes
            session.setAttribute(SessionKeys.USER_ID, userId);
            userService.findById(userId).ifPresent(u -> authFlow.loggedIn(u, session));
            return "redirect:/app";
        }
        return "redirect:/login?reset";
    }

    private static boolean isForced(HttpSession session) {
        return session != null && Boolean.TRUE.equals(session.getAttribute(SessionKeys.RESET_FORCED));
    }

    /** The user allowed to set a new password in this session, or null when there is none or it expired. */
    private static Long resetUserId(HttpSession session) {
        if (session == null || !(session.getAttribute(SessionKeys.RESET_USER_ID) instanceof Long userId)
                || !(session.getAttribute(SessionKeys.RESET_UNTIL) instanceof Long until)
                || System.currentTimeMillis() > until) {
            return null;
        }
        return userId;
    }
}
