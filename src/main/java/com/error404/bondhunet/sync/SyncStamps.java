package com.error404.bondhunet.sync;

import com.error404.bondhunet.concurrency.LamportClock;
import com.error404.bondhunet.network.NodeIdentity;
import org.springframework.stereotype.Component;

/**
 * Lets JPA entities stamp their own changes (this laptop's node ID + a new Lamport time) from their
 * @PrePersist / @PreUpdate callbacks, which can't have Spring beans injected. Changes that arrive by
 * sync are written with plain JDBC, so they keep the stamp of the laptop that made them.
 */
@Component
public class SyncStamps {

    private static volatile LamportClock clock;
    private static volatile String nodeId;

    public SyncStamps(LamportClock lamportClock, NodeIdentity nodeIdentity) {
        clock = lamportClock;
        nodeId = nodeIdentity.getNodeId();
    }

    /** false only very early in start-up; such rows get a stamp from SchemaUpgrade on the next start. */
    public static boolean ready() {
        return clock != null && nodeId != null;
    }

    public static String nodeId() {
        return nodeId;
    }

    public static long tick() {
        return clock == null ? 0 : clock.tick();
    }
}
