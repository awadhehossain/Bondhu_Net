package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * An account that was removed (a rejected Teacher/CR request). The row itself is deleted, so this
 * note tells the other laptops to delete it too, and stops sync from bringing it back.
 */
@Entity
@Table(name = "user_tombstones")
public class UserTombstone {

    @Id
    @Column(name = "user_uuid", columnDefinition = "CHAR(36)")
    private String userUuid;

    @Column(name = "deleted_at", nullable = false)
    private LocalDateTime deletedAt;

    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    public UserTombstone() {
    }

    public UserTombstone(String userUuid, String originNodeId, long lamportClock) {
        this.userUuid = userUuid;
        this.deletedAt = LocalDateTime.now();
        this.originNodeId = originNodeId;
        this.lamportClock = lamportClock;
    }

    public String getUserUuid() { return userUuid; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public String getOriginNodeId() { return originNodeId; }
    public long getLamportClock() { return lamportClock; }
}
