package com.error404.bondhunet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Locale;

/**
 * "bondhunet.auth.*" settings: who may register and how the 6-digit codes behave.
 * verification and campusCode are only the first-start defaults; after that the admin changes them
 * in Admin -> Overview (stored in app_settings and shared by sync).
 */
@ConfigurationProperties(prefix = "bondhunet.auth")
public record AuthProperties(
        @DefaultValue("uiu.ac.bd") String emailDomain,
        @DefaultValue("300") long otpTtlSeconds,
        @DefaultValue("30") long resendCooldownSeconds,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("campus") String verification,
        @DefaultValue("246810") String campusCode) {

    /** True for name@uiu.ac.bd and for department subdomains such as name@bscse.uiu.ac.bd. */
    public boolean isUniversityEmail(String email) {
        if (email == null) {
            return false;
        }
        String value = email.trim().toLowerCase(Locale.ROOT);
        int at = value.lastIndexOf('@');
        if (at <= 0 || at == value.length() - 1) {
            return false;
        }
        String host = value.substring(at + 1);
        String domain = emailDomain.trim().toLowerCase(Locale.ROOT);
        return host.equals(domain) || host.endsWith("." + domain);
    }
}
