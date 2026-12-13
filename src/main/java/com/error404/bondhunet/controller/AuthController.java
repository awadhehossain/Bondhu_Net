package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.LoginForm;
import com.error404.bondhunet.dto.RegisterForm;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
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

@Controller
public class AuthController {

    private static final List<String> DEPARTMENTS =
            List.of("CSE", "EEE", "Civil", "BBA", "Economics", "Pharmacy", "English", "Other");

    private final UserService userService;
    private final ThemeService themeService;

    public AuthController(UserService userService, ThemeService themeService) {
        this.userService = userService;
        this.themeService = themeService;
    }

    @ModelAttribute("departments")
    public List<String> departments() {
        return DEPARTMENTS;
    }

    @ModelAttribute("roles")
    public Role[] roles() {
        return Role.values();
    }

    // ---------- Register ----------

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("form", new RegisterForm());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterForm form, BindingResult errors,
                           HttpServletRequest request, HttpServletResponse response) {
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "mismatch", "The two passwords don't match.");
        }
        if (!errors.hasFieldErrors("studentId") && userService.studentIdTaken(form.getStudentId())) {
            errors.rejectValue("studentId", "taken", "This ID already has an account. Try logging in.");
        }
        if (form.getDepartment() != null && !DEPARTMENTS.contains(form.getDepartment())) {
            errors.rejectValue("department", "invalid", "Please choose a department from the list.");
        }
        if (errors.hasErrors()) {
            return "register";
        }

        // Keep the theme the visitor already picked on the landing page.
        Theme theme = themeService.resolve(null, request);
        User user = userService.register(form, theme);
        startSession(request, user);
        return "redirect:/app?welcome";
    }

    // ---------- Login / logout ----------

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String next, Model model) {
        model.addAttribute("form", new LoginForm());
        model.addAttribute("next", safeNext(next));
        return "login";
    }

    @PostMapping("/login")
    public String login(@Valid @ModelAttribute("form") LoginForm form, BindingResult errors,
                        @RequestParam(required = false) String next, Model model,
                        HttpServletRequest request, HttpServletResponse response) {
        model.addAttribute("next", safeNext(next));
        if (errors.hasErrors()) {
            return "login";
        }
        Optional<User> user = userService.authenticate(form.getStudentId(), form.getPassword());
        if (user.isEmpty()) {
            model.addAttribute("loginError", "That ID and password don't match. Try again.");
            return "login";
        }
        startSession(request, user.get());
        themeService.writeCookie(user.get().getTheme(), response);
        String target = safeNext(next);
        return "redirect:" + (target.isEmpty() ? "/app" : target);
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/";
    }

    private static void startSession(HttpServletRequest request, User user) {
        HttpSession session = request.getSession(true);
        request.changeSessionId(); // stops session-fixation attacks
        session.setAttribute(SessionKeys.USER_ID, user.getId());
    }

    /** Only allow redirects inside this site, e.g. "/app?channel=general". */
    private static String safeNext(String next) {
        if (next == null || !next.startsWith("/") || next.startsWith("//") || next.contains("\\")) {
            return "";
        }
        return next;
    }
}
