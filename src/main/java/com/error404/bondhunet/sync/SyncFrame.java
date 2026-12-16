package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * One frame of the TCP sync protocol. Only the fields of its type are filled:
 * <pre>
 * HELLO  nodeId, nodeName, protocol, summary   ("what I have": latest Lamport time per laptop)
 * BATCH  batch                                 (what the other laptop is missing)
 * BYE    received                              (how many items arrived)
 * BUSY   reason                                (already syncing with you, try later)
 * </pre>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncFrame(String type, String nodeId, String nodeName, Integer protocol,
                        Map<String, Long> summary, SyncBatch batch, Integer received, String reason) {

    public static final int PROTOCOL = 1;

    public static final String HELLO = "HELLO";
    public static final String BATCH = "BATCH";
    public static final String BYE = "BYE";
    public static final String BUSY = "BUSY";

    public static SyncFrame hello(String nodeId, String nodeName, Map<String, Long> summary) {
        return new SyncFrame(HELLO, nodeId, nodeName, PROTOCOL, summary, null, null, null);
    }

    public static SyncFrame batch(SyncBatch batch) {
        return new SyncFrame(BATCH, null, null, null, null, batch, null, null);
    }

    public static SyncFrame bye(int received) {
        return new SyncFrame(BYE, null, null, null, null, null, received, null);
    }

    public static SyncFrame busy(String reason) {
        return new SyncFrame(BUSY, null, null, null, null, null, null, reason);
    }

    public boolean is(String expected) {
        return expected.equals(type);
    }
}
