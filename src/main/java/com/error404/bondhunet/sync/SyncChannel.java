package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One version of a channel, as it travels between laptops. Channels are matched by name.
 * Times are epoch milliseconds so every laptop reads them the same way.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncChannel(String name, String description, boolean privateChannel, String joinCode,
                          long createdAt, boolean deleted, long clearedLamport,
                          String originNodeId, long lamport) {
}
