package com.error404.bondhunet.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * CSRF protection without Spring Security (synchronizer token pattern).
 * Each session gets one random token. Every form carries it as a hidden _csrf field
 * (added by {@link CsrfFormFields}) and JavaScript sends it in the X-CSRF-Token header.
 * {@link CsrfInterceptor} rejects a POST whose token doesn't match, so another website
 * can't make a logged-in browser post messages or admin actions.
 */
public final class CsrfTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private CsrfTokens() {
    }

    /** The session's token, created on first use. */
    public static String tokenFor(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        Object token = session.getAttribute(SessionKeys.CSRF_TOKEN);
        if (token instanceof String existing) {
            return existing;
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String fresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(SessionKeys.CSRF_TOKEN, fresh);
        return fresh;
    }

    /** True when the request carries the same token as its session (compared in constant time). */
    public static boolean matches(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(SessionKeys.CSRF_TOKEN) instanceof String expected)) {
            return false;
        }
        String sent = request.getHeader(SessionKeys.CSRF_HEADER);
        if (sent == null || sent.isBlank()) {
            sent = request.getParameter(SessionKeys.CSRF_PARAM);
        }
        return sent != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), sent.getBytes(StandardCharsets.UTF_8));
    }
}
