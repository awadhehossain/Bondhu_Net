package com.error404.bondhunet.sync;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Frames are a 4-byte length + UTF-8 JSON, so several frames on one stream never run together. */
class FrameCodecTest {

    @Test
    void framesComeBackExactlyAndInOrder() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        FrameCodec.write(out, "{\"type\":\"HELLO\"}");
        FrameCodec.write(out, "{\"text\":\"বন্ধু নেট ✓\"}");
        FrameCodec.write(out, "");

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals("{\"type\":\"HELLO\"}", FrameCodec.read(in));
        assertEquals("{\"text\":\"বন্ধু নেট ✓\"}", FrameCodec.read(in));
        assertEquals("", FrameCodec.read(in));
    }

    @Test
    void lengthIsInBytesNotCharacters() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        FrameCodec.write(new DataOutputStream(bytes), "বন্ধু");
        // 4 length bytes + 15 UTF-8 bytes (5 Bangla characters x 3 bytes)
        assertEquals(4 + 15, bytes.size());
    }

    @Test
    void refusesHugeOrNegativeLengths() {
        assertTrue(fails(new byte[] {0x7f, 0, 0, 0}));          // 2 GB
        assertTrue(fails(new byte[] {(byte) 0xff, 0, 0, 0}));   // negative
        assertTrue(fails(new byte[] {0, 0, 0, 10, 'a', 'b'}));  // says 10 bytes, only 2 arrive
    }

    private static boolean fails(byte[] data) {
        try {
            FrameCodec.read(new DataInputStream(new ByteArrayInputStream(data)));
            return false;
        } catch (IOException e) {
            return true;
        }
    }
}
