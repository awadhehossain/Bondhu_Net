package com.error404.bondhunet.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Gossip: every few seconds, pick 1-2 random online laptops and sync with them. Nobody talks to
 * everyone, yet every message reaches every laptop after a few rounds, like news spreading by word
 * of mouth. A laptop that walks to another Wi-Fi carries the messages there.
 */
public class GossipScheduler {

    private static final Logger log = LoggerFactory.getLogger(GossipScheduler.class);

    /** A laptop we can sync with (from the peers table, filled by UDP discovery). */
    public record Target(String nodeId, String name, String host, int port) {
    }

    private final Supplier<List<Target>> peers;
    private final ExecutorService workers;
    private final SyncContext ctx;
    private final Consumer<SyncResult> onResult;
    private final long intervalMs;
    private final int peersPerRound;
    private final int connectTimeoutMs;
    private final AtomicLong lastRoundAt = new AtomicLong();
    private ScheduledExecutorService timer;

    public GossipScheduler(Supplier<List<Target>> peers, ExecutorService workers, SyncContext ctx,
                           Consumer<SyncResult> onResult, long intervalMs, int peersPerRound, int connectTimeoutMs) {
        this.peers = peers;
        this.workers = workers;
        this.ctx = ctx;
        this.onResult = onResult;
        this.intervalMs = intervalMs;
        this.peersPerRound = peersPerRound;
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public synchronized void start() {
        timer = Executors.newSingleThreadScheduledExecutor(r -> Thread.ofPlatform().name("bn-gossip").daemon(true).unstarted(r));
        lastRoundAt.set(System.currentTimeMillis());
        timer.scheduleAtFixedRate(this::safeRound, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
        log.info("Gossip started: every {} ms with up to {} peers", intervalMs, peersPerRound);
    }

    public synchronized void stop() {
        if (timer != null) {
            timer.shutdownNow();
        }
    }

    /** Milliseconds until the next round, for the "Next sync" ring. */
    public long nextRoundInMs() {
        long elapsed = System.currentTimeMillis() - lastRoundAt.get();
        return Math.max(0, intervalMs - elapsed);
    }

    public long intervalMs() {
        return intervalMs;
    }

    /** One round right now (the "Sync now" button). */
    public int roundNow() {
        return round();
    }

    private void safeRound() {
        try {
            lastRoundAt.set(System.currentTimeMillis());
            round();
        } catch (RuntimeException e) {
            log.warn("Gossip round failed: {}", e.toString()); // never let the timer die
        }
    }

    /** Starts sessions with up to {@code peersPerRound} random peers; returns how many started. */
    private int round() {
        List<Target> candidates = new ArrayList<>(peers.get());
        Collections.shuffle(candidates);
        int started = 0;
        for (Target target : candidates) {
            if (started >= peersPerRound) {
                break;
            }
            if (target.nodeId().equals(ctx.nodeId()) || !ctx.activePeers().add(target.nodeId())) {
                continue; // ourselves, or already syncing with this laptop
            }
            try {
                workers.execute(() -> {
                    try {
                        onResult.accept(syncWith(target));
                    } finally {
                        ctx.activePeers().remove(target.nodeId());
                    }
                });
                started++;
            } catch (RejectedExecutionException e) {
                ctx.activePeers().remove(target.nodeId());
            }
        }
        return started;
    }

    private SyncResult syncWith(Target target) {
        long started = System.currentTimeMillis();
        try {
            // A small random wait, so two laptops that gossip at the same moment rarely collide
            Thread.sleep(ThreadLocalRandom.current().nextInt(300));
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(target.host(), target.port()), connectTimeoutMs);
            return SyncSession.runClient(socket, target.nodeId(), target.name(), ctx);
        } catch (IOException e) {
            return SyncResult.failed(target.nodeId(), target.name(), true, "can't connect: " + e.getMessage(), started);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SyncResult.failed(target.nodeId(), target.name(), true, "stopped", started);
        }
    }
}
