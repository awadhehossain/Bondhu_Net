package com.error404.bondhunet.network;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The UDP multicast beacon every node sends every 3 seconds:
 * {"type":"HELLO","nodeId":"...","nodeName":"...","tcpPort":9000,"messageCount":42,"onlineUsers":3,"webPort":8080}
 * onlineUsers: people using BondhuNet through that laptop right now (0 from older versions).
 * webPort: where browsers open that laptop, so they can move there if their laptop goes off (failover).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HelloPacket(String type, String nodeId, String nodeName, int tcpPort, long messageCount,
                          int onlineUsers, int webPort) {

    public static final String TYPE = "HELLO";

    public boolean isValid() {
        return TYPE.equals(type) && nodeId != null && nodeId.length() == 36 && tcpPort > 0 && tcpPort < 65536;
    }
}
