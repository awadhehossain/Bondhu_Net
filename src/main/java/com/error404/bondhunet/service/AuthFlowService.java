package com.error404.bondhunet.service;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.PendingAuth;
import com.error404.bondhunet.dto.RegisterForm;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Two-step verification for sign-up and login.
 *   Step 1: the form is checked, a 6-digit code is sent by SMS to the user's phone,
 *           and a PendingAuth goes into the session.
 *   Step 2: the code is checked. Only then is the account created (sign-up) or the session started (login).
 */
@Service
public class AuthFlowService {

    public static final String PENDING_KEY = "pendingAuth";

    public enum Status { VERIFIED, INVALID, EXPIRED, LOCKED, NO_SESSION, CONFLICT }

    public record VerifyOutcome(Status status, String title, String subtitle, String redirect,
                                String message, Theme theme) {
        public boolean ok() {
            return status == Status.VERIFIED;
        }
    }

    public enum ResendStatus { SENT, WAIT, NO_SESSION }

    public record ResendOutcome(ResendStatus status, long retryInSeconds) {
    }

    private final OtpService otpService;
    private final UserService userService;

    public AuthFlowService(OtpService otpService, UserService userService) {
        this.otpService = otpService;
        this.userService = userService;
    }

    // ---------- Step 1 ----------

    public void startRegistration(RegisterForm form, Theme theme, HttpSession session) {
        PendingAuth pending = PendingAuth.register(
                UserService.normalizeEmail(form.getEmail()),
                PhoneNumbers.normalize(form.getPhone()),
                form.getStudentId().trim(),
                form.getFullName().trim(),
                form.getDepartment(),
                form.getBatch().trim(),
                form.getRole(),
                userService.hashPassword(form.getPassword()),
                theme);
        session.setAttribute(PENDING_KEY, pending);
        otpService.issue(pending.email(), pending.phone(), pending.purpose());
    }

    public void startLogin(User user, String next, HttpSession session) {
        PendingAuth pending = PendingAuth.login(user.getId(), user.getEmail(), user.getPhone(), next);
        session.setAttribute(PENDING_KEY, pending);
        otpService.issue(pending.email(), pending.phone(), pending.purpose());
    }

    public Optional<PendingAuth> pending(HttpSession session) {
        if (session != null && session.getAttribute(PENDING_KEY) instanceof PendingAuth pending) {
            return Optional.of(pending);
        }
        return Optional.empty();
    }

    public long secondsUntilResend(PendingAuth pending) {
        return otpService.secondsUntilResend(pending.email(), pending.purpose());
    }

    // ---------- Step 2 ----------

    public VerifyOutcome verify(HttpServletRequest request, String code) {
        HttpSession session = request.getSession(false);
        Optional<PendingAuth> found = pending(session);
        if (found.isEmpty()) {
            return fail(Status.NO_SESSION, "Your sign-in timed out. Please start again.", "/login");
        }
        PendingAuth pending = found.get();

        OtpService.Result result = otpService.verify(pending.email(), pending.purpose(), code);
        switch (result) {
            case INVALID:
                return fail(Status.INVALID, "That code didn't match. Try again.", null);
            case EXPIRED:
                return fail(Status.EXPIRED, "This code has expired. Tap Resend for a new one.", null);
            case LOCKED:
                return fail(Status.LOCKED, "Too many wrong tries. Tap Resend for a new code.", null);
            default:
                break; // VERIFIED
        }

        User user;
        String subtitle;
        String redirect;
        if (pending.isRegister()) {
            if (userService.emailTaken(pending.email()) || userService.studentIdTaken(pending.studentId())
                    || userService.phoneTaken(pending.phone())) {
                session.removeAttribute(PENDING_KEY);
                return fail(Status.CONFLICT, "This email, phone or ID was just registered. Please log in.", "/login");
            }
            user = userService.createVerified(pending);
            if (user.isPendingApproval()) {
                // Teacher / CR: the request goes to the admin and nobody is logged in yet
                session.removeAttribute(PENDING_KEY);
                return new VerifyOutcome(Status.VERIFIED, "Request sent to the admin",
                        "Your " + user.getRequestedRole().getLabel() + " account is saved. You can log in "
                                + "as soon as the admin approves it, and we'll text you when that happens.",
                        "/login?pending", null, user.getTheme());
            }
            subtitle = "Welcome to BondhuNet, " + user.getFirstName() + ". Your account is ready.";
            redirect = "/app?welcome";
        } else {
            Optional<User> existing = userService.findById(pending.userId());
            if (existing.isEmpty()) {
                session.removeAttribute(PENDING_KEY);
                return fail(Status.NO_SESSION, "This account no longer exists.", "/register");
            }
            user = existing.get();
            subtitle = "Signed in as " + user.getFullName() + ".";
            redirect = pending.next() == null || pending.next().isEmpty() ? "/app" : pending.next();
        }

        session.removeAttribute(PENDING_KEY);
        request.changeSessionId(); // new session id after login stops session-fixation attacks
        session.setAttribute(SessionKeys.USER_ID, user.getId());
        return new VerifyOutcome(Status.VERIFIED, "You're verified", subtitle, redirect, null, user.getTheme());
    }

    public ResendOutcome resend(HttpSession session) {
        Optional<PendingAuth> found = pending(session);
        if (found.isEmpty()) {
            return new ResendOutcome(ResendStatus.NO_SESSION, 0);
        }
        PendingAuth pending = found.get();
        OtpService.IssueResult result = otpService.issue(pending.email(), pending.phone(), pending.purpose());
        return new ResendOutcome(result.sent() ? ResendStatus.SENT : ResendStatus.WAIT, result.retryInSeconds());
    }

    // ---------- Helpers ----------

    private static VerifyOutcome fail(Status status, String message, String redirect) {
        return new VerifyOutcome(status, null, null, redirect, message, null);
    }
}
