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
 *   Step 1: the form is checked and a PendingAuth goes into the session. In SMS mode a 6-digit code is
 *           texted to the user's phone; in campus-code mode nothing is sent (everyone uses the admin's code).
 *   Step 2: the code is checked. Only then is the account created (sign-up) or the session started (login).
 * Forgot password and phone changes always use SMS codes; in campus-code mode the admin resets passwords.
 */
@Service
public class AuthFlowService {

    public static final String PENDING_KEY = "pendingAuth";

    /** How long a "set a new password" page stays open after the reset code was accepted. */
    private static final long RESET_WINDOW_MS = 10 * 60 * 1000L;

    public enum Status { VERIFIED, INVALID, EXPIRED, LOCKED, NO_SESSION, CONFLICT }

    public record VerifyOutcome(Status status, String title, String subtitle, String redirect,
                                String message, Theme theme) {
        public boolean ok() {
            return status == Status.VERIFIED;
        }
    }

    public enum ResendStatus { SENT, WAIT, NO_SESSION, NOT_NEEDED }

    public record ResendOutcome(ResendStatus status, long retryInSeconds) {
    }

    private final OtpService otpService;
    private final UserService userService;
    private final LoginCodeService loginCodes;
    private final int maxCampusTries;
    private final ResumeTokenService resumeTokens;

    public AuthFlowService(OtpService otpService, UserService userService, LoginCodeService loginCodes,
                           com.error404.bondhunet.config.AuthProperties props, ResumeTokenService resumeTokens) {
        this.resumeTokens = resumeTokens;
        this.otpService = otpService;
        this.userService = userService;
        this.loginCodes = loginCodes;
        this.maxCampusTries = props.maxAttempts();
    }

    // ---------- Step 1 ----------

    public void startRegistration(RegisterForm form, Theme theme, HttpSession session) {
        PendingAuth pending = PendingAuth.register(
                UserService.normalizeEmail(form.getEmail()),
                PhoneNumbers.normalize(form.getPhone()),
                form.getStudentId().trim(),
                form.getFullName().trim(),
                form.getDepartment(),
                StudentIds.batchOf(form.getStudentId()),
                form.getRole(),
                userService.hashPassword(form.getPassword()),
                theme);
        begin(pending, session, true);
    }

    public void startLogin(User user, String next, HttpSession session) {
        session.removeAttribute(SessionKeys.RESUME_USED);
        begin(PendingAuth.login(user.getId(), user.getEmail(), user.getPhone(), next), session, true);
    }

    /**
     * Failover: the browser came from a laptop that went off, with a valid resume token. The password
     * step is skipped; step 2 (campus code or SMS code) is still asked. The used token is revoked once
     * the login finishes.
     */
    public void startResume(User user, String next, String usedTokenHash, HttpSession session) {
        begin(PendingAuth.login(user.getId(), user.getEmail(), user.getPhone(), next), session, true);
        session.setAttribute(SessionKeys.RESUME_USED, usedTokenHash);
    }

    /** The session now belongs to this user: a fresh resume token for the browser's next move. */
    public void loggedIn(User user, HttpSession session) {
        Object used = session.getAttribute(SessionKeys.RESUME_USED);
        if (used instanceof String hash) {
            resumeTokens.revoke(hash);
            session.removeAttribute(SessionKeys.RESUME_USED);
        }
        resumeTokens.issue(user, session);
    }

    /**
     * Saves step 1 in the session. Sign-up and login use the campus code when the admin chose it;
     * otherwise (and always for password reset and phone change) a code is texted.
     */
    private void begin(PendingAuth pending, HttpSession session, boolean campusAllowed) {
        session.removeAttribute(SessionKeys.CAMPUS_TRIES);
        if (campusAllowed && loginCodes.campusMode()) {
            session.setAttribute(PENDING_KEY, pending.withCampusCode());
            return;
        }
        session.setAttribute(PENDING_KEY, pending);
        otpService.issue(pending.email(), pending.phone(), pending.purpose());
    }

    /** Forgot password: a code to the phone on the account. Nobody is logged in yet. */
    public void startPasswordReset(User user, HttpSession session) {
        begin(PendingAuth.resetPassword(user.getId(), user.getEmail(), user.getPhone()), session, false);
    }

    /** Logged-in user wants a new mobile number: the code goes to the NEW number. */
    public void startPhoneChange(User user, String newPhone, HttpSession session) {
        begin(PendingAuth.changePhone(user.getId(), user.getEmail(), newPhone), session, false);
    }

    public Optional<PendingAuth> pending(HttpSession session) {
        if (session != null && session.getAttribute(PENDING_KEY) instanceof PendingAuth pending) {
            return Optional.of(pending);
        }
        return Optional.empty();
    }

    public long secondsUntilResend(PendingAuth pending) {
        if (pending.campus()) {
            return 0;
        }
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

        if (pending.campus()) {
            VerifyOutcome wrong = checkCampusCode(pending, session, code);
            if (wrong != null) {
                return wrong;
            }
        } else {
            VerifyOutcome wrong = checkSmsCode(pending, code);
            if (wrong != null) {
                return wrong;
            }
        }

        switch (pending.purpose()) {
            case RESET_PASSWORD:
                return finishPasswordReset(pending, session);
            case CHANGE_PHONE:
                return finishPhoneChange(pending, session);
            default:
                break; // REGISTER or LOGIN below
        }
        return finishSignIn(pending, request, session);
    }

