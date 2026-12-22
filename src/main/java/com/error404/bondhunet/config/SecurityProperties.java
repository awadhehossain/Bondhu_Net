package com.error404.bondhunet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * "bondhunet.security.*": the network key every laptop of one campus network shares, like a Wi-Fi
 * password. A laptop proves it knows the key (HMAC challenge-response) before any sync, and every
 * frame and UDP beacon carries an HMAC made with it. The key itself never travels.
 */
@ConfigurationProperties("bondhunet.security")
public record SecurityProperties(@DefaultValue(SecurityProperties.DEFAULT_KEY) String networkKey) {

    public static final String DEFAULT_KEY = "bondhunet-campus-key";
}
