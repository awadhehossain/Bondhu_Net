package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** A failover resume token: only its SHA-256 hash travels. The newest change (e.g. revoked) wins. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncToken(String tokenHash, String userUuid, long createdAt, long expiresAt, boolean revoked,
                        String originNodeId, long lamport) {
}
