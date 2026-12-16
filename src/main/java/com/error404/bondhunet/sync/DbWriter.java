package com.error404.bondhunet.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Producer-consumer: the sync worker threads (producers) put received batches on a BlockingQueue;
 * this one thread (consumer) takes them and writes them to MySQL. With a single writer, two sessions
 * that receive the same message at once can never insert it twice or fight over the same rows.
 * Before queueing, ConcurrentHashMap.putIfAbsent drops messages that are already queued or stored.
 */
public class DbWriter {

    private static final Logger log = LoggerFactory.getLogger(DbWriter.class);
    private static final int MAX_REMEMBERED = 100_000;
    private static final SyncBatch STOP = new SyncBatch(List.of(), List.of());

    private final SyncStore store;
    private final Consumer<SyncStore.ApplyResult> onApplied;
    private final BlockingQueue<SyncBatch> queue = new LinkedBlockingQueue<>(1_000);
    /** Message keys already queued or written: UUID for a new message, UUID + "#removed" for a removal. */
    private final ConcurrentHashMap<String, Boolean> seen = new ConcurrentHashMap<>();
    private final AtomicLong written = new AtomicLong();
    private volatile Thread thread;
    private volatile boolean running;

    public DbWriter(SyncStore store, Consumer<SyncStore.ApplyResult> onApplied) {
        this.store = store;
        this.onApplied = onApplied;
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        thread = Thread.ofPlatform().name("bn-db-writer").daemon(true).start(this::loop);
        log.info("DbWriter thread started");
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        queue.offer(STOP);
        try {
            thread.join(3_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.info("DbWriter thread stopped ({} items written)", written.get());
    }

    /** Called by sync worker threads. Waits up to 2 s if the queue is full (back-pressure). */
    public void submit(SyncBatch batch) {
        if (seen.size() > MAX_REMEMBERED) {
            seen.clear(); // MySQL's UNIQUE key on message_uuid still stops duplicates
        }
        List<SyncMessage> fresh = new ArrayList<>();
        for (SyncMessage m : batch.messages() == null ? List.<SyncMessage>of() : batch.messages()) {
            if (seen.putIfAbsent(key(m), Boolean.TRUE) == null) {
                fresh.add(m);
            }
        }
        SyncBatch filtered = new SyncBatch(batch.channels() == null ? List.of() : batch.channels(), fresh);
        if (filtered.isEmpty()) {
            return;
        }
        try {
            if (!queue.offer(filtered, 2, TimeUnit.SECONDS)) {
                forget(filtered);
                log.warn("DbWriter queue is full; {} items will come again in the next sync", filtered.size());
            }
        } catch (InterruptedException e) {
            forget(filtered);
            Thread.currentThread().interrupt();
        }
    }

    public int queued() {
        return queue.size();
    }

    public long written() {
        return written.get();
    }

    private void loop() {
        while (true) {
            SyncBatch batch;
            try {
                batch = queue.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (batch == STOP) {
                return;
            }
            try {
                SyncStore.ApplyResult result = store.apply(batch);
                written.addAndGet(result.total());
                if (onApplied != null && result.total() > 0) {
                    onApplied.accept(result);
                }
            } catch (RuntimeException e) {
                // Nothing was saved (one transaction); forget the keys so the next sync brings them again
                forget(batch);
                log.warn("Could not save a synced batch of {} items: {}", batch.size(), e.toString());
            }
        }
    }

    private void forget(SyncBatch batch) {
        for (SyncMessage m : batch.messages()) {
            seen.remove(key(m));
        }
    }

    private static String key(SyncMessage m) {
        return m.deleted() ? m.uuid() + "#removed" : m.uuid();
    }
}
