package com.error404.bondhunet.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final ViewModelInterceptor viewModelInterceptor;

    public WebConfig(AuthInterceptor authInterceptor, ViewModelInterceptor viewModelInterceptor) {
        this.authInterceptor = authInterceptor;
        this.viewModelInterceptor = viewModelInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/app/**", "/app", "/channels/**",
                        "/api/messages/**", "/api/messages", "/api/peers", "/api/channels/**");

        registry.addInterceptor(viewModelInterceptor)
                .excludePathPatterns("/css/**", "/js/**", "/fonts/**", "/img/**", "/favicon.svg");
    }
}
