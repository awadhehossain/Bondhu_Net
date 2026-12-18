package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Everything one laptop sends the other in one sync session.
 * A list the sender didn't include (e.g. settings from an older version) arrives as an empty list.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncBatch(List<SyncChannel> channels, List<SyncMessage> messages, List<SyncSetting> settings) {

    public SyncBatch {
        channels = channels == null ? List.of() : channels;
        messages = messages == null ? List.of() : messages;
        settings = settings == null ? List.of() : settings;
    }

    public static SyncBatch of(List<SyncChannel> channels, List<SyncMessage> messages) {
        return new SyncBatch(channels, messages, List.of());
    }

    public static SyncBatch empty() {
        return new SyncBatch(List.of(), List.of(), List.of());
    }

    public int size() {
        return channels.size() + messages.size() + settings.size();
    }

    public boolean isEmpty() {
        return size() == 0;
    }
}
