package com.error404.bondhunet.sync;

/** Fixed node IDs that aren't real laptops. */
public final class SyncIds {

    /**
     * The demo data (channels and first messages) is written with this "origin" and fixed IDs on
     * every laptop, so after sync it appears once, not once per laptop.
     */
    public static final String SEED_ORIGIN = "00000000-0000-0000-0000-000000000001";

    /**
     * A channel created only because a message for it arrived before the channel itself.
     * Lamport time 0, so the real channel version always replaces it.
     */
    public static final String PLACEHOLDER_ORIGIN = "00000000-0000-0000-0000-000000000000";

    private SyncIds() {
    }
}
