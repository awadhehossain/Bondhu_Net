package com.error404.bondhunet.service;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.entity.ResumeToken;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.ResumeTokenRepository;
import com.error404.bondhunet.repository.UserRepository;
import com.error404.bondhunet.sync.SyncStamps;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Failover login. After every login the browser gets a random token (kept in its localStorage);
 * every laptop stores only the token's SHA-256 hash, shared by account sync. When this laptop goes
 * off, the browser moves to another laptop and shows the token there: that laptop knows who it is,
 * so it asks only the campus code (or the SMS code) instead of email and password.
 */
@Service
public class ResumeTokenService {

    public static final int VALID_DAYS = 7;

    private final ResumeTokenRepository tokens;
    private final UserRepository users;
    private final SecureRandom random = new SecureRandom();

    public ResumeTokenService(ResumeTokenRepository tokens, UserRepository users) {
        this.tokens = tokens;
        this.users = users;
    }

    /** After a login: a new token for this browser. The raw value is handed out once by /api/heartbeat. */
    @Transactional
    public void issue(User user, HttpSession session) {
        if (user.getUserUuid() == null) {
            return;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = hash(raw);
        ResumeToken token = new ResumeToken(hash, user.getUserUuid(), LocalDateTime.now().plusDays(VALID_DAYS));
        token.stamp(SyncStamps.nodeId(), SyncStamps.tick());
        tokens.save(token);
        session.setAttribute(SessionKeys.RESUME_FRESH, raw);
        session.setAttribute(SessionKeys.RESUME_HASH, hash);
    }

    /** The account behind a token, if it is still valid and the account may log in. */
    @Transactional(readOnly = true)
    public Optional<User> userFor(String raw) {
        if (raw == null || raw.length() < 20 || raw.length() > 100) {
            return Optional.empty();
        }
        return tokens.findById(hash(raw))
                .filter(t -> !t.isRevoked() && t.getExpiresAt().isAfter(LocalDateTime.now()))
                .flatMap(t -> users.findByUserUuid(t.getUserUuid()))
                .filter(u -> !u.isBlocked() && !u.isPendingApproval());
    }

    /** On logout, and after a token was used to move to this laptop (each token works once). */
    @Transactional
    public void revoke(String hash) {
        if (hash == null) {
            return;
        }
        tokens.findById(hash).filter(t -> !t.isRevoked()).ifPresent(this::revokeOne);
    }

    /** Block, admin password reset or removal: no browser may come back with an old token. */
    @Transactional
    public void revokeAll(String userUuid) {
        if (userUuid == null) {
            return;
        }
        tokens.findByUserUuidAndRevokedFalse(userUuid).forEach(this::revokeOne);
    }

    private void revokeOne(ResumeToken token) {
        token.setRevoked(true);
        token.stamp(SyncStamps.nodeId(), SyncStamps.tick());
        tokens.save(token);
    }

    public static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
