package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One message as it travels between laptops, identified everywhere by its UUID.
 * A removed message travels too (deleted = true, empty content), so it is removed on every laptop.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncMessage(String uuid, String channel, String authorName, String authorBatch, String authorRole,
                          String originNodeId, String type, String content, long lamport, long createdAt,
                          boolean deleted, String deletedByName, String deletedOriginNodeId,
                          Long deletedLamport, Long deletedAt, String authorUuid) {
}
