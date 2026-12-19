package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Lets a browser move to another laptop when its laptop goes off: the browser keeps a random token,
 * every laptop keeps only its SHA-256 hash (shared by sync). With it, the other laptop asks just the
 * campus code (or SMS code) instead of email and password. Revoked on logout, block or admin reset.
 */
@Entity
@Table(name = "resume_tokens")
public class ResumeToken {

    @Id
    @Column(name = "token_hash", columnDefinition = "CHAR(64)")
    private String tokenHash;

    @Column(name = "user_uuid", nullable = false, columnDefinition = "CHAR(36)")
    private String userUuid;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private boolean revoked;

    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    public ResumeToken() {
    }

    public ResumeToken(String tokenHash, String userUuid, LocalDateTime expiresAt) {
        this.tokenHash = tokenHash;
        this.userUuid = userUuid;
        this.createdAt = LocalDateTime.now();
        this.expiresAt = expiresAt;
    }

    public void stamp(String nodeId, long lamport) {
        this.originNodeId = nodeId;
        this.lamportClock = lamport;
    }

    public String getTokenHash() { return tokenHash; }
    public String getUserUuid() { return userUuid; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public boolean isRevoked() { return revoked; }
    public void setRevoked(boolean revoked) { this.revoked = revoked; }
    public String getOriginNodeId() { return originNodeId; }
    public long getLamportClock() { return lamportClock; }
}
