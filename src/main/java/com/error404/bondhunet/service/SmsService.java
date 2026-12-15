package com.error404.bondhunet.service;

import com.error404.bondhunet.config.SmsProperties;
import com.error404.bondhunet.entity.OtpPurpose;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends the 6-digit codes to the user's phone by SMS, on its own small thread pool
 * ("bn-sms-1", "bn-sms-2"), so the sign-up and login pages never wait for the network.
 *
 * Why SMS: during an internet shutdown email can't arrive, but SMS still travels over the
 * mobile network. In "android-gateway" mode an Android phone on the same Wi-Fi sends the SMS
 * with its own SIM card, so this works with no internet at all.
 */
@Service
public class SmsService {

    private static final Logger log = LoggerFactory.getLogger(SmsService.class);

    private final SmsProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final ExecutorService pool;

    public SmsService(SmsProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        AtomicInteger count = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "bn-sms-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /** True when real SMS go out; false in dev mode (codes are printed in the console). */
    public boolean isEnabled() {
        return !props.isConsole();
    }

    public void sendCode(String phone, String code, OtpPurpose purpose, long validMinutes) {
        String text = "BondhuNet code: " + code + ". Use it to "
                + (purpose == OtpPurpose.REGISTER ? "finish sign-up" : "log in")
                + ". Valid " + validMinutes + " min. Don't share it.";

        if (!isEnabled()) {
            log.warn("[DEV MODE] SMS is off, so nothing was sent. {} code for {} is {}",
                    purpose == OtpPurpose.REGISTER ? "Sign-up" : "Login", phone, code);
            return;
        }
        pool.submit(() -> send(phone, text));
    }

    /** A plain message, e.g. "your Teacher account is approved". In dev mode it's only printed. */
    public void sendText(String phone, String text) {
        if (!isEnabled()) {
            log.warn("[DEV MODE] SMS is off, so nothing was sent. Message for {}: {}", phone, text);
            return;
        }
        pool.submit(() -> send(phone, text));
    }

    private void send(String phone, String text) {
        try {
            HttpResponse<String> response = props.isAndroidGateway()
                    ? sendViaAndroidGateway(phone, text)
                    : sendViaHttpGet(phone, text);
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Sent an SMS to {} ({}) on thread {}",
                        PhoneNumbers.mask(phone), props.mode(), Thread.currentThread().getName());
            } else {
                log.error("SMS gateway answered HTTP {} for {}: {}",
                        response.statusCode(), PhoneNumbers.mask(phone), response.body());
            }
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.error("Could not send the SMS to {}: {}. Is the gateway phone on the same Wi-Fi with "
                    + "Local Server on?", PhoneNumbers.mask(phone), reason);
        }
    }

    /**
     * "SMS Gateway for Android" local server:
     * POST http://PHONE_IP:8080/message, basic auth, {"message": "...", "phoneNumbers": ["+880..."]}
     */
    private HttpResponse<String> sendViaAndroidGateway(String phone, String text) throws Exception {
        String body = mapper.writeValueAsString(Map.of("message", text, "phoneNumbers", List.of(phone)));
        String credentials = props.gatewayUsername() + ":" + props.gatewayPassword();
        HttpRequest request = HttpRequest.newBuilder(URI.create(props.gatewayUrl()))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Authorization", "Basic "
                        + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** Online SMS provider: the configured URL with {phone} and {message} filled in. */
    private HttpResponse<String> sendViaHttpGet(String phone, String text) throws Exception {
        String url = props.httpUrl()
                .replace("{phone}", URLEncoder.encode(phone, StandardCharsets.UTF_8))
                .replace("{message}", URLEncoder.encode(text, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        pool.shutdown();
        pool.awaitTermination(3, TimeUnit.SECONDS);
    }
}
