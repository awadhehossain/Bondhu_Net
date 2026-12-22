package com.error404.bondhunet.dto;

import com.error404.bondhunet.entity.Peer;
import com.error404.bondhunet.sync.SyncService;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Small records used as JSON request and response bodies. */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record ThemeRequest(String theme) {
    }

    public record ThemeResponse(String theme) {
    }

    /** A 6-digit code typed into the tiles (join a channel, or verify sign-up / login). */
    public record CodeRequest(String code) {
    }

    /**
     * Answer for the code tiles. ok = true plays the success animation with title and subtitle,
     * then "Continue" goes to redirect. ok = false shows message in red (or goes to redirect if set).
     */
    public record CodeResponse(boolean ok, String status, String title, String subtitle,
                               String redirect, String message) {

        public static CodeResponse success(String status, String title, String subtitle, String redirect) {
            return new CodeResponse(true, status, title, subtitle, redirect, null);
        }

        public static CodeResponse failure(String status, String message, String redirect) {
            return new CodeResponse(false, status, null, null, redirect, message);
        }
    }

    /** status is "sent", "wait" or "no_session". */
    public record ResendResponse(String status, long retryInSeconds, String message) {
    }

    /** Landing-page numbers. students, teachers and classReps come from one GROUP BY role query. */
    public record StatsResponse(long users, long students, long teachers, long classReps,
                                long messages, long channels, long peersOnline) {
    }

    /** One message for the live feed (app.js draws it like the server-rendered ones). */
    public record MessageView(Long id, String author, Long authorId, String authorBatch, String authorRole,
                              String content, String type, long lamportClock, String time, String isoTime,
                              boolean mine, boolean canDelete, String via) {
    }

    /** New messages after the last one the page has, and recently removed ones to take away. */
    public record FeedResponse(List<MessageView> messages, List<Long> removedIds) {
    }

    /** A laptop nearby, with its last sync (lastSyncSecondsAgo is null when we haven't synced yet). */
    /**
     * onlineUsers: people using BondhuNet through that laptop right now (from its UDP beacon).
     * trust: VERIFIED (proved it has our network key), REJECTED (different key) or CHECKING.
     */
    public record PeerView(String nodeName, String ipAddress, int tcpPort, String status, long lastSeenSecondsAgo,
                           Long lastSyncSecondsAgo, boolean lastSyncOk, int lastSent, int lastReceived,
                           int onlineUsers, String trust) {
        public static PeerView of(Peer p, SyncService.PeerSync sync, int onlineUsers, String trust) {
            long ago = Math.max(0, Duration.between(p.getLastSeen(), LocalDateTime.now()).toSeconds());
            Long syncAgo = sync == null || sync.at() == 0 ? null
                    : Math.max(0, (System.currentTimeMillis() - sync.at()) / 1000);
            return new PeerView(p.getNodeName(), p.getIpAddress(), p.getTcpPort(), p.getStatus().name(), ago,
                    syncAgo, sync != null && sync.ok(), sync == null ? 0 : sync.sent(), sync == null ? 0 : sync.received(),
                    onlineUsers, trust);
        }
    }

    /** keyFingerprint: first 8 hex digits of SHA-256(network key); the same on every laptop of one network. */
    public record SyncView(boolean running, String status, long gossipIntervalMs, long nextSyncInMs,
                           long totalSent, long totalReceived, int queued, String keyFingerprint) {
    }

    public record NodeView(String nodeId, String nodeName, int tcpPort) {
    }

    public record DiscoveryView(boolean running, String status, long beaconIntervalMs, long nextBeaconInMs) {
    }

    /**
     * One person online through this laptop: a small dot on the network map.
     * Only an admin sees names; everyone else sees "You" for their own dot and the device for the others.
     */
    public record OnlineView(String key, String label, String device, boolean me) {
        public static OnlineView of(com.error404.bondhunet.service.PresenceService.Seen s, Long viewerId,
                                    boolean viewerIsAdmin) {
            boolean me = s.userId().equals(viewerId);
            String label = me ? "You (" + s.device() + ")"
                    : viewerIsAdmin ? s.name() + " · " + s.role() + " · " + s.device()
                    : "Someone on a " + s.device();
            return new OnlineView(s.key(), label, s.device(), me);
        }
    }

    public record NetworkResponse(NodeView node, DiscoveryView discovery, SyncView sync, List<PeerView> peers,
                                  List<OnlineView> online) {
    }
}
