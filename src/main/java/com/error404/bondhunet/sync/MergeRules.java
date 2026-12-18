package com.error404.bondhunet.sync;

import java.util.Map;

/**
 * The rules every laptop follows when sync brings it something, so all laptops end up the same
 * no matter in which order sessions happen. Pure Java, so it is unit-tested.
 */
public final class MergeRules {

    /** What to do with a message that arrived by sync. */
    public enum MessageAction {
        /** New message: store it. */
        INSERT,
        /** New, but already removed (or its channel was cleared): store it as a tombstone. */
        INSERT_AS_DELETED,
        /** We have it, and the other laptop says it was removed: remove it here too. */
        APPLY_DELETION,
        /** Nothing new. */
        IGNORE
    }

    private MergeRules() {
    }

    /**
     * Version vector check: the peer's summary says, for each laptop, the highest Lamport time it has
     * from that laptop. An event is missing on the peer if its time is above that mark.
     */
    public static boolean peerLacks(String originNodeId, long lamport, Map<String, Long> peerSummary) {
        if (originNodeId == null) {
            return false;
        }
        long mark = peerSummary == null ? 0 : peerSummary.getOrDefault(originNodeId, 0L);
        return lamport > mark;
    }

    /**
     * Last writer wins for channels: the version with the higher Lamport time wins; on a tie the
     * higher node ID wins, so two laptops never pick different winners.
     */
    public static boolean channelWins(long incomingLamport, String incomingOrigin,
                                      long localLamport, String localOrigin) {
        if (incomingLamport != localLamport) {
            return incomingLamport > localLamport;
        }
        return nullToEmpty(incomingOrigin).compareTo(nullToEmpty(localOrigin)) > 0;
    }

    /**
     * Admin settings that may arrive by sync, and what a valid value looks like. Anything else is
     * ignored, so a broken or newer peer can't write junk into app_settings.
     */
    public static boolean validSetting(String key, String value) {
        if (key == null || value == null) {
            return false;
        }
        return switch (key) {
            case "auth.mode" -> value.equals("CAMPUS_CODE") || value.equals("SMS");
            case "auth.campus_code" -> value.matches("\\d{6}");
            default -> false;
        };
    }

    /**
     * @param exists               a message with this UUID is already stored here
     * @param localDeleted         ...and it is already a tombstone
     * @param channelDeleted       its channel is deleted here
     * @param channelClearedLamport messages at or before this time were removed with the channel
     */
    public static MessageAction decide(boolean exists, boolean localDeleted, SyncMessage incoming,
                                       boolean channelDeleted, long channelClearedLamport) {
        if (exists) {
            return incoming.deleted() && !localDeleted ? MessageAction.APPLY_DELETION : MessageAction.IGNORE;
        }
        if (incoming.deleted() || channelDeleted || incoming.lamport() <= channelClearedLamport) {
            return MessageAction.INSERT_AS_DELETED;
        }
        return MessageAction.INSERT;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
