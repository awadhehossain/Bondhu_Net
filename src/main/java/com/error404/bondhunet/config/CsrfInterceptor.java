package com.error404.bondhunet.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Set;

/**
 * Runs before every other interceptor. A POST, PUT, PATCH or DELETE must carry this session's
 * CSRF token (hidden _csrf field or X-CSRF-Token header), otherwise it gets 403:
 * JSON for /api/**, the pixel 403 page for normal pages.
 */
@Component
public class CsrfInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(CsrfInterceptor.class);
    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (request.getDispatcherType() == DispatcherType.ERROR || SAFE.contains(request.getMethod())) {
            return true;
        }
        if (CsrfTokens.matches(request)) {
            return true;
        }
        log.warn("Blocked {} {}: missing or wrong CSRF token (old page or another website)",
                request.getMethod(), request.getRequestURI());
        if (request.getRequestURI().startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"csrf\",\"message\":\"This page expired. Reload it and try again.\"}");
        } else {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
        return false;
    }
}
