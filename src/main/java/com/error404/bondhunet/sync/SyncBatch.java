package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** Everything one laptop sends the other in one sync session. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncBatch(List<SyncChannel> channels, List<SyncMessage> messages) {

    public static SyncBatch empty() {
        return new SyncBatch(List.of(), List.of());
    }

    public int size() {
        return (channels == null ? 0 : channels.size()) + (messages == null ? 0 : messages.size());
    }

    public boolean isEmpty() {
        return size() == 0;
    }
}
