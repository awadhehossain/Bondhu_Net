package com.error404.bondhunet.sync;

import com.error404.bondhunet.sync.MergeRules.MessageAction;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules that make every laptop end up with the same data. */
class MergeRulesTest {

    private static final String A = "aaaaaaaa-0000-0000-0000-000000000000";
    private static final String B = "bbbbbbbb-0000-0000-0000-000000000000";

    @Test
    void versionVectorSendsOnlyWhatThePeerLacks() {
        Map<String, Long> peer = Map.of(A, 10L);
        assertFalse(MergeRules.peerLacks(A, 7, peer));
        assertFalse(MergeRules.peerLacks(A, 10, peer));
        assertTrue(MergeRules.peerLacks(A, 11, peer));
        assertTrue(MergeRules.peerLacks(B, 1, peer)); // never heard of laptop B
        assertFalse(MergeRules.peerLacks(null, 99, peer));
    }

    @Test
    void newerChannelVersionWinsAndTiesAreBrokenTheSameWayEverywhere() {
        assertTrue(MergeRules.channelWins(5, A, 4, B));
        assertFalse(MergeRules.channelWins(4, B, 5, A));
        // same Lamport time: the higher node ID wins, on both laptops
        assertTrue(MergeRules.channelWins(5, B, 5, A));
        assertFalse(MergeRules.channelWins(5, A, 5, B));
        assertFalse(MergeRules.channelWins(5, A, 5, A)); // same version: nothing to do
    }

    @Test
    void messagesAreAddedOnceAndRemovalsWin() {
        SyncMessage live = message(false, 8);
        SyncMessage removed = message(true, 8);
        assertEquals(MessageAction.INSERT, MergeRules.decide(false, false, live, false, 0));
        assertEquals(MessageAction.IGNORE, MergeRules.decide(true, false, live, false, 0));
        assertEquals(MessageAction.APPLY_DELETION, MergeRules.decide(true, false, removed, false, 0));
        assertEquals(MessageAction.IGNORE, MergeRules.decide(true, true, removed, false, 0));
        // an old copy of a removed message never brings it back
        assertEquals(MessageAction.IGNORE, MergeRules.decide(true, true, live, false, 0));
        assertEquals(MessageAction.INSERT_AS_DELETED, MergeRules.decide(false, false, removed, false, 0));
    }

    @Test
    void messagesOfADeletedChannelStayRemoved() {
        assertEquals(MessageAction.INSERT_AS_DELETED, MergeRules.decide(false, false, message(false, 8), true, 0));
        // channel was cleared at time 9; a message from time 8 arriving late is stored removed
        assertEquals(MessageAction.INSERT_AS_DELETED, MergeRules.decide(false, false, message(false, 8), false, 9));
        // a message written after the channel came back is shown
        assertEquals(MessageAction.INSERT, MergeRules.decide(false, false, message(false, 12), false, 9));
    }

    private static SyncMessage message(boolean deleted, long lamport) {
        return new SyncMessage("u-1", "general", "Rafi", "221", "STUDENT", A, "CHAT", deleted ? "" : "hi",
                lamport, 1L, deleted, deleted ? "Rafi" : null, deleted ? B : null, deleted ? 20L : null, null, null);
    }

    @Test
    void onlyKnownSettingsWithValidValuesAreAccepted() {
        assertTrue(MergeRules.validSetting("auth.mode", "SMS"));
        assertTrue(MergeRules.validSetting("auth.mode", "CAMPUS_CODE"));
        assertFalse(MergeRules.validSetting("auth.mode", "OFF"));
        assertTrue(MergeRules.validSetting("auth.campus_code", "048213"));
        assertFalse(MergeRules.validSetting("auth.campus_code", "12345"));
        assertFalse(MergeRules.validSetting("auth.campus_code", "abcdef"));
        assertFalse(MergeRules.validSetting("admin.password", "123456"));
        assertFalse(MergeRules.validSetting(null, "1"));
    }
}
