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

    public record JoinRequest(String code) {
    }

    /** status is "joined", "already" or "invalid". */
    public record JoinResponse(String status, String channel, String redirect, String message) {
    }

    public record StatsResponse(long users, long messages, long channels, long peersOnline) {
    }

    public record MessageView(Long id, String author, Long authorId, String content, String type,
                              long lamportClock, LocalDateTime createdAt, boolean verified) {
        public static MessageView of(Message m) {
            return new MessageView(m.getId(), m.getAuthorName(), m.getAuthorId(), m.getContent(),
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
