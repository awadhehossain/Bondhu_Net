package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * A channel. Its name is the same on every laptop, so sync matches channels by name.
 * Every change (create, private/public, new code, delete) gets a new Lamport time and this
 * laptop's node ID; when two laptops disagree, the newer version wins ("last writer wins").
 * A deleted channel stays as a hidden row so the deletion can travel too.
 */
@Entity
@Table(name = "channels")
@SQLRestriction("deleted = 0")
public class Channel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String name;

    @Column(length = 200)
    private String description;

    @Column(name = "is_private", nullable = false)
    private boolean privateChannel;

    @Column(name = "join_code", columnDefinition = "CHAR(6)")
    private String joinCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    /** Read-only copy of created_by, so ownership checks never load the lazy relation. */
    @Column(name = "created_by", insertable = false, updatable = false)
    private Long createdById;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // ---------- Version for sync ----------
    @Column(nullable = false)
    private boolean deleted;

    /** Laptop that made the latest change. */
    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    /** Lamport time of the latest change. */
    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    /** Messages at or before this Lamport time were removed with the channel. */
    @Column(name = "cleared_lamport", nullable = false)
    private long clearedLamport;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public boolean isPrivateChannel() { return privateChannel; }
    public void setPrivateChannel(boolean privateChannel) { this.privateChannel = privateChannel; }

    public String getJoinCode() { return joinCode; }
    public void setJoinCode(String joinCode) { this.joinCode = joinCode; }

    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
        this.createdById = createdBy == null ? null : createdBy.getId();
    }

    public Long getCreatedById() { return createdById; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }

    public String getOriginNodeId() { return originNodeId; }
    public long getLamportClock() { return lamportClock; }

    /** Records a change made on this laptop at this Lamport time. */
    public void stamp(String nodeId, long lamport) {
        this.originNodeId = nodeId;
        this.lamportClock = lamport;
    }

    public long getClearedLamport() { return clearedLamport; }
    public void setClearedLamport(long clearedLamport) { this.clearedLamport = clearedLamport; }
}
