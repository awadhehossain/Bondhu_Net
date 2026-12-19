package com.error404.bondhunet.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final CsrfInterceptor csrfInterceptor;
    private final AuthInterceptor authInterceptor;
    private final AdminInterceptor adminInterceptor;
    private final ViewModelInterceptor viewModelInterceptor;

    public WebConfig(CsrfInterceptor csrfInterceptor, AuthInterceptor authInterceptor,
                     AdminInterceptor adminInterceptor, ViewModelInterceptor viewModelInterceptor) {
        this.csrfInterceptor = csrfInterceptor;
        this.authInterceptor = authInterceptor;
        this.adminInterceptor = adminInterceptor;
        this.viewModelInterceptor = viewModelInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 0. Every POST must carry this session's CSRF token
        registry.addInterceptor(csrfInterceptor)
                .excludePathPatterns("/css/**", "/js/**", "/fonts/**", "/img/**", "/favicon.svg", "/error");

        // 1. Logged in and not blocked
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/app/**", "/app", "/channels/**", "/notices/**", "/notices",
                        "/messages/**", "/network", "/network/**", "/admin", "/admin/**",
                        "/people", "/profile", "/profile/**", "/users/**",
                        "/api/messages/**", "/api/messages", "/api/peers", "/api/channels/**",
                        "/api/heartbeat");

        // 2. Admin only
        registry.addInterceptor(adminInterceptor)
                .addPathPatterns("/admin", "/admin/**");

        // 3. currentUser + theme for every page
        registry.addInterceptor(viewModelInterceptor)
                .excludePathPatterns("/css/**", "/js/**", "/fonts/**", "/img/**", "/favicon.svg");
    }
}
