package com.error404.bondhunet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** All "bondhunet.*" settings from application.properties. */
@ConfigurationProperties(prefix = "bondhunet")
public record NetworkProperties(
        @DefaultValue Node node,
        @DefaultValue Udp udp,
        @DefaultValue Tcp tcp,
        @DefaultValue Discovery discovery,
        @DefaultValue Sync sync) {

    public record Node(@DefaultValue("") String name) {
    }

    public record Udp(@DefaultValue("230.1.1.1") String group,
                      @DefaultValue("4446") int port,
                      @DefaultValue("") String networkInterface) {
    }

    public record Tcp(@DefaultValue("9000") int port) {
    }

    /** TCP gossip sync (Phase 3). */
    public record Sync(@DefaultValue("true") boolean enabled,
                       @DefaultValue("5000") long gossipIntervalMs,
                       @DefaultValue("2") int peersPerRound,
                       @DefaultValue("4") int workers,
                       @DefaultValue("3000") int connectTimeoutMs,
                       @DefaultValue("10000") int readTimeoutMs) {
    }

    public record Discovery(@DefaultValue("true") boolean enabled,
                            @DefaultValue("3000") long beaconIntervalMs,
                            @DefaultValue("15000") long peerTimeoutMs) {
    }
}
