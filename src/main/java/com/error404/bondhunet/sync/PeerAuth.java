package com.error404.bondhunet.sync;

import com.error404.bondhunet.config.SecurityProperties;
import com.error404.bondhunet.network.HelloPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Verifies other laptops with the shared network key (HMAC-SHA256):
 * <ul>
 *   <li><b>Handshake</b>: both sides send a random nonce; each answers with HMAC(key, role|nonces|ids).
 *       Only a laptop that knows the key can answer, and a recorded answer is useless next time
 *       because the nonces are new every session.</li>
 *   <li><b>Session key</b>: HMAC(key, nonces) signs every frame after the handshake
 *       ({@link SecureFrames}), so a frame changed on the way is caught.</li>
 *   <li><b>Beacons</b>: every UDP HELLO carries HMAC(key, its fields).</li>
 * </ul>
 */
@Component
public class PeerAuth {

    public static final String REJECTED = "Rejected: ";
    private static final Logger log = LoggerFactory.getLogger(PeerAuth.class);

    private final byte[] key;
    private final String fingerprint;
    private final boolean defaultKey;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public PeerAuth(SecurityProperties props) {
        this(props.networkKey());
    }

    public PeerAuth(String networkKey) {
        String k = networkKey == null || networkKey.isBlank() ? SecurityProperties.DEFAULT_KEY : networkKey;
        this.key = k.getBytes(StandardCharsets.UTF_8);
        this.defaultKey = k.equals(SecurityProperties.DEFAULT_KEY);
        this.fingerprint = sha256Hex(this.key).substring(0, 8);
    }

    /** Safe to show: the first 8 hex digits of SHA-256(key). Same on every laptop = same key. */
    public String fingerprint() {
        return fingerprint;
    }

    public boolean usesDefaultKey() {
        return defaultKey;
    }

    public void logOnStartup() {
        log.info("Peer verification on: network key fingerprint {} (every laptop must show the same)", fingerprint);
        if (defaultKey) {
            log.warn("Using the default network key. Set bondhunet.security.network-key to the same secret on every laptop.");
        }
    }

    public String newNonce() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** role is "client" or "server", so one side's answer can't be replayed as the other's. */
    public String proof(String role, String clientNonce, String serverNonce, String fromId, String toId) {
        return Base64.getEncoder().encodeToString(
                hmac(key, role + "|" + clientNonce + "|" + serverNonce + "|" + fromId + "|" + toId));
    }

    public boolean checkProof(String proof, String role, String clientNonce, String serverNonce, String fromId,
                              String toId) {
        if (proof == null) {
            return false;
        }
        return MessageDigest.isEqual(proof.getBytes(StandardCharsets.UTF_8),
                proof(role, clientNonce, serverNonce, fromId, toId).getBytes(StandardCharsets.UTF_8));
    }

    /** Signs the frames of one session; new nonces give a new key every time. */
    public byte[] sessionKey(String clientNonce, String serverNonce) {
        return hmac(key, "session|" + clientNonce + "|" + serverNonce);
    }

    public String beaconMac(HelloPacket p) {
        return HexFormat.of().formatHex(hmac(key, beaconText(p)));
    }

    public boolean checkBeacon(HelloPacket p) {
        if (p.mac() == null) {
            return false;
        }
        return MessageDigest.isEqual(p.mac().getBytes(StandardCharsets.UTF_8),
                beaconMac(p).getBytes(StandardCharsets.UTF_8));
    }

    private static String beaconText(HelloPacket p) {
        return "beacon|" + p.type() + "|" + p.nodeId() + "|" + p.nodeName() + "|" + p.tcpPort() + "|"
                + p.messageCount() + "|" + p.onlineUsers() + "|" + p.webPort();
    }

    static byte[] hmac(byte[] key, String text) {
        return hmac(key, text.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
