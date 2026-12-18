package com.error404.bondhunet.sync;

import java.util.Map;

/** Where sync reads and writes its data. The app uses MySQL (JdbcSyncStore); tests use memory. */
public interface SyncStore {

    /** Version vector: for each laptop (node ID), the highest Lamport time stored from it. */
    Map<String, Long> summary();

    /** Everything stored here that a laptop with this summary doesn't have yet. */
    SyncBatch newerThan(Map<String, Long> peerSummary);

    /** Stores a batch that arrived by sync, following {@link MergeRules}. Called only by the DbWriter thread. */
    ApplyResult apply(SyncBatch batch);

    record ApplyResult(int channels, int messagesAdded, int messagesRemoved, int settings) {
        public int total() {
            return channels + messagesAdded + messagesRemoved + settings;
        }
    }
}
