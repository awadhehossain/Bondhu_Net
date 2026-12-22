package com.error404.bondhunet.sync;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** One test "laptop": an in-memory store and a real TCP sync server on a free port of this computer. */
class TestLaptop implements AutoCloseable {

    final String nodeId;
    final String name;
    final InMemorySyncStore store;
    final Set<String> active = ConcurrentHashMap.newKeySet();
    final List<SyncResult> results = new ArrayList<>();
    final SyncContext ctx;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final TcpSyncServer server;
    private GossipScheduler gossip;

    TestLaptop(String name) throws IOException {
        this(name, null);
    }

    static final String KEY = "test-network-key";

    TestLaptop(String name, DbWriter writer) throws IOException {
        this(name, writer, KEY);
    }

    /**
     * @param writer when given, received batches go through a DbWriter thread (as in the app)
     * @param networkKey the shared secret; a laptop with another key must be rejected
     */
    TestLaptop(String name, DbWriter writer, String networkKey) throws IOException {
        this.name = name;
        this.nodeId = UUID.nameUUIDFromBytes(name.getBytes()).toString();
        this.store = new InMemorySyncStore(nodeId);
        this.ctx = new SyncContext(nodeId, name, store, writer != null ? writer::submit : store::apply,
                new ObjectMapper(), active, 5_000, new PeerAuth(networkKey));
        this.server = new TcpSyncServer(0, workers, ctx, this::remember);
        server.start();
    }

    /** One client session with another laptop, like one gossip pick. */
    SyncResult syncWith(TestLaptop other) throws IOException {
        if (!active.add(other.nodeId)) {
            return SyncResult.failed(other.nodeId, other.name, true, "busy here", 0);
        }
        try {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", other.port()), 2_000);
            SyncResult r = SyncSession.runClient(socket, other.nodeId, other.name, ctx);
            remember(r);
            return r;
        } finally {
            active.remove(other.nodeId);
        }
    }

    /** Real gossip: every intervalMs, sync with up to 2 random laptops from the list. */
    void startGossip(List<TestLaptop> everyone, long intervalMs) {
        gossip = new GossipScheduler(() -> everyone.stream()
                .map(l -> new GossipScheduler.Target(l.nodeId, l.name, "127.0.0.1", l.port())).toList(),
                workers, ctx, this::remember, intervalMs, 2, 2_000);
        gossip.start();
    }

    int port() {
        return server.port();
    }

    private synchronized void remember(SyncResult r) {
        results.add(r);
    }

    @Override
    public void close() throws InterruptedException {
        if (gossip != null) {
            gossip.stop();
        }
        server.stop();
        workers.shutdown();
        workers.awaitTermination(3, TimeUnit.SECONDS);
    }
}
