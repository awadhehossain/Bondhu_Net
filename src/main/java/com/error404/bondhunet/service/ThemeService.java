package com.error404.bondhunet.service;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;

import java.time.Duration;

/** Decides which theme a page renders with: the user's saved choice, else the guest cookie, else dark. */
@Service
public class ThemeService {

    public Theme resolve(User user, HttpServletRequest request) {
        if (user != null && user.getTheme() != null) {
            return user.getTheme();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (SessionKeys.THEME_COOKIE.equals(cookie.getName())) {
                    return Theme.parse(cookie.getValue());
                }
            }
        }
        return Theme.DARK;
    }

    public void writeCookie(Theme theme, HttpServletResponse response) {
        Cookie cookie = new Cookie(SessionKeys.THEME_COOKIE, theme.css());
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge((int) Duration.ofDays(365).toSeconds());
        response.addCookie(cookie);
    }
}
