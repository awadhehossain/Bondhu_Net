package com.error404.bondhunet.config;

import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Protected pages need a logged-in, unblocked user.
 * No session -> /login (pages) or 401 (JSON API).
 * Blocked by an admin -> the session is closed and the user goes to /login?blocked.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final UserService userService;
    private final com.error404.bondhunet.service.PresenceService presence;

    public AuthInterceptor(UserService userService, com.error404.bondhunet.service.PresenceService presence) {
        this.userService = userService;
        this.presence = presence;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        HttpSession session = request.getSession(false);
        Object id = session == null ? null : session.getAttribute(SessionKeys.USER_ID);
        if (id instanceof Long userId) {
            Optional<User> user = userService.findById(userId);
            if (user.isPresent() && !user.get().isBlocked() && !user.get().isPendingApproval()) {
                presence.touch(user.get(), request.getHeader("User-Agent")); // for the "online now" dots
                return true;
            }
            // Deleted, blocked or not approved: end the session.
            session.invalidate();
            if (user.isPresent() && user.get().isBlocked() && user.get().getBlockReason() != null) {
                // A fresh session carries the reason to the login page, once
                request.getSession(true).setAttribute(SessionKeys.BLOCKED_REASON, user.get().getBlockReason());
            }
            String target = user.isEmpty() ? "/login"
                    : user.get().isBlocked() ? "/login?blocked" : "/login?pending";
            return deny(request, response, target);
        }
        return deny(request, response, null);
    }

    private static boolean deny(HttpServletRequest request, HttpServletResponse response, String target)
            throws Exception {
        if (request.getRequestURI().startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Please log in first.\"}");
            return false;
        }
        if (target != null) {
            response.sendRedirect(target);
            return false;
        }
        String next = request.getRequestURI();
        if (request.getQueryString() != null) {
            next += "?" + request.getQueryString();
        }
        response.sendRedirect("/login?next=" + UriUtils.encode(next, StandardCharsets.UTF_8));
        return false;
    }
}
