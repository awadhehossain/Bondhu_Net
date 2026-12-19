package com.error404.bondhunet.sync;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * A laptop's sync data kept in memory, following the same MergeRules as JdbcSyncStore.
 * Lets the tests run several "laptops" with real TCP sockets and no MySQL.
 */
class InMemorySyncStore implements SyncStore {

    final String nodeId;
    private final Map<String, SyncChannel> channels = new HashMap<>();
    private final Map<String, SyncMessage> messages = new HashMap<>();
    private final Map<String, SyncSetting> settings = new HashMap<>();
    private long clock;

    InMemorySyncStore(String nodeId) {
        this.nodeId = nodeId;
    }

    // ---------- things a user does on this laptop ----------

    synchronized SyncChannel createChannel(String name, boolean isPrivate, String code) {
        SyncChannel old = channels.get(name);
        long cleared = old == null ? 0 : old.clearedLamport();
        SyncChannel ch = new SyncChannel(name, "about " + name, isPrivate, isPrivate ? code : null,
                System.currentTimeMillis(), false, cleared, nodeId, ++clock);
        channels.put(name, ch);
        return ch;
    }

    synchronized void deleteChannel(String name) {
        SyncChannel old = channels.get(name);
        long lamport = ++clock;
        channels.put(name, new SyncChannel(name, old.description(), old.privateChannel(), null, old.createdAt(),
                true, lamport, nodeId, lamport));
        clearChannel(name, Long.MAX_VALUE, nodeId, lamport);
    }

    synchronized String post(String channel, String text) {
        if (!channels.containsKey(channel)) {
            createChannel(channel, false, null);
        }
        String uuid = UUID.randomUUID().toString();
        messages.put(uuid, new SyncMessage(uuid, channel, "User of " + nodeId.substring(0, 4), "221", "STUDENT",
                nodeId, "CHAT", text, ++clock, System.currentTimeMillis(), false, null, null, null, null, null));
        return uuid;
    }

    synchronized void setSetting(String key, String value) {
        settings.put(key, new SyncSetting(key, value, "Admin of " + nodeId.substring(0, 4),
                System.currentTimeMillis(), nodeId, ++clock));
    }

    synchronized String setting(String key) {
        SyncSetting st = settings.get(key);
        return st == null ? null : st.value();
    }

    synchronized void remove(String uuid) {
        SyncMessage m = messages.get(uuid);
        messages.put(uuid, tombstone(m, "Remover", nodeId, ++clock));
    }

    // ---------- SyncStore ----------

    @Override
    public synchronized Map<String, Long> summary() {
        Map<String, Long> s = new HashMap<>();
        for (SyncChannel c : channels.values()) {
            if (!SyncIds.PLACEHOLDER_ORIGIN.equals(c.originNodeId())) {
                s.merge(c.originNodeId(), c.lamport(), Math::max);
            }
        }
        for (SyncSetting st : settings.values()) {
            s.merge(st.originNodeId(), st.lamport(), Math::max);
        }
        for (SyncMessage m : messages.values()) {
            s.merge(m.originNodeId(), m.lamport(), Math::max);
            if (m.deletedOriginNodeId() != null) {
                s.merge(m.deletedOriginNodeId(), m.deletedLamport(), Math::max);
            }
        }
        return s;
    }

    @Override
    public synchronized SyncBatch newerThan(Map<String, Long> peer) {
        List<SyncChannel> chs = new ArrayList<>();
        for (SyncChannel c : channels.values()) {
            if (!SyncIds.PLACEHOLDER_ORIGIN.equals(c.originNodeId()) && MergeRules.peerLacks(c.originNodeId(), c.lamport(), peer)) {
                chs.add(c);
            }
        }
        List<SyncMessage> ms = new ArrayList<>();
        for (SyncMessage m : messages.values()) {
            boolean lacksMessage = MergeRules.peerLacks(m.originNodeId(), m.lamport(), peer);
            boolean lacksRemoval = m.deletedOriginNodeId() != null
                    && MergeRules.peerLacks(m.deletedOriginNodeId(), m.deletedLamport(), peer);
            if (lacksMessage || lacksRemoval) {
                ms.add(m);
            }
        }
        ms.sort(Comparator.comparingLong(SyncMessage::lamport));
        List<SyncSetting> sts = new ArrayList<>();
        for (SyncSetting st : settings.values()) {
            if (MergeRules.peerLacks(st.originNodeId(), st.lamport(), peer)) {
                sts.add(st);
            }
        }
        return new SyncBatch(chs, ms, sts, List.of(), List.of(), List.of());
    }