    private VerifyOutcome checkSmsCode(PendingAuth pending, String code) {
        OtpService.Result result = otpService.verify(pending.email(), pending.purpose(), code);
        switch (result) {
            case INVALID:
                return fail(Status.INVALID, "That code didn't match. Try again.", null);
            case EXPIRED:
                return fail(Status.EXPIRED, "This code has expired. Tap Resend for a new one.", null);
            case LOCKED:
                return fail(Status.LOCKED, "Too many wrong tries. Tap Resend for a new code.", null);
            default:
                return null; // VERIFIED
        }
    }

    /** null when the campus code is right; after too many wrong tries the user starts step 1 again. */
    private VerifyOutcome checkCampusCode(PendingAuth pending, HttpSession session, String code) {
        if (loginCodes.matches(code)) {
            session.removeAttribute(SessionKeys.CAMPUS_TRIES);
            return null;
        }
        int tries = session.getAttribute(SessionKeys.CAMPUS_TRIES) instanceof Integer n ? n + 1 : 1;
        if (tries >= maxCampusTries) {
            session.removeAttribute(PENDING_KEY);
            session.removeAttribute(SessionKeys.CAMPUS_TRIES);
            return fail(Status.LOCKED, "Too many wrong tries. Please start again.",
                    pending.isRegister() ? "/register" : "/login");
        }
        session.setAttribute(SessionKeys.CAMPUS_TRIES, tries);
        int left = maxCampusTries - tries;
        return fail(Status.INVALID, "That isn't the campus code. " + left + (left == 1 ? " try" : " tries")
                + " left.", null);
    }

    /** Sign-up or login passed step 2. */
    private VerifyOutcome finishSignIn(PendingAuth pending, HttpServletRequest request, HttpSession session) {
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
        if (user.isMustChangePassword()) {
            // The admin reset this password: a new one first, then the user is logged in
            session.setAttribute(SessionKeys.RESET_USER_ID, user.getId());
            session.setAttribute(SessionKeys.RESET_UNTIL, System.currentTimeMillis() + RESET_WINDOW_MS);
            session.setAttribute(SessionKeys.RESET_FORCED, Boolean.TRUE);
            return new VerifyOutcome(Status.VERIFIED, "One more step",
                    "The admin reset your password. Choose a new one to finish logging in.",
                    "/reset-password", null, user.getTheme());
        }
        session.setAttribute(SessionKeys.USER_ID, user.getId());
        loggedIn(user, session);
        return new VerifyOutcome(Status.VERIFIED, "You're verified", subtitle, redirect, null, user.getTheme());
    }

    public ResendOutcome resend(HttpSession session) {
        Optional<PendingAuth> found = pending(session);
        if (found.isEmpty()) {
            return new ResendOutcome(ResendStatus.NO_SESSION, 0);
        }
        PendingAuth pending = found.get();
        if (pending.campus()) {
            return new ResendOutcome(ResendStatus.NOT_NEEDED, 0);
        }
        OtpService.IssueResult result = otpService.issue(pending.email(), pending.phone(), pending.purpose());
        return new ResendOutcome(result.sent() ? ResendStatus.SENT : ResendStatus.WAIT, result.retryInSeconds());
    }

    /** Code accepted: for the next 10 minutes this session may set a new password (not logged in). */
    private VerifyOutcome finishPasswordReset(PendingAuth pending, HttpSession session) {
        session.removeAttribute(PENDING_KEY);
        Optional<User> user = userService.findById(pending.userId());
        if (user.isEmpty()) {
            return fail(Status.NO_SESSION, "This account no longer exists.", "/register");
        }
        session.setAttribute(SessionKeys.RESET_USER_ID, user.get().getId());
        session.setAttribute(SessionKeys.RESET_UNTIL, System.currentTimeMillis() + RESET_WINDOW_MS);
        return new VerifyOutcome(Status.VERIFIED, "Code accepted", "Now choose a new password.",
                "/reset-password", null, user.get().getTheme());
    }

    /** Code from the new number accepted: save it, if this is still the same logged-in user. */
    private VerifyOutcome finishPhoneChange(PendingAuth pending, HttpSession session) {
        session.removeAttribute(PENDING_KEY);
        Object loggedIn = session.getAttribute(SessionKeys.USER_ID);
        if (!pending.userId().equals(loggedIn)) {
            return fail(Status.NO_SESSION, "Please log in again to change your number.", "/login");
        }
        if (userService.phoneTaken(pending.phone())) {
            return fail(Status.CONFLICT, "Another account started using this number. Try a different one.",
                    "/profile/edit");
        }
        User user = userService.changePhone(pending.userId(), pending.phone());
        return new VerifyOutcome(Status.VERIFIED, "Number changed",
                "Your codes now go to " + PhoneNumbers.mask(user.getPhone()) + ".", "/profile", null, user.getTheme());
    }

    // ---------- Helpers ----------

    private static VerifyOutcome fail(Status status, String message, String redirect) {
        return new VerifyOutcome(status, null, null, redirect, message, null);
    }
}
