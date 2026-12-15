package com.error404.bondhunet.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.RequestDataValueProcessor;

import java.util.Map;

/**
 * Spring calls this for every Thymeleaf form with th:action, so each POST form gets
 * a hidden _csrf field automatically. GET forms (like the admin search) get none,
 * so the token never ends up in a URL.
 * The bean must be named "requestDataValueProcessor" for Spring to find it.
 */
@Component("requestDataValueProcessor")
public class CsrfFormFields implements RequestDataValueProcessor {

    private static final String SKIP = CsrfFormFields.class.getName() + ".skip";

    @Override
    public String processAction(HttpServletRequest request, String action, String httpMethod) {
        boolean post = httpMethod == null || !"get".equalsIgnoreCase(httpMethod);
        request.setAttribute(SKIP, !post);
        return action;
    }

    @Override
    public String processFormFieldValue(HttpServletRequest request, String name, String value, String type) {
        return value;
    }

    @Override
    public Map<String, String> getExtraHiddenFields(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(SKIP))) {
            request.removeAttribute(SKIP);
            return Map.of();
        }
        return Map.of(SessionKeys.CSRF_PARAM, CsrfTokens.tokenFor(request));
    }

    @Override
    public String processUrl(HttpServletRequest request, String url) {
        return url;
    }
}
