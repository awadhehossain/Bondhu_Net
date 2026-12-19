package com.error404.bondhunet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false, unique = true, length = 20)
    private String studentId;

    /** University email, verified with a 6-digit code before the account is created. */
    @Column(nullable = false, unique = true, length = 150)
    private String email;

    /** Mobile number as +8801XXXXXXXXX. The 6-digit codes are sent here by SMS. */
    @Column(nullable = false, unique = true, length = 20)
    private String phone;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(length = 50)
    private String department;

    /** Digits 4 to 6 of the student ID (011221077 -> 221); null for staff IDs. Set from the ID, never typed. */
    @Column(length = 10)
    private String batch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role = Role.STUDENT;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    /** A few words about the person, shown on their profile. */
    @Column(length = 160)
    private String bio;

    /** Set when someone signs up as Teacher or CR: the account can't log in until an admin approves. */
    @Enumerated(EnumType.STRING)
    @Column(name = "requested_role")
    private Role requestedRole;

    /** A blocked user can't log in, and an open session is closed on the next page. */
    @Column(nullable = false)
    private boolean blocked;

    /** Why the admin blocked this account; shown to the user on the login page. Cleared on unblock. */
    @Column(name = "block_reason", length = 200)
    private String blockReason;

    /** The admin reset the password: the user must choose a new one at the next login. */
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Theme theme = Theme.DARK;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** The same person on every laptop (account sync); the numeric id above is only this laptop's. */
    @Column(name = "user_uuid", unique = true, columnDefinition = "CHAR(36)")
    private String userUuid;

    /** Laptop that made the latest change, and its Lamport time: the newest change wins in sync. */
    @Column(name = "origin_node_id", columnDefinition = "CHAR(36)")
    private String originNodeId;

    @Column(name = "lamport_clock", nullable = false)
    private long lamportClock;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (userUuid == null) {
            userUuid = java.util.UUID.randomUUID().toString();
        }
        if (originNodeId == null) {
            stamp();
        }
    }

    /** Every change made on this laptop (profile, password, role, block…) gets a new version. */
    @PreUpdate
    void onUpdate() {
        stamp();
    }

    private void stamp() {
        if (com.error404.bondhunet.sync.SyncStamps.ready()) {
            originNodeId = com.error404.bondhunet.sync.SyncStamps.nodeId();
            lamportClock = com.error404.bondhunet.sync.SyncStamps.tick();
        }
    }

    /** Admin and demo accounts: the same ID and version on every laptop. */
    public void seedStamp(String uuid) {
        this.userUuid = uuid;
        this.originNodeId = com.error404.bondhunet.sync.SyncIds.SEED_ORIGIN;
        this.lamportClock = 1;
    }

    public String getUserUuid() { return userUuid; }
    public String getOriginNodeId() { return originNodeId; }
    public long getLamportClock() { return lamportClock; }

    /** First name only, e.g. "Awadhe Hossain" -> "Awadhe". */
    public String getFirstName() {
        if (fullName == null || fullName.isBlank()) {
            return "";
        }
        return fullName.trim().split("\\s+")[0];
    }

    /** Two-letter initials for the avatar, e.g. "Awadhe Hossain" -> "AH". */
    public String getInitials() {
        if (fullName == null || fullName.isBlank()) {
            return "?";
        }
        String[] parts = fullName.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getBatch() { return batch; }
    public void setBatch(String batch) { this.batch = batch; }

    /** "CSE · 221", or just "CSE" for staff without a batch. */
    public String getDepartmentAndBatch() {
        String dept = department == null ? "" : department;
        return batch == null || batch.isBlank() ? dept : dept + " · " + batch;
    }

    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public Role getRequestedRole() { return requestedRole; }
    public void setRequestedRole(Role requestedRole) { this.requestedRole = requestedRole; }

    public boolean isBlocked() { return blocked; }

    public String getBlockReason() { return blockReason; }
    public void setBlockReason(String blockReason) { this.blockReason = blockReason; }
    public void setBlocked(boolean blocked) { this.blocked = blocked; }

    /** True while a Teacher or CR request waits for an admin. */
    public boolean isPendingApproval() { return requestedRole != null; }

    public boolean isMustChangePassword() { return mustChangePassword; }
    public void setMustChangePassword(boolean mustChangePassword) { this.mustChangePassword = mustChangePassword; }

    public boolean isAdmin() { return role == Role.ADMIN; }

    public Theme getTheme() { return theme; }
    public void setTheme(Theme theme) { this.theme = theme; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
