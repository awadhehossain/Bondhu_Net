package com.error404.bondhunet.config;

import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * /admin/** is for admins only. Runs after AuthInterceptor (so the user is logged in);
 * anyone else gets the 403 "not allowed" page, even if they type the URL by hand.
 */
@Component
public class AdminInterceptor implements HandlerInterceptor {

    private final UserService userService;

    public AdminInterceptor(UserService userService) {
        this.userService = userService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        HttpSession session = request.getSession(false);
        Object id = session == null ? null : session.getAttribute(SessionKeys.USER_ID);
        boolean admin = id instanceof Long userId
                && userService.findById(userId).map(u -> u.isAdmin() && !u.isBlocked()).orElse(false);
        if (!admin) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }
}
