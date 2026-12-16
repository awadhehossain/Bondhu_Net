package com.error404.bondhunet.sync;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * TCP is a stream of bytes with no message boundaries, so every frame is sent as
 * a 4-byte length followed by that many bytes of UTF-8 JSON. The reader first reads the
 * length, then exactly that many bytes (readFully), so frames never run into each other.
 */
public final class FrameCodec {

    /** Refuse frames above 16 MB, so a broken or hostile peer can't make us allocate huge buffers. */
    public static final int MAX_FRAME_BYTES = 16 * 1024 * 1024;

    private FrameCodec() {
    }

    public static void write(DataOutputStream out, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FRAME_BYTES) {
            throw new IOException("Frame too large: " + bytes.length + " bytes");
        }
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    public static String read(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw new IOException("Bad frame length: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static void send(DataOutputStream out, ObjectMapper mapper, SyncFrame frame) throws IOException {
        write(out, mapper.writeValueAsString(frame));
    }

    public static SyncFrame receive(DataInputStream in, ObjectMapper mapper) throws IOException {
        return mapper.readValue(read(in), SyncFrame.class);
    }
}
