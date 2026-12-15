package com.error404.bondhunet.dto;

import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.Peer;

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

    public record MessageView(Long id, String author, Long authorId, String authorBatch, String content, String type,
                              long lamportClock, LocalDateTime createdAt, boolean verified) {
        public static MessageView of(Message m) {
            String batch = m.getAuthor() == null ? null : m.getAuthor().getBatch();
            return new MessageView(m.getId(), m.getAuthorName(), m.getAuthorId(), batch, m.getContent(),
                    m.getType().name(), m.getLamportClock(), m.getCreatedAt(), m.isVerified());
        }
    }

    public record PeerView(String nodeName, String ipAddress, int tcpPort, String status, long lastSeenSecondsAgo) {
        public static PeerView of(Peer p) {
            long ago = Math.max(0, Duration.between(p.getLastSeen(), LocalDateTime.now()).toSeconds());
            return new PeerView(p.getNodeName(), p.getIpAddress(), p.getTcpPort(), p.getStatus().name(), ago);
        }
    }

    public record NodeView(String nodeId, String nodeName, int tcpPort) {
    }

    public record DiscoveryView(boolean running, String status, long beaconIntervalMs, long nextBeaconInMs) {
    }

    public record NetworkResponse(NodeView node, DiscoveryView discovery, List<PeerView> peers) {
    }
}
