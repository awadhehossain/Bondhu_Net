package com.error404.bondhunet.sync;

import com.error404.bondhunet.config.NetworkProperties;
import com.error404.bondhunet.entity.SyncDirection;
import com.error404.bondhunet.entity.SyncLog;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.repository.SyncLogRepository;
import com.error404.bondhunet.service.PeerService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Starts and stops Phase 3 sync and keeps its status for the Network page.
 * Threads: bn-tcp-acceptor, bn-sync-1..4 (worker pool), bn-gossip, bn-db-writer.
 * It starts only when the app is fully ready (after the demo data is created), and its stop()
 * closes the server socket and shuts down every thread when the app stops.
 */
@Service
public class SyncService implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(SyncService.class);

    /** The latest session with one laptop, for "synced 4 s ago". */
    public record PeerSync(long at, boolean ok, int sent, int received, String error) {
    }

    private final NetworkProperties props;
    private final NodeIdentity self;
    private final SyncStore store;
    private final PeerService peerService;
    private final SyncLogRepository syncLogRepository;
    private final ObjectMapper mapper;
    private final PeerAuth auth;
    /** nodeId -> result of the last network-key check in a sync session (true = verified). */
    private final Map<String, Boolean> verifiedByPeer = new ConcurrentHashMap<>();

    private final Set<String> activePeers = ConcurrentHashMap.newKeySet();
    private final Map<String, PeerSync> lastByPeer = new ConcurrentHashMap<>();
    private final AtomicLong totalSent = new AtomicLong();
    private final AtomicLong totalReceived = new AtomicLong();

    private ExecutorService workers;
    private DbWriter dbWriter;
    private TcpSyncServer server;
    private GossipScheduler gossip;
    private volatile boolean running;
    private volatile String status = "Starting…";

    public SyncService(NetworkProperties props, NodeIdentity self, SyncStore store, PeerService peerService,
                       SyncLogRepository syncLogRepository, ObjectMapper mapper, PeerAuth auth) {
        this.auth = auth;
        this.props = props;
        this.self = self;
        this.store = store;
        this.peerService = peerService;
        this.syncLogRepository = syncLogRepository;
        this.mapper = mapper;
    }

    /** Wait until the app (and the demo data) is ready, then start. */
    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        start();
    }

    @Override
    public boolean isAutoStartup() {
        return false;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        NetworkProperties.Sync cfg = props.sync();
        if (!cfg.enabled()) {
            status = "Turned off in application.properties";
            log.info("Sync is turned off");
            return;
        }
        AtomicInteger n = new AtomicInteger();
        workers = Executors.newFixedThreadPool(cfg.workers(),
                r -> Thread.ofPlatform().name("bn-sync-" + n.incrementAndGet()).daemon(true).unstarted(r));
        dbWriter = new DbWriter(store, result -> log.info(
                "Saved from sync: {} channel(s), {} new message(s), {} removal(s), {} setting(s), {} account change(s)",
                result.channels(), result.messagesAdded(), result.messagesRemoved(), result.settings(),
                result.accounts()));
        dbWriter.start();

        SyncContext ctx = new SyncContext(self.getNodeId(), self.getNodeName(), store, dbWriter::submit,
                mapper, activePeers, cfg.readTimeoutMs(), auth);
        auth.logOnStartup();
        server = new TcpSyncServer(self.getTcpPort(), workers, ctx, this::record);
        try {
            server.start();
        } catch (IOException e) {
            status = "TCP port " + self.getTcpPort() + " is busy: " + e.getMessage();
            log.warn("Sync server could not start on port {} ({}). Another BondhuNet may be running; "
                    + "use another bondhunet.tcp.port.", self.getTcpPort(), e.getMessage());
        }
        gossip = new GossipScheduler(this::targets, workers, ctx, this::record, cfg.gossipIntervalMs(),
                cfg.peersPerRound(), cfg.connectTimeoutMs());
        gossip.start();
        running = true;
        if (status.startsWith("Starting")) {
            status = "Listening on TCP " + self.getTcpPort() + ", gossip every " + cfg.gossipIntervalMs() / 1000 + " s";
        }
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        if (gossip != null) {
            gossip.stop();
        }
        if (server != null) {
            server.stop();
        }
        if (workers != null) {
            workers.shutdown();
            try {
                workers.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (dbWriter != null) {
            dbWriter.stop();
        }
        status = "Stopped";
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Stop sync before UDP discovery and before the database closes. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1;
    }

    // ---------- status for the UI ----------

    public String getStatus() {
        return status;
    }

    public long getGossipIntervalMs() {
        return props.sync().gossipIntervalMs();
    }

    public long getNextSyncInMs() {
        return gossip == null ? getGossipIntervalMs() : gossip.nextRoundInMs();
    }

    /**
     * VERIFIED: it proved it knows the network key in a sync session. REJECTED: wrong key (its beacon or
     * its handshake failed). CHECKING: not synced with yet.
     */
    public String trustOf(com.error404.bondhunet.entity.Peer peer) {
        if (!peerService.beaconVerified(peer)) {
            return "REJECTED";
        }
        Boolean verified = verifiedByPeer.get(peer.getNodeId());
        return verified == null ? "CHECKING" : verified ? "VERIFIED" : "REJECTED";
    }

    public String networkKeyFingerprint() {
        return auth.fingerprint();
    }

    public boolean usesDefaultNetworkKey() {
        return auth.usesDefaultKey();
    }

    public Optional<PeerSync> lastSync(String nodeId) {
        return Optional.ofNullable(lastByPeer.get(nodeId));
    }

    public long getTotalSent() {
        return totalSent.get();
    }

    public long getTotalReceived() {
        return totalReceived.get();
    }

    public int getQueued() {
        return dbWriter == null ? 0 : dbWriter.queued();
    }

    /** "Sync now": one gossip round right away. Returns how many sessions started. */
    public int syncNow() {
        return running && gossip != null ? gossip.roundNow() : 0;
    }

    // ---------- internals ----------

    private List<GossipScheduler.Target> targets() {
        return peerService.online().stream()
                .filter(p -> !p.getNodeId().equals(self.getNodeId()))
                .filter(peerService::beaconVerified)   // a laptop without our network key isn't even asked
                .map(p -> new GossipScheduler.Target(p.getNodeId(), p.getNodeName(), p.getIpAddress(), p.getTcpPort()))
                .toList();
    }

    /** Called on a sync worker thread after every session. */
    private void record(SyncResult r) {
        if (r.peerNodeId() == null) {
            return;
        }
        if (r.ok()) {
            verifiedByPeer.put(r.peerNodeId(), true);
            lastByPeer.put(r.peerNodeId(), new PeerSync(r.finishedAt(), true, r.sent(), r.received(), null));
            totalSent.addAndGet(r.sent());
            totalReceived.addAndGet(r.received());
            if (r.sent() + r.received() > 0) {
                log.info("Synced with {}: sent {}, received {} ({} ms, {} thread)", r.peerName(), r.sent(),
                        r.received(), r.finishedAt() - r.startedAt(), Thread.currentThread().getName());
                saveLog(r);
            }
        } else if (r.rejected()) {
            verifiedByPeer.put(r.peerNodeId(), false);
            lastByPeer.compute(r.peerNodeId(), (id, old) -> new PeerSync(
                    old == null ? 0 : old.at(), false, 0, 0, r.error()));
            log.warn("Sync with {} refused. {}", r.peerName(), r.error());
        } else if (r.error() == null || !r.error().startsWith("busy")) {
            lastByPeer.compute(r.peerNodeId(), (id, old) -> new PeerSync(
                    old == null ? 0 : old.at(), false, 0, 0, r.error()));
            log.debug("Sync with {} failed: {}", r.peerName(), r.error());
        }
    }

    /** One sync_log row per direction, only when something was exchanged (keeps the table small). */
    private void saveLog(SyncResult r) {
        try {
            LocalDateTime started = LocalDateTime.ofInstant(Instant.ofEpochMilli(r.startedAt()), ZoneId.systemDefault());
            LocalDateTime finished = LocalDateTime.ofInstant(Instant.ofEpochMilli(r.finishedAt()), ZoneId.systemDefault());
            if (r.sent() > 0) {
                syncLogRepository.save(new SyncLog(r.peerNodeId(), SyncDirection.SENT, r.sent(), started, finished));
            }
            if (r.received() > 0) {
                syncLogRepository.save(new SyncLog(r.peerNodeId(), SyncDirection.RECEIVED, r.received(), started, finished));
            }
        } catch (RuntimeException e) {
            log.debug("Couldn't write sync_log: {}", e.toString());
        }
    }
}
