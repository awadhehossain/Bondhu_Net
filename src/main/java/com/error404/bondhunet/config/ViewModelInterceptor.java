package com.error404.bondhunet.config;

import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.ThemeService;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

/**
 * Adds "currentUser", "theme" and "csrfToken" to every rendered page, including error pages,
 * so the top bar and the pixel theme switch always know their state, and JavaScript
 * can read the CSRF token from the csrf-token meta tag.
 */
@Component
public class ViewModelInterceptor implements HandlerInterceptor {

    private final UserService userService;
    private final ThemeService themeService;

    public ViewModelInterceptor(UserService userService, ThemeService themeService) {
        this.userService = userService;
        this.themeService = themeService;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                           Object handler, ModelAndView mav) {
        if (mav == null) {
            return; // JSON responses have no view
        }
        String viewName = mav.getViewName();
        if (viewName != null && viewName.startsWith("redirect:")) {
            return;
        }

        User user = null;
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SessionKeys.USER_ID) instanceof Long id) {
            user = userService.findById(id).orElse(null);
        }
        Theme theme = themeService.resolve(user, request);

        mav.addObject("currentUser", user);
        mav.addObject("theme", theme.css());
        mav.addObject("csrfToken", CsrfTokens.tokenFor(request));
    }
}
