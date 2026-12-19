package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;

/**
 * A chat message or notice. Removed messages stay as a "tombstone" (deleted = true, content emptied),
 * so the removal can travel to other laptops; without it, sync would bring the message back.
 * {@code @SQLRestriction} hides tombstones from every normal JPA query; the sync code reads them with SQL.
 */
@Entity
@Table(name = "messages")
@SQLRestriction("deleted = 0")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Same value on every node; used to skip duplicates during gossip sync. */
    @Column(name = "message_uuid", nullable = false, unique = true, columnDefinition = "CHAR(36)")
    private String messageUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false)
    private Channel channel;

    /** NULL when the author lives on another laptop. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private User author;

    /** Read-only copy of author_id so templates never touch the lazy relation. */
    @Column(name = "author_id", insertable = false, updatable = false)
    private Long authorId;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    /** Copied when the message is written, so messages from other laptops still show batch and role. */
    @Column(name = "author_batch", length = 10)
    private String authorBatch;

    /** The author's account ID on every laptop, so a synced message links to the same person. */
    @Column(name = "author_uuid", columnDefinition = "CHAR(36)")
    private String authorUuid;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_role", columnDefinition = "VARCHAR(10)")
    private Role authorRole;

    @Column(name = "origin_node_id", nullable = false, columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageType type = MessageType.CHAT;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    @Column(length = 200)
    private String signature;

    @Column(nullable = false)
    private boolean verified;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    // ---------- Tombstone: who removed it, on which laptop, at which Lamport time ----------
    @Column(nullable = false)
    private boolean deleted;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "deleted_by_name", length = 100)
    private String deletedByName;

    @Column(name = "deleted_origin_node_id", columnDefinition = "CHAR(36)")
    private String deletedOriginNodeId;

    @Column(name = "deleted_lamport")
    private Long deletedLamport;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (receivedAt == null) {
            receivedAt = now;
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getMessageUuid() { return messageUuid; }
    public void setMessageUuid(String messageUuid) { this.messageUuid = messageUuid; }

    public Channel getChannel() { return channel; }
    public void setChannel(Channel channel) { this.channel = channel; }

    public User getAuthor() { return author; }
    public void setAuthor(User author) {
        this.author = author;
        this.authorId = author == null ? null : author.getId();
    }

    public Long getAuthorId() { return authorId; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }

    public String getOriginNodeId() { return originNodeId; }
    public void setOriginNodeId(String originNodeId) { this.originNodeId = originNodeId; }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public long getLamportClock() { return lamportClock; }
    public void setLamportClock(long lamportClock) { this.lamportClock = lamportClock; }

    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }

    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(LocalDateTime receivedAt) { this.receivedAt = receivedAt; }

    public String getAuthorBatch() { return authorBatch; }
    public void setAuthorBatch(String authorBatch) { this.authorBatch = authorBatch; }
    public String getAuthorUuid() { return authorUuid; }
    public void setAuthorUuid(String authorUuid) { this.authorUuid = authorUuid; }

    public Role getAuthorRole() { return authorRole; }
    public void setAuthorRole(Role authorRole) { this.authorRole = authorRole; }

    public boolean isDeleted() { return deleted; }

    /** Turns this message into a tombstone. */
    public void markDeleted(String byName, String originNodeId, long lamport) {
        this.deleted = true;
        this.content = "";
        this.deletedAt = LocalDateTime.now();
        this.deletedByName = byName;
        this.deletedOriginNodeId = originNodeId;
        this.deletedLamport = lamport;
    }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public String getDeletedByName() { return deletedByName; }
    public String getDeletedOriginNodeId() { return deletedOriginNodeId; }
    public Long getDeletedLamport() { return deletedLamport; }
}
