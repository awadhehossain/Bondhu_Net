package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * One setting the admin controls, such as the login verification mode or the campus code.
 * Like a channel, every change gets this laptop's node ID and a Lamport time, so it travels to
 * the other laptops by sync and the newest change wins.
 */
@Entity
@Table(name = "app_settings")
public class AppSetting {

    @Id
    @Column(name = "setting_key", length = 40)
    private String key;

    @Column(name = "setting_value", nullable = false, length = 100)
    private String value;

    @Column(name = "updated_by_name", length = 100)
    private String updatedByName;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    public AppSetting() {
    }

    public AppSetting(String key, String value) {
        this.key = key;
        this.value = value;
        this.updatedAt = LocalDateTime.now();
    }

    public String getKey() { return key; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }

    public String getUpdatedByName() { return updatedByName; }
    public void setUpdatedByName(String updatedByName) { this.updatedByName = updatedByName; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public String getOriginNodeId() { return originNodeId; }

    public long getLamportClock() { return lamportClock; }

    /** Records a change made on this laptop at this Lamport time. */
    public void stamp(String nodeId, long lamport) {
        this.originNodeId = nodeId;
        this.lamportClock = lamport;
    }
}
