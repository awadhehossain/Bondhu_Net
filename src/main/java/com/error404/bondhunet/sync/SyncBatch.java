package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Everything one laptop sends the other in one sync session.
 * A list the sender didn't include (e.g. from an older version) arrives as an empty list.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncBatch(List<SyncChannel> channels, List<SyncMessage> messages, List<SyncSetting> settings,
                        List<SyncUser> users, List<SyncMember> members, List<SyncToken> tokens) {

    public SyncBatch {
        channels = channels == null ? List.of() : channels;
        messages = messages == null ? List.of() : messages;
        settings = settings == null ? List.of() : settings;
        users = users == null ? List.of() : users;
        members = members == null ? List.of() : members;
        tokens = tokens == null ? List.of() : tokens;
    }

    public static SyncBatch of(List<SyncChannel> channels, List<SyncMessage> messages) {
        return new SyncBatch(channels, messages, List.of(), List.of(), List.of(), List.of());
    }

    public static SyncBatch empty() {
        return of(List.of(), List.of());
    }

    /** The same batch with other messages (the DbWriter drops ones it already queued). */
    public SyncBatch withMessages(List<SyncMessage> others) {
        return new SyncBatch(channels, others, settings, users, members, tokens);
    }

    public int size() {
        return channels.size() + messages.size() + settings.size() + users.size() + members.size() + tokens.size();
    }

    public boolean isEmpty() {
        return size() == 0;
    }
}
