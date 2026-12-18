package com.error404.bondhunet.service;

import com.error404.bondhunet.concurrency.LamportClock;
import com.error404.bondhunet.config.AuthProperties;
import com.error404.bondhunet.entity.AppSetting;
import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.entity.VerificationMode;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.repository.AppSettingRepository;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.sync.SyncIds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * The second login step, as the admin set it:
 *   Campus code: everyone types the same 6-digit code the admin chose (no phone, SIM or internet needed).
 *   SMS code:    a new code is texted for every sign-up and login (OtpService).
 * Both settings live in app_settings and travel to the other laptops by sync.
 */
@Service
public class LoginCodeService {

    public static final String KEY_MODE = "auth.mode";
    public static final String KEY_CAMPUS_CODE = "auth.campus_code";

    private static final Logger log = LoggerFactory.getLogger(LoginCodeService.class);

    /** What the admin overview shows. */
    public record Settings(VerificationMode mode, String campusCode, String updatedBy, LocalDateTime updatedAt) {
        public boolean campusMode() {
            return mode == VerificationMode.CAMPUS_CODE;
        }
    }

    private final AppSettingRepository repository;
    private final AuditLogRepository auditLogRepository;
    private final LamportClock lamportClock;
    private final NodeIdentity nodeIdentity;
    private final AuthProperties props;
    private final SecureRandom random = new SecureRandom();

    public LoginCodeService(AppSettingRepository repository, AuditLogRepository auditLogRepository,
                            LamportClock lamportClock, NodeIdentity nodeIdentity, AuthProperties props) {
        this.repository = repository;
        this.auditLogRepository = auditLogRepository;
        this.lamportClock = lamportClock;
        this.nodeIdentity = nodeIdentity;
        this.props = props;
    }

    // ---------- Reading ----------

    @Transactional(readOnly = true)
    public VerificationMode mode() {
        return VerificationMode.parse(value(KEY_MODE).orElse(props.verification()));
    }

    @Transactional(readOnly = true)
    public boolean campusMode() {
        return mode() == VerificationMode.CAMPUS_CODE;
    }

    @Transactional(readOnly = true)
    public String campusCode() {
        return value(KEY_CAMPUS_CODE).filter(LoginCodeService::isValidCode).orElse(props.campusCode());
    }

    @Transactional(readOnly = true)
    public Settings settings() {
        AppSetting newest = null;
        for (String key : new String[]{KEY_MODE, KEY_CAMPUS_CODE}) {
            AppSetting s = repository.findById(key).orElse(null);
            if (s != null && s.getUpdatedByName() != null
                    && (newest == null || s.getUpdatedAt().isAfter(newest.getUpdatedAt()))) {
                newest = s;
            }
        }
        return new Settings(mode(), campusCode(), newest == null ? null : newest.getUpdatedByName(),
                newest == null ? null : newest.getUpdatedAt());
    }

    /** Compares in constant time, so the answer time doesn't hint at how many digits were right. */
    @Transactional(readOnly = true)
    public boolean matches(String code) {
        if (code == null || !isValidCode(code)) {
            return false;
        }
        return MessageDigest.isEqual(code.getBytes(StandardCharsets.UTF_8),
                campusCode().getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isValidCode(String code) {
        return code != null && code.matches("\\d{6}");
    }

    // ---------- Admin changes ----------

    @Transactional
    public String setMode(User admin, VerificationMode mode) {
        if (mode == null) {
            throw new NotAllowedException("Choose Campus code or SMS code.");
        }
        if (mode == mode()) {
            return "Login already uses the " + mode.getLabel().toLowerCase() + ".";
        }
        save(KEY_MODE, mode.name(), admin);
        audit(admin, "SET_LOGIN_MODE", mode.getLabel());
        log.info("Login check changed to: {} (by {})", mode.getLabel(), admin.getFullName());
        return "Login now uses the " + mode.getLabel().toLowerCase() + ". It reaches the other laptops "
                + "with the next sync.";
    }

    @Transactional
    public String setCampusCode(User admin, String code) {
        String value = code == null ? "" : code.replaceAll("\\s", "");
        if (!isValidCode(value)) {
            throw new NotAllowedException("The campus code must be exactly 6 digits.");
        }
        if (value.equals(campusCode())) {
            return "That's already the campus code.";
        }
        save(KEY_CAMPUS_CODE, value, admin);
        audit(admin, "SET_CAMPUS_CODE", "New campus code saved");
        log.info("Campus code changed to {} by {}", value, admin.getFullName());
        return "New campus code: " + value + ". Share it with everyone; the old one stops working.";
    }

    @Transactional
    public String newRandomCode(User admin) {
        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (code.equals(campusCode()));
        return setCampusCode(admin, code);
    }

    // ---------- Start-up ----------

    /**
     * First start: the defaults from application.properties, with the seed origin and Lamport time 1,
     * so every laptop starts with the same version and sync has nothing to fix.
     */
    @Transactional
    public void seedDefaults() {
        seed(KEY_MODE, VerificationMode.parse(props.verification()).name());
        seed(KEY_CAMPUS_CODE, isValidCode(props.campusCode()) ? props.campusCode() : "246810");
    }

    /** Printed once at start-up: the admin also needs the code to log in, so this is their backup. */
    @EventListener(ApplicationReadyEvent.class)
    public void printOnStartup() {
        if (campusMode()) {
            log.info("Login check: campus code {} (the admin can change it in Admin -> Overview)", campusCode());
        } else {
            log.info("Login check: SMS code (a new code is sent for every sign-up and login)");
        }
    }

    // ---------- Helpers ----------

    private Optional<String> value(String key) {
        return repository.findById(key).map(AppSetting::getValue);
    }

    private void save(String key, String value, User admin) {
        AppSetting setting = repository.findById(key).orElseGet(() -> new AppSetting(key, value));
        setting.setValue(value);
        setting.setUpdatedByName(admin.getFullName());
        setting.setUpdatedAt(LocalDateTime.now());
        setting.stamp(nodeIdentity.getNodeId(), lamportClock.tick());
        repository.save(setting);
    }

    private void seed(String key, String value) {
        // findById, not existsById: the latter builds a query on an attribute named "key", a word HQL also uses
        if (repository.findById(key).isPresent()) {
            return;
        }
        AppSetting setting = new AppSetting(key, value);
        setting.stamp(SyncIds.SEED_ORIGIN, 1);
        lamportClock.observe(1);
        repository.save(setting);
    }

    private void audit(User admin, String action, String details) {
        auditLogRepository.save(new AuditLog(admin, action, details));
    }
}
