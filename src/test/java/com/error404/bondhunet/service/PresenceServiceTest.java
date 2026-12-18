package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresenceServiceTest {

    private static final String PHONE = "Mozilla/5.0 (Linux; Android 14) Mobile Safari/537.36";
    private static final String MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) Safari/605.1.15";

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final PresenceService presence = new PresenceService(now::get);

    private static User user(long id, String name) {
        User u = new User();
        u.setId(id);
        u.setFullName(name);
        u.setRole(Role.STUDENT);
        return u;
    }

    @Test
    void peopleAreOnlineFor20SecondsAfterTheirLastRequest() {
        presence.touch(user(1, "Rafi"), PHONE);
        now.addAndGet(5_000);
        presence.touch(user(2, "Mitu"), MAC);
        assertEquals(2, presence.count());

        now.addAndGet(16_000); // Rafi quiet for 21 s, Mitu for 16 s
        List<PresenceService.Seen> online = presence.online();
        assertEquals(1, online.size());
        assertEquals("Mitu", online.get(0).name());
        assertEquals("computer", online.get(0).device());
    }

    @Test
    void theNewestPersonComesLastAndKeepsTheirDotWhileOnline() {
        presence.touch(user(1, "Rafi"), PHONE);
        now.addAndGet(1_000);
        presence.touch(user(2, "Mitu"), MAC);
        String rafiKey = presence.online().get(0).key();

        now.addAndGet(3_000);
        presence.touch(user(1, "Rafi"), PHONE); // the feed poll every 3 s
        List<PresenceService.Seen> online = presence.online();
        assertEquals("Rafi", online.get(0).name());
        assertEquals("Mitu", online.get(1).name());
        assertEquals(rafiKey, online.get(0).key(), "same dot while online");

        now.addAndGet(25_000);
        presence.touch(user(1, "Rafi"), PHONE); // back after being away: a new dot
        assertNotEquals(rafiKey, presence.online().get(0).key());
    }

    @Test
    void logoutRemovesTheDotAtOnce() {
        presence.touch(user(1, "Rafi"), PHONE);
        presence.forget(1L);
        assertTrue(presence.online().isEmpty());
    }

    @Test
    void deviceComesFromTheBrowser() {
        assertEquals("phone", PresenceService.deviceOf(PHONE));
        assertEquals("phone", PresenceService.deviceOf("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0) Mobile/15E148"));
        assertEquals("tablet", PresenceService.deviceOf("Mozilla/5.0 (iPad; CPU OS 17_0)"));
        assertEquals("computer", PresenceService.deviceOf(MAC));
        assertEquals("computer", PresenceService.deviceOf(null));
    }
}
