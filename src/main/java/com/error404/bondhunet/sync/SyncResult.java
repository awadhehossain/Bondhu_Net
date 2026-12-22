package com.error404.bondhunet.sync;

/** How one sync session with one peer went. */
public record SyncResult(String peerNodeId, String peerName, boolean initiatedHere, int sent, int received,
                         boolean ok, String error, long startedAt, long finishedAt) {

    /** The other laptop failed the network-key check (or a frame failed its HMAC). */
    public boolean rejected() {
        return error != null && error.startsWith(PeerAuth.REJECTED);
    }

    public static SyncResult failed(String peerNodeId, String peerName, boolean initiatedHere, String error,
                                    long startedAt) {
        return new SyncResult(peerNodeId, peerName, initiatedHere, 0, 0, false, error, startedAt,
                System.currentTimeMillis());
    }
}
