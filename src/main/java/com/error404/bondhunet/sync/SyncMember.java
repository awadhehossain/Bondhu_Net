package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Someone joined a channel (account sync). Channels are matched by name, people by account ID. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncMember(String channel, String userUuid, long joinedAt, String originNodeId, long lamport) {
}
