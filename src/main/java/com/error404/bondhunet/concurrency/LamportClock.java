package com.error404.bondhunet.concurrency;

import com.error404.bondhunet.repository.MessageRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Lamport logical clock. Laptop clocks disagree, so messages are ordered by this
 * counter instead of wall-clock time.
 * - Local event (posting a message): clock = clock + 1
 * - Receiving an event by sync:       clock = max(clock, received) + 1
 * The same clock also stamps removals and channel changes, so every change can travel in order.
 * AtomicLong makes both steps safe when several threads use the clock at once.
 */
@Component
public class LamportClock {

    private final AtomicLong value = new AtomicLong();
    private final MessageRepository messageRepository;

    public LamportClock(MessageRepository messageRepository) {
        this.messageRepository = messageRepository;
    }

    /** Continue from the highest clock already stored (messages, removals, channels, settings), so order survives a restart. */
    @PostConstruct
    void init() {
        value.set(messageRepository.findMaxLamportClock());
    }

    public long tick() {
        return value.incrementAndGet();
    }

    public long observe(long received) {
        return value.accumulateAndGet(received, (local, remote) -> Math.max(local, remote) + 1);
    }

    public long current() {
        return value.get();
    }
}
