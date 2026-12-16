package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** One TCP sync session with a peer in one direction, written when something was exchanged. */
@Entity
@Table(name = "sync_log")
public class SyncLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "peer_node_id", nullable = false, columnDefinition = "CHAR(36)")
    private String peerNodeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SyncDirection direction;

    @Column(name = "message_count", nullable = false)
    private int messageCount;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    protected SyncLog() {
        // for JPA
    }

    /** {@code messageCount} counts every item exchanged (messages, removals and channel changes). */
    public SyncLog(String peerNodeId, SyncDirection direction, int messageCount,
                   LocalDateTime startedAt, LocalDateTime finishedAt) {
        this.peerNodeId = peerNodeId;
        this.direction = direction;
        this.messageCount = messageCount;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
    }

    public Long getId() { return id; }

    public String getPeerNodeId() { return peerNodeId; }
    public void setPeerNodeId(String peerNodeId) { this.peerNodeId = peerNodeId; }

    public SyncDirection getDirection() { return direction; }
    public void setDirection(SyncDirection direction) { this.direction = direction; }

    public int getMessageCount() { return messageCount; }
    public void setMessageCount(int messageCount) { this.messageCount = messageCount; }

    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }

    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
}
