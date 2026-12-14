package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.OtpPurpose;
import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends the 6-digit codes by email on its own small thread pool ("bn-mail-1", "bn-mail-2"),
 * so a slow SMTP server never makes the sign-up or login page wait.
 *
 * Dev mode (bondhunet.mail.enabled=false, or no spring.mail.host): nothing is sent and the
 * code is printed in the console, so the app can be demoed with no internet.
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final boolean enabled;
    private final String from;
    private final ExecutorService pool;

    public MailService(ObjectProvider<JavaMailSender> mailSender,
                       @Value("${bondhunet.mail.enabled:false}") boolean enabled,
                       @Value("${bondhunet.mail.from:BondhuNet <no-reply@bondhunet.local>}") String from) {
        this.mailSender = mailSender;
        this.enabled = enabled;
        this.from = from;
        AtomicInteger count = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "bn-mail-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /** True when real emails go out; false in dev mode. */
    public boolean isEnabled() {
        return enabled && mailSender.getIfAvailable() != null;
    }

    public void sendCode(String to, String code, OtpPurpose purpose, long validMinutes) {
        if (!isEnabled()) {
            log.warn("[DEV MODE] Email is off, so nothing was sent. {} code for {} is {}",
                    purpose == OtpPurpose.REGISTER ? "Sign-up" : "Login", to, code);
            return;
        }
        pool.submit(() -> send(to, code, purpose, validMinutes));
    }

    private void send(String to, String code, OtpPurpose purpose, long validMinutes) {
        try {
            JavaMailSender sender = mailSender.getObject();
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(code + " is your BondhuNet code");
            helper.setText(plainText(code, purpose, validMinutes), html(code, purpose, validMinutes));
            sender.send(message);
            log.info("Sent a {} code to {} on thread {}", purpose, to, Thread.currentThread().getName());
        } catch (Exception e) {
            log.error("Could not send the code email to {}: {}", to, e.getMessage());
        }
    }

    private static String action(OtpPurpose purpose) {
        return purpose == OtpPurpose.REGISTER ? "finish creating your account" : "log in";
    }

    private static String plainText(String code, OtpPurpose purpose, long minutes) {
        return "Your BondhuNet code is " + code + ".\n\n"
                + "Enter it to " + action(purpose) + ". It works for " + minutes + " minutes.\n"
                + "If you didn't ask for this, you can ignore this email.";
    }

    private static String html(String code, OtpPurpose purpose, long minutes) {
        StringBuilder digits = new StringBuilder();
        for (char c : code.toCharArray()) {
            digits.append("<td style=\"width:44px;height:52px;background:#26243A;border:1px solid #34314A;"
                    + "border-radius:12px;color:#F2F1F7;font:600 24px Arial,sans-serif;text-align:center\">")
                    .append(c).append("</td><td style=\"width:8px\"></td>");
        }
        return "<div style=\"background:#0B0A10;padding:32px 16px;font-family:Arial,sans-serif\">"
                + "<div style=\"max-width:420px;margin:0 auto;background:#1C1B2B;border:1px solid #34314A;"
                + "border-radius:24px;padding:32px;text-align:center\">"
                + "<div style=\"color:#8B7CF6;font-weight:700;font-size:18px;margin-bottom:18px\">BondhuNet</div>"
                + "<div style=\"color:#F2F1F7;font-size:20px;font-weight:600;margin-bottom:6px\">Your verification code</div>"
                + "<div style=\"color:#9A97AD;font-size:14px;margin-bottom:22px\">Enter it to " + action(purpose) + ".</div>"
                + "<table role=\"presentation\" style=\"margin:0 auto 22px;border-collapse:collapse\"><tr>"
                + digits + "</tr></table>"
                + "<div style=\"color:#9A97AD;font-size:13px\">It works for " + minutes + " minutes. "
                + "If you didn't ask for this, ignore this email.</div>"
                + "</div></div>";
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        pool.shutdown();
        pool.awaitTermination(3, TimeUnit.SECONDS);
    }
}
