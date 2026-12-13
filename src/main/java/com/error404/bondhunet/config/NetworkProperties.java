package com.error404.bondhunet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** All "bondhunet.*" settings from application.properties. */
@ConfigurationProperties(prefix = "bondhunet")
public record NetworkProperties(
        @DefaultValue Node node,
        @DefaultValue Udp udp,
        @DefaultValue Tcp tcp,
        @DefaultValue Discovery discovery) {

    public record Node(@DefaultValue("") String name) {
    }

    public record Udp(@DefaultValue("230.1.1.1") String group,
                      @DefaultValue("4446") int port,
                      @DefaultValue("") String networkInterface) {
    }

    public record Tcp(@DefaultValue("9000") int port) {
    }

    public record Discovery(@DefaultValue("true") boolean enabled,
                            @DefaultValue("3000") long beaconIntervalMs,
                            @DefaultValue("15000") long peerTimeoutMs) {
    }
}
