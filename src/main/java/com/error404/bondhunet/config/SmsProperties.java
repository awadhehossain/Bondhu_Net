package com.error404.bondhunet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * "bondhunet.sms.*" settings: how the 6-digit codes reach the user's phone.
 *   console         - dev mode, the code is printed in the console
 *   android-gateway - an Android phone on the local Wi-Fi sends the SMS with its SIM (works with no internet)
 *   http-get        - an online SMS provider URL with {phone} and {message} placeholders
 */
@ConfigurationProperties(prefix = "bondhunet.sms")
public record SmsProperties(
        @DefaultValue("console") String mode,
        @DefaultValue("http://192.168.0.50:8080/message") String gatewayUrl,
        @DefaultValue("sms") String gatewayUsername,
        @DefaultValue("") String gatewayPassword,
        @DefaultValue("") String httpUrl) {

    public boolean isConsole() {
        return !isAndroidGateway() && !isHttpGet();
    }

    public boolean isAndroidGateway() {
        return "android-gateway".equalsIgnoreCase(mode == null ? "" : mode.trim());
    }

    public boolean isHttpGet() {
        return "http-get".equalsIgnoreCase(mode == null ? "" : mode.trim())
                && httpUrl != null && !httpUrl.isBlank();
    }
}
