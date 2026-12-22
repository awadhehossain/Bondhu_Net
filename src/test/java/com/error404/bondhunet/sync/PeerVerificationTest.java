package com.error404.bondhunet.sync;

import com.error404.bondhunet.network.HelloPacket;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Peer verification: the network-key handshake, HMAC on every frame, and signed beacons. */
class PeerVerificationTest {

    private static final String ID = "0b6f1c2e-3d4a-4b5c-8d9e-0f1a2b3c4d5e";

    @Test
    void laptopsWithTheSameKeySync() throws Exception {
        try (TestLaptop a = new TestLaptop("A"); TestLaptop b = new TestLaptop("B")) {
            a.store.post("general", "hello from A");
            SyncResult r = b.syncWith(a);
            assertTrue(r.ok(), r.error());
            assertFalse(r.rejected());
            assertEquals(a.store.snapshot(), b.store.snapshot());
        }
    }

    @Test
    void aLaptopWithAnotherKeyIsRejectedOnBothSidesAndGetsNothing() throws Exception {
        try (TestLaptop a = new TestLaptop("A");
             TestLaptop evil = new TestLaptop("Evil", null, "guessed-key")) {
            a.store.post("general", "secret notice");
            String before = evil.store.snapshot();

            SyncResult asked = evil.syncWith(a);       // the stranger starts
            assertFalse(asked.ok());
            assertTrue(asked.rejected(), asked.error());
            SyncResult asking = a.syncWith(evil);      // and the other way round
            assertTrue(asking.rejected(), asking.error());

            assertEquals(before, evil.store.snapshot(), "nothing reached the stranger");
            assertEquals(0, evil.store.messageCount(), "no message reached the stranger");
            // The server side records the rejection too (shown as "Rejected" on its Network page)
            long deadline = System.currentTimeMillis() + 3_000;
            while (System.currentTimeMillis() < deadline && a.results.stream().noneMatch(SyncResult::rejected)) {
                Thread.sleep(20);
            }
            assertTrue(a.results.stream().anyMatch(x -> !x.initiatedHere() && x.rejected()));
        }
    }

    @Test
    void aFrameChangedOnTheWayIsCaught() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        byte[] key = new PeerAuth("k").sessionKey("nonce-client-0001", "nonce-server-0001");
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        SecureFrames writer = new SecureFrames(null, new DataOutputStream(wire), mapper, key);
        writer.send(SyncFrame.bye(1));
        writer.send(SyncFrame.bye(2));
        byte[] bytes = wire.toByteArray();

        // Untouched: both frames read fine
        SecureFrames reader = new SecureFrames(new DataInputStream(new ByteArrayInputStream(bytes)), null, mapper, key);
        assertEquals(1, reader.receive().received());
        assertEquals(2, reader.receive().received());

        // One digit changed in the second frame ("received":2 -> 3)
        byte[] changed = bytes.clone();
        int at = new String(changed, java.nio.charset.StandardCharsets.ISO_8859_1).lastIndexOf("\"received\":2") + 11;
        changed[at] = '3';
        SecureFrames tampered = new SecureFrames(new DataInputStream(new ByteArrayInputStream(changed)), null, mapper, key);
        assertEquals(1, tampered.receive().received());
        IOException e = expectIo(tampered);
        assertTrue(e.getMessage().startsWith(PeerAuth.REJECTED), e.getMessage());

        // Frames swapped (replay / reorder): the frame number breaks the check
        int first = 4 + readLength(bytes, 0) + SecureFrames.MAC_BYTES;
        byte[] swapped = new byte[bytes.length];
        System.arraycopy(bytes, first, swapped, 0, bytes.length - first);
        System.arraycopy(bytes, 0, swapped, bytes.length - first, first);
        expectIo(new SecureFrames(new DataInputStream(new ByteArrayInputStream(swapped)), null, mapper, key));

        // Another session key (another session or another network key)
        byte[] other = new PeerAuth("k").sessionKey("nonce-client-0002", "nonce-server-0001");
        expectIo(new SecureFrames(new DataInputStream(new ByteArrayInputStream(bytes)), null, mapper, other));
    }

    @Test
    void proofsNeedTheKeyAndCantBeReusedForTheOtherRole() {
        PeerAuth auth = new PeerAuth("campus-secret");
        String proof = auth.proof("server", "nc-aaaaaaaaaaaaaaaa", "ns-bbbbbbbbbbbbbbbb", "S", "C");
        assertTrue(auth.checkProof(proof, "server", "nc-aaaaaaaaaaaaaaaa", "ns-bbbbbbbbbbbbbbbb", "S", "C"));
        assertFalse(auth.checkProof(proof, "client", "nc-aaaaaaaaaaaaaaaa", "ns-bbbbbbbbbbbbbbbb", "S", "C"));
        assertFalse(auth.checkProof(proof, "server", "nc-aaaaaaaaaaaaaaaa", "ns-cccccccccccccccc", "S", "C"));
        assertFalse(new PeerAuth("guessed").checkProof(proof, "server", "nc-aaaaaaaaaaaaaaaa",
                "ns-bbbbbbbbbbbbbbbb", "S", "C"));
        assertFalse(auth.checkProof(null, "server", "nc-aaaaaaaaaaaaaaaa", "ns-bbbbbbbbbbbbbbbb", "S", "C"));
        assertTrue(auth.fingerprint().matches("[0-9a-f]{8}"));
        assertEquals(auth.fingerprint(), new PeerAuth("campus-secret").fingerprint());
        assertFalse(auth.fingerprint().equals(new PeerAuth("guessed").fingerprint()));
    }

    @Test
    void beaconsAreSignedAndAChangedOneFails() throws Exception {
        PeerAuth auth = new PeerAuth("campus-secret");
        HelloPacket unsigned = new HelloPacket(HelloPacket.TYPE, ID, "Laptop-A", 9000, 42, 3, 8080, null);
        HelloPacket signed = unsigned.signed(auth.beaconMac(unsigned));
        ObjectMapper mapper = new ObjectMapper();
        HelloPacket received = mapper.readValue(mapper.writeValueAsBytes(signed), HelloPacket.class);
        assertTrue(auth.checkBeacon(received));
        assertFalse(new PeerAuth("guessed").checkBeacon(received), "another key");
        assertFalse(auth.checkBeacon(unsigned), "no signature");
        HelloPacket changed = new HelloPacket(HelloPacket.TYPE, ID, "Laptop-A", 9000, 42, 3, 9999, signed.mac());
        assertFalse(auth.checkBeacon(changed), "web port changed on the way");
    }

    private static int readLength(byte[] b, int at) {
        return ((b[at] & 0xff) << 24) | ((b[at + 1] & 0xff) << 16) | ((b[at + 2] & 0xff) << 8) | (b[at + 3] & 0xff);
    }

    private static IOException expectIo(SecureFrames frames) {
        try {
            frames.receive();
        } catch (IOException e) {
            return e;
        }
        throw new AssertionError("expected the frame to be refused");
    }
}
