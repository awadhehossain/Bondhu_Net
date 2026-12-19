package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "channel_members")
@IdClass(ChannelMemberId.class)
public class ChannelMember {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "channel_id")
    private Long channelId;

    /* Read-only relations so MySQL gets real foreign keys. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", insertable = false, updatable = false)
    private Channel channel;

    @Column(name = "joined_at", nullable = false)
    private LocalDateTime joinedAt;

    public ChannelMember() {
    }

    public ChannelMember(Long userId, Long channelId) {
        this.userId = userId;
        this.channelId = channelId;
    }

    /** Laptop where this person joined, and its Lamport time; memberships travel by account sync. */
    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    @PrePersist
    void onCreate() {
        if (joinedAt == null) {
            joinedAt = LocalDateTime.now();
        }
        if (originNodeId == null && com.error404.bondhunet.sync.SyncStamps.ready()) {
            originNodeId = com.error404.bondhunet.sync.SyncStamps.nodeId();
            lamportClock = com.error404.bondhunet.sync.SyncStamps.tick();
        }
    }

    public Long getUserId() { return userId; }
    public Long getChannelId() { return channelId; }
    public LocalDateTime getJoinedAt() { return joinedAt; }
}
