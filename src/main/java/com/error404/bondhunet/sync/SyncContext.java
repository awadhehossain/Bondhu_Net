package com.error404.bondhunet.sync;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.function.Consumer;

/**
 * What a sync session needs: who we are, where our data is, where received data goes (the DbWriter),
 * the set of peers we are syncing with right now (one session per peer at a time), and the network key
 * check that every session starts with.
 */
public record SyncContext(String nodeId, String nodeName, SyncStore store, Consumer<SyncBatch> sink,
                          ObjectMapper mapper, Set<String> activePeers, int readTimeoutMs, PeerAuth auth) {
}
