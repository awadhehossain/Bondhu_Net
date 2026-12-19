package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One account as it travels between laptops (account sync). The newest change wins, like channels.
 * deleted = true is a tombstone: the account was removed (a rejected request) and stays removed.
 * The password travels only as its BCrypt hash.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncUser(String uuid, String studentId, String email, String phone, String fullName,
                       String department, String batch, String role, String requestedRole, String passwordHash,
                       String bio, boolean blocked, String blockReason, boolean mustChangePassword, String theme,
                       long createdAt, String originNodeId, long lamport, boolean deleted) {

    public static SyncUser tombstone(String uuid, String originNodeId, long lamport, long deletedAt) {
        return new SyncUser(uuid, null, null, null, null, null, null, null, null, null, null, false, null,
                false, null, deletedAt, originNodeId, lamport, true);
    }
}
