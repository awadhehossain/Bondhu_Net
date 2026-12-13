package com.error404.bondhunet.network;

import com.error404.bondhunet.config.NetworkProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Who this laptop is on the mesh. The node ID is created once and saved in
 * ~/.bondhunet/node-&lt;tcpPort&gt;.id, so it stays the same after a restart.
 */
@Component
public class NodeIdentity {

    private static final Logger log = LoggerFactory.getLogger(NodeIdentity.class);

    private final String nodeId;
    private final String nodeName;
    private final int tcpPort;

    public NodeIdentity(NetworkProperties props) {
        this.tcpPort = props.tcp().port();
        this.nodeId = loadOrCreateId(tcpPort);
        this.nodeName = pickName(props.node().name());
        log.info("This node is '{}' ({}) on TCP port {}", nodeName, nodeId, tcpPort);
    }

    private static String loadOrCreateId(int tcpPort) {
        Path file = Path.of(System.getProperty("user.home"), ".bondhunet", "node-" + tcpPort + ".id");
        try {
            if (Files.exists(file)) {
                String saved = Files.readString(file, StandardCharsets.UTF_8).trim();
                UUID.fromString(saved); // throws if the file was edited by hand
                return saved;
            }
            String fresh = UUID.randomUUID().toString();
            Files.createDirectories(file.getParent());
            Files.writeString(file, fresh, StandardCharsets.UTF_8);
            return fresh;
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Could not read or save the node ID file ({}); using a temporary ID.", e.getMessage());
            return UUID.randomUUID().toString();
        }
    }

    private static String pickName(String configured) {
        if (configured != null && !configured.isBlank()) {
            return limit(configured.trim());
        }
        try {
            return limit(InetAddress.getLocalHost().getHostName());
        } catch (IOException e) {
            return "BondhuNet-node";
        }
    }

    private static String limit(String name) {
        return name.length() > 50 ? name.substring(0, 50) : name;
    }

    public String getNodeId() { return nodeId; }

    /** First 8 characters of the node ID, for display. */
    public String getShortId() { return nodeId.substring(0, 8); }

    public String getNodeName() { return nodeName; }

    public int getTcpPort() { return tcpPort; }
}