    @Override
    public synchronized ApplyResult apply(SyncBatch batch) {
        int chCount = 0;
        int added = 0;
        int removed = 0;
        for (SyncChannel in : batch.channels()) {
            observe(in.lamport());
            SyncChannel local = channels.get(in.name());
            if (local == null || MergeRules.channelWins(in.lamport(), in.originNodeId(), local.lamport(), local.originNodeId())) {
                long oldCleared = local == null ? 0 : local.clearedLamport();
                long cleared = Math.max(oldCleared, in.clearedLamport());
                channels.put(in.name(), new SyncChannel(in.name(), in.description(), in.privateChannel(), in.joinCode(),
                        in.createdAt(), in.deleted(), cleared, in.originNodeId(), in.lamport()));
                if (in.deleted()) {
                    clearChannel(in.name(), Long.MAX_VALUE, in.originNodeId(), in.clearedLamport());
                } else if (in.clearedLamport() > oldCleared) {
                    clearChannel(in.name(), in.clearedLamport(), in.originNodeId(), in.clearedLamport());
                }
                chCount++;
            }
        }
        for (SyncMessage in : batch.messages()) {
            observe(in.lamport());
            if (in.deletedLamport() != null) {
                observe(in.deletedLamport());
            }
            SyncMessage local = messages.get(in.uuid());
            SyncChannel ch = channels.get(in.channel());
            if (local == null && ch == null) {
                ch = new SyncChannel(in.channel(), "placeholder", false, null, 0, false, 0, SyncIds.PLACEHOLDER_ORIGIN, 0);
                channels.put(in.channel(), ch);
            }
            switch (MergeRules.decide(local != null, local != null && local.deleted(), in,
                    ch != null && ch.deleted(), ch == null ? 0 : ch.clearedLamport())) {
                case INSERT -> {
                    messages.put(in.uuid(), in);
                    added++;
                }
                case INSERT_AS_DELETED -> {
                    messages.put(in.uuid(), in.deleted() ? in
                            : tombstone(in, "Admin", ch.originNodeId(), ch.clearedLamport()));
                    removed++;
                }
                case APPLY_DELETION -> {
                    messages.put(in.uuid(), tombstone(local, in.deletedByName(), in.deletedOriginNodeId(), in.deletedLamport()));
                    removed++;
                }
                default -> { }
            }
        }
        int stCount = 0;
        for (SyncSetting in : batch.settings()) {
            observe(in.lamport());
            SyncSetting local = settings.get(in.key());
            if (MergeRules.validSetting(in.key(), in.value()) && (local == null
                    || MergeRules.channelWins(in.lamport(), in.originNodeId(), local.lamport(), local.originNodeId()))) {
                settings.put(in.key(), in);
                stCount++;
            }
        }
        return new ApplyResult(chCount, added, removed, stCount, 0);
    }

    // ---------- for checks ----------

    /** What a user would see: visible channels and messages, plus the hidden tombstones. */
    synchronized String snapshot() {
        Map<String, String> sorted = new TreeMap<>();
        channels.values().forEach(c -> sorted.put("channel " + c.name(),
                (c.deleted() ? "DELETED " : "") + (c.privateChannel() ? "private " + c.joinCode() : "public")
                        + " v" + c.lamport() + "@" + c.originNodeId().substring(0, 4)));
        settings.values().forEach(st -> sorted.put("setting " + st.key(), st.value() + " v" + st.lamport()));
        messages.values().forEach(m -> sorted.put("message " + m.uuid(),
                m.channel() + " " + (m.deleted() ? "REMOVED" : m.content()) + " L" + m.lamport()));
        return sorted.toString();
    }

    synchronized SyncMessage message(String uuid) {
        return messages.get(uuid);
    }

    synchronized SyncChannel channel(String name) {
        return channels.get(name);
    }

    synchronized int messageCount() {
        return messages.size();
    }

    /** Removes live messages of a channel up to {@code upTo}, as tombstones stamped (origin, at). */
    private void clearChannel(String name, long upTo, String origin, long at) {
        for (SyncMessage m : new ArrayList<>(messages.values())) {
            if (m.channel().equals(name) && !m.deleted() && m.lamport() <= upTo) {
                messages.put(m.uuid(), tombstone(m, "Admin", origin, at));
            }
        }
    }

    private void observe(long lamport) {
        clock = Math.max(clock, lamport) + 1;
    }

    private static SyncMessage tombstone(SyncMessage m, String by, String origin, long lamport) {
        return new SyncMessage(m.uuid(), m.channel(), m.authorName(), m.authorBatch(), m.authorRole(), m.originNodeId(),
                m.type(), "", m.lamport(), m.createdAt(), true, by, origin, lamport, System.currentTimeMillis(),
                m.authorUuid());
    }
}
