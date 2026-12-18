package com.error404.bondhunet.sync;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 3 sync over real TCP sockets with real JSON, between "laptops" kept in memory. */
class SyncSessionTest {

    @Test
    void twoLaptopsEndUpWithTheSameMessagesAndChannels() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B")) {
            a.store.post("general", "hello from A");
            a.store.post("general", "second from A");
            b.store.createChannel("cse-lab", true, "123456");
            b.store.post("cse-lab", "lab tomorrow");

            SyncResult r = a.syncWith(b);
            assertTrue(r.ok(), String.valueOf(r.error()));
            assertEquals(3, r.sent());      // A's channel "general" + 2 messages
            assertEquals(2, r.received());  // B's channel "cse-lab" + 1 message
            assertEquals(a.store.snapshot(), b.store.snapshot());
            assertEquals("123456", a.store.channel("cse-lab").joinCode());
        }
    }

    @Test
    void theAdminsLoginSettingsSpreadAndTheNewestChangeWins() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B"); TestLaptop c = new TestLaptop("C")) {
            a.store.setSetting("auth.campus_code", "111111");
            a.store.setSetting("auth.mode", "CAMPUS_CODE");
            assertTrue(a.syncWith(b).ok());
            assertTrue(c.syncWith(b).ok());
            assertEquals("111111", c.store.setting("auth.campus_code"));

            c.store.setSetting("auth.campus_code", "222222"); // a later change on another laptop
            b.store.setSetting("auth.bogus", "x");            // unknown settings never spread
            c.syncWith(a);
            b.syncWith(a);
            for (TestLaptop l : List.of(a, b, c)) {
                c.syncWith(l);
            }
            for (TestLaptop l : List.of(a, b, c)) {
                assertEquals("222222", l.store.setting("auth.campus_code"), l.name);
                assertEquals("CAMPUS_CODE", l.store.setting("auth.mode"), l.name);
            }
            assertEquals(null, a.store.setting("auth.bogus"));
        }
    }

    @Test
    void theNextSyncSendsNothingBecauseOfTheVersionVector() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B")) {
            a.store.post("general", "one");
            b.store.post("general", "two");
            a.syncWith(b);
            SyncResult again = b.syncWith(a);
            assertTrue(again.ok());
            assertEquals(0, again.sent());
            assertEquals(0, again.received());
        }
    }

    @Test
    void aRemovalTravelsAndAnOldCopyNeverBringsTheMessageBack() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B"); TestLaptop c = new TestLaptop("C")) {
            String id = a.store.post("general", "oops, wrong channel");
            a.syncWith(b);
            a.syncWith(c);              // C has a live copy
            b.store.remove(id);         // removed on B
            b.syncWith(a);              // A learns the removal
            c.syncWith(a);              // C still had the live copy
            c.syncWith(b);

            for (TestLaptop l : List.of(a, b, c)) {
                assertTrue(l.store.message(id).deleted(), l.name + " still shows the message");
                assertEquals("", l.store.message(id).content());
            }
            assertEquals(a.store.snapshot(), c.store.snapshot());
        }
    }

    @Test
    void deletingAChannelRemovesItsMessagesOnEveryLaptopEvenLateOnes() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B"); TestLaptop c = new TestLaptop("C")) {
            b.store.createChannel("rumours", false, null);
            String first = b.store.post("rumours", "exam cancelled!!");
            b.syncWith(a);
            b.syncWith(c);
            a.store.deleteChannel("rumours");                  // admin on A deletes it
            String late = c.store.post("rumours", "really?");  // C hasn't heard yet
            a.syncWith(b);
            c.syncWith(b);
            c.syncWith(a);
            b.syncWith(a);

            for (TestLaptop l : List.of(a, b, c)) {
                assertTrue(l.store.channel("rumours").deleted(), l.name);
                assertTrue(l.store.message(first).deleted(), l.name + " first");
                assertTrue(l.store.message(late).deleted(), l.name + " late");
            }
            assertEquals(a.store.snapshot(), b.store.snapshot());
            assertEquals(a.store.snapshot(), c.store.snapshot());
        }
    }

    @Test
    void twoLaptopsChangingOneChannelAgreeOnTheNewestVersion() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B")) {
            a.store.createChannel("batch-221", true, "111111");
            a.syncWith(b);
            a.store.createChannel("batch-221", true, "222222"); // new code on A
            b.store.createChannel("batch-221", false, null);    // made public on B, same moment
            a.syncWith(b);
            assertEquals(a.store.snapshot(), b.store.snapshot());
        }
    }

    @Test
    void aSecondSessionWithTheSamePeerIsTurnedAway() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B")) {
            b.active.add(a.nodeId); // B is already syncing with A
            SyncResult r = a.syncWith(b);
            assertFalse(r.ok());
            assertTrue(r.error().startsWith("busy"), r.error());
        }
    }

    @Test
    void randomActivityAndRandomPairsAlwaysConverge() throws Exception {
        Random random = new Random(404);
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B");
             TestLaptop c = new TestLaptop("C"); TestLaptop d = new TestLaptop("D")) {
            List<TestLaptop> all = List.of(a, b, c, d);
            String[] channels = {"general", "cse-notice", "lab"};
            for (int step = 0; step < 60; step++) {
                TestLaptop l = all.get(random.nextInt(4));
                String ch = channels[random.nextInt(3)];
                String id = l.store.post(ch, "msg " + step);
                if (random.nextInt(5) == 0) {
                    l.store.remove(id);
                }
                if (random.nextInt(9) == 0) {
                    l.store.createChannel(ch, random.nextBoolean(), String.valueOf(100000 + step));
                }
                if (random.nextInt(3) == 0) {
                    TestLaptop x = all.get(random.nextInt(4));
                    TestLaptop y = all.get(random.nextInt(4));
                    if (x != y) {
                        SyncResult r = x.syncWith(y);
                        assertTrue(r.ok(), x.name + "->" + y.name + ": " + r.error());
                    }
                }
            }
            // a few full gossip rounds: a ring is enough for everything to reach everyone
            for (int round = 0; round < 3; round++) {
                for (int i = 0; i < 4; i++) {
                    SyncResult r = all.get(i).syncWith(all.get((i + 1) % 4));
                    assertTrue(r.ok(), all.get(i).name + ": " + r.error());
                }
            }
            for (TestLaptop l : all) {
                assertEquals(a.store.snapshot(), l.store.snapshot());
            }
            assertEquals(60, a.store.messageCount());
        }
    }

    @Test
    void realGossipThreadsSpreadAMessageToEveryLaptop() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B");
             TestLaptop c = new TestLaptop("C"); TestLaptop d = new TestLaptop("D")) {
            List<TestLaptop> all = List.of(a, b, c, d);
            String id = c.store.post("cse-notice", "Class test moved to Sunday");
            for (TestLaptop l : all) {
                l.startGossip(all, 150);
            }
            long deadline = System.currentTimeMillis() + 8_000;
            while (System.currentTimeMillis() < deadline
                    && all.stream().anyMatch(l -> l.store.message(id) == null)) {
                Thread.sleep(50);
            }
            for (TestLaptop l : all) {
                assertTrue(l.store.message(id) != null, "gossip didn't reach " + l.name);
            }
        }
    }

    @Test
    void theDbWriterThreadSavesWhatArrives() throws Exception {
        InMemorySyncStore[] holder = new InMemorySyncStore[1];
        SyncStore delegate = new SyncStore() {
            public java.util.Map<String, Long> summary() { return holder[0].summary(); }
            public SyncBatch newerThan(java.util.Map<String, Long> p) { return holder[0].newerThan(p); }
            public ApplyResult apply(SyncBatch batch) { return holder[0].apply(batch); }
        };
        DbWriter writer = new DbWriter(delegate, null);
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B", writer)) {
            holder[0] = b.store;
            writer.start();
            a.store.post("general", "via the queue");
            a.store.post("general", "and again");
            b.syncWith(a);
            b.syncWith(a); // the same items again: putIfAbsent drops them before the queue
            long deadline = System.currentTimeMillis() + 3_000;
            while (writer.written() < 3 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertEquals(3L, writer.written()); // channel + 2 messages, each once
            assertEquals(a.store.snapshot(), b.store.snapshot());
        } finally {
            writer.stop();
        }
    }
}
