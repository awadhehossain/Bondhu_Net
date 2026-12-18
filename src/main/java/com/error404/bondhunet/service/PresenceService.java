package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Who is using BondhuNet through THIS laptop right now. A laptop running the app is a node; a phone or
 * laptop that only opens it in a browser is a client of that node. Every page and every 3-second feed
 * poll touches the user, so someone counts as online while they were seen in the last 20 seconds.
 * Kept in memory only (a restart clears it), shared with other laptops as a count in the UDP beacon.
 */
@Service
public class PresenceService {

    public static final long ONLINE_MS = 20_000;
    private static final long FORGET_MS = 10 * 60_000;

    /** key: random per visit, so the map can animate new dots without showing user IDs. */
    public record Seen(String key, Long userId, String name, String role, String device,
                       long firstSeen, long lastSeen) {
    }

    private final ConcurrentHashMap<Long, Seen> seen = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    @Autowired
    public PresenceService() {
        this(System::currentTimeMillis);
    }

    PresenceService(LongSupplier clock) {
        this.clock = clock;
    }

    public void touch(User user, String userAgent) {
        long now = clock.getAsLong();
        String device = deviceOf(userAgent);
        seen.compute(user.getId(), (id, old) -> {
            boolean back = old == null || now - old.lastSeen() > ONLINE_MS;
            return new Seen(back ? UUID.randomUUID().toString().substring(0, 8) : old.key(), id,
                    user.getFullName(), user.getRole().getLabel(), device, back ? now : old.firstSeen(), now);
        });
    }

    /** On logout the dot goes at once instead of after 20 seconds. */
    public void forget(Long userId) {
        if (userId != null) {
            seen.remove(userId);
        }
    }

    /** Online users, the earliest first, so a newcomer's dot is added at the end. */
    public List<Seen> online() {
        long now = clock.getAsLong();
        seen.values().removeIf(s -> now - s.lastSeen() > FORGET_MS);
        return seen.values().stream()
                .filter(s -> now - s.lastSeen() <= ONLINE_MS)
                .sorted(Comparator.comparingLong(Seen::firstSeen))
                .toList();
    }

    public int count() {
        return online().size();
    }

    static String deviceOf(String userAgent) {
        if (userAgent == null) {
            return "computer";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("ipad") || ua.contains("tablet")) {
            return "tablet";
        }
        if (ua.contains("mobi") || ua.contains("android") || ua.contains("iphone")) {
            return "phone";
        }
        return "computer";
    }
}
