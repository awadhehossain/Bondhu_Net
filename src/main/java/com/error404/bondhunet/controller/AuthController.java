package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.AuthProperties;
import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.LoginForm;
import com.error404.bondhunet.dto.PendingAuth;
import com.error404.bondhunet.dto.RegisterForm;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.AuthFlowService;
import com.error404.bondhunet.service.Departments;
import com.error404.bondhunet.service.LoginCodeService;
import com.error404.bondhunet.service.AuthFlowService.VerifyOutcome;
import com.error404.bondhunet.service.PhoneNumbers;
import com.error404.bondhunet.service.SmsService;
import com.error404.bondhunet.service.ThemeService;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Optional;

/**
 * Sign-up and login with two-step verification:
 * form (step 1) -> /verify (step 2): the admin's campus code, or a 6-digit code sent by SMS,
 * whichever the admin chose. A university email is still required to create an account.
 */
@Controller
public class AuthController {


    private final UserService userService;
    private final ThemeService themeService;
    private final AuthFlowService authFlow;
    private final SmsService smsService;
    private final AuthProperties authProps;
    private final LoginCodeService loginCodes;
    private final com.error404.bondhunet.service.PresenceService presence;
    private final com.error404.bondhunet.service.ResumeTokenService resumeTokens;

    public AuthController(UserService userService, ThemeService themeService, AuthFlowService authFlow,
                          SmsService smsService, AuthProperties authProps, LoginCodeService loginCodes,
                          com.error404.bondhunet.service.PresenceService presence,
                          com.error404.bondhunet.service.ResumeTokenService resumeTokens) {
        this.presence = presence;
        this.resumeTokens = resumeTokens;
        this.userService = userService;
        this.themeService = themeService;
        this.authFlow = authFlow;
        this.smsService = smsService;
        this.authProps = authProps;
        this.loginCodes = loginCodes;
    }

    /** Login and sign-up pages mention the campus code, so nobody is surprised by step 2. */
    @ModelAttribute("campusMode")
    public boolean campusMode() {
        return loginCodes.campusMode();
    }

    @ModelAttribute("departments")
    public List<String> departments() {
        return Departments.ALL;
    }

    /** Student, CR and Teacher only: nobody can sign up as Admin. */
    @ModelAttribute("roles")
    public List<Role> roles() {
        return Role.signUpChoices();
    }

    @ModelAttribute("emailDomain")
    public String emailDomain() {
        return authProps.emailDomain();
    }

