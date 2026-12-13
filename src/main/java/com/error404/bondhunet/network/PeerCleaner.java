package com.error404.bondhunet.network;

import com.error404.bondhunet.service.PeerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Scheduled every 5 seconds on the "bn-peer-cleaner" thread.
 * A peer that has not sent a HELLO for 15 seconds is marked OFFLINE.
 */
public class PeerCleaner implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(PeerCleaner.class);

    private final PeerService peerService;
    private final long timeoutMs;

    public PeerCleaner(PeerService peerService, long timeoutMs) {
        this.peerService = peerService;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public void run() {
        try {
            int changed = peerService.markStale(timeoutMs);
            if (changed > 0) {
                log.info("Marked {} peer(s) offline", changed);
            }
        } catch (Exception e) {
            log.warn("Peer cleanup failed: {}", e.getMessage());
        }
    }
}