    // ---------- Sign-up, step 1 ----------

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("form", new RegisterForm());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterForm form, BindingResult errors,
                           HttpServletRequest request) {
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "mismatch", "The two passwords don't match.");
        }
        if (!errors.hasFieldErrors("email")) {
            if (!authProps.isUniversityEmail(form.getEmail())) {
                errors.rejectValue("email", "domain",
                        "Use your university email (ending in " + authProps.emailDomain() + ").");
            } else if (userService.emailTaken(form.getEmail())) {
                errors.rejectValue("email", "taken", "This email already has an account. Try logging in.");
            }
        }
        if (!errors.hasFieldErrors("phone")) {
            if (!PhoneNumbers.isValid(form.getPhone())) {
                errors.rejectValue("phone", "invalid", "Enter a Bangladeshi mobile number, e.g. 01712345678.");
            } else if (userService.phoneTaken(PhoneNumbers.normalize(form.getPhone()))) {
                errors.rejectValue("phone", "taken", "This number already has an account. Try logging in.");
            }
        }
        if (!errors.hasFieldErrors("studentId") && userService.studentIdTaken(form.getStudentId())) {
            errors.rejectValue("studentId", "taken", "This ID already has an account. Try logging in.");
        }
        if (form.getRole() != null && !Role.signUpChoices().contains(form.getRole())) {
            // Someone edited the form by hand to ask for Admin
            errors.rejectValue("role", "invalid", "Please choose Student, Class representative or Teacher.");
        }
        if (form.getDepartment() != null && !Departments.ALL.contains(form.getDepartment())) {
            errors.rejectValue("department", "invalid", "Please choose a department from the list.");
        }
        if (errors.hasErrors()) {
            return "register";
        }

        // Keep the theme the visitor already picked with the switch.
        Theme theme = themeService.resolve(null, request);
        authFlow.startRegistration(form, theme, request.getSession(true));
        return "redirect:/verify";
    }

    // ---------- Login, step 1 ----------

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String next,
                            @RequestParam(required = false) String blocked,
                            @RequestParam(required = false) String pending,
                            @RequestParam(required = false) String reset, Model model,
                            HttpServletRequest request) {
        model.addAttribute("form", new LoginForm());
        model.addAttribute("next", safeNext(next));
        if (blocked != null) {
            model.addAttribute("loginError", "You were logged out: your account was blocked by the admin.");
            HttpSession session = request.getSession(false);
            if (session != null && session.getAttribute(SessionKeys.BLOCKED_REASON) instanceof String reason) {
                model.addAttribute("blockReason", reason);
                session.removeAttribute(SessionKeys.BLOCKED_REASON);
            }
        }
        if (pending != null) {
            model.addAttribute("loginInfo",
                    "Your request is with the admin. You can log in here once it's approved.");
        }
        if (reset != null) {
            model.addAttribute("loginInfo", "Password changed. Log in with your new password.");
        }
        return "login";
    }

    @PostMapping("/login")
    public String login(@Valid @ModelAttribute("form") LoginForm form, BindingResult errors,
                        @RequestParam(required = false) String next, Model model,
                        HttpServletRequest request) {
        model.addAttribute("next", safeNext(next));
        if (errors.hasErrors()) {
            return "login";
        }
        Optional<User> user = userService.authenticate(form.getEmail(), form.getPassword());
        if (user.isEmpty()) {
            model.addAttribute("loginError", "That email and password don't match. Try again.");
            return "login";
        }
        if (user.get().isBlocked()) {
            model.addAttribute("loginError", "Login failed: this account was blocked by the admin.");
            model.addAttribute("blockReason", user.get().getBlockReason());
            return "login";
        }
        if (user.get().isPendingApproval()) {
            model.addAttribute("loginError", "Your " + user.get().getRequestedRole().getLabel()
                    + " account is waiting for admin approval. You can log in once it's approved.");
            return "login";
        }
        authFlow.startLogin(user.get(), safeNext(next), request.getSession(true));
        return "redirect:/verify";
    }

    // ---------- Step 2: the 6-digit code ----------

    @GetMapping("/verify")
    public String verifyPage(HttpServletRequest request, Model model) {
        Optional<PendingAuth> pending = authFlow.pending(request.getSession(false));
        if (pending.isEmpty()) {
            return "redirect:/login";
        }
        addVerifyModel(pending.get(), model);
        return "verify";
    }

    /** Plain-HTML fallback; with JavaScript on, the tiles call POST /api/otp/verify instead. */
    @PostMapping("/verify")
    public String verify(@RequestParam(name = "digit", required = false) String[] digits,
                         HttpServletRequest request, HttpServletResponse response, Model model) {
        String code = digits == null ? "" : String.join("", digits).replaceAll("\\s", "");
        VerifyOutcome outcome = authFlow.verify(request, code);
        if (outcome.ok()) {
            themeService.writeCookie(outcome.theme(), response);
            return "redirect:" + outcome.redirect();
        }
        if (outcome.redirect() != null) {
            return "redirect:" + outcome.redirect();
        }
        Optional<PendingAuth> pending = authFlow.pending(request.getSession(false));
        if (pending.isEmpty()) {
            return "redirect:/login";
        }
        addVerifyModel(pending.get(), model);
        model.addAttribute("codeError", outcome.message());
        return "verify";
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            if (session.getAttribute(SessionKeys.USER_ID) instanceof Long userId) {
                presence.forget(userId); // the dot leaves the network map at once
            }
            // This browser may no longer move to another laptop with its token (on every laptop, by sync)
            if (session.getAttribute(SessionKeys.RESUME_HASH) instanceof String hash) {
                resumeTokens.revoke(hash);
            }
            session.invalidate();
        }
        return "redirect:/";
    }

    private void addVerifyModel(PendingAuth pending, Model model) {
        model.addAttribute("maskedPhone", PhoneNumbers.mask(pending.phone()));
        model.addAttribute("isRegister", pending.isRegister());
        model.addAttribute("stepLabel", pending.purpose().getStepLabel());
        switch (pending.purpose()) {
            case REGISTER -> {
                model.addAttribute("backUrl", "/register");
                model.addAttribute("backText", "← Change my details");
            }
            case RESET_PASSWORD -> {
                model.addAttribute("backUrl", "/forgot-password");
                model.addAttribute("backText", "← Use a different email");
            }
            case CHANGE_PHONE -> {
                model.addAttribute("backUrl", "/profile/edit");
                model.addAttribute("backText", "← Back to my profile");
            }
            default -> {
                model.addAttribute("backUrl", "/login");
                model.addAttribute("backText", "← Back to login");
            }
        }
        model.addAttribute("resendIn", authFlow.secondsUntilResend(pending));
        model.addAttribute("smsEnabled", smsService.isEnabled());
        model.addAttribute("campusStep", pending.campus());
    }

    /** Only allow redirects inside this site, e.g. "/app?channel=general". */
    static String safeNext(String next) {
        if (next == null || !next.startsWith("/") || next.startsWith("//") || next.contains("\\")) {
            return "";
        }
        return next;
    }
}
