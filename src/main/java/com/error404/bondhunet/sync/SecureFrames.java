package com.error404.bondhunet.sync;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

/**
 * Frames after the handshake: 4-byte length + JSON (as before) + a 32-byte HMAC-SHA256 of
 * (frame number + JSON) made with the session key. The number counts up in each direction, so a
 * frame that is changed, dropped, repeated or reordered on the way fails the check.
 */
final class SecureFrames {

    static final int MAC_BYTES = 32;

    private final DataInputStream in;
    private final DataOutputStream out;
    private final ObjectMapper mapper;
    private final byte[] sessionKey;
    private long sent;
    private long received;

    SecureFrames(DataInputStream in, DataOutputStream out, ObjectMapper mapper, byte[] sessionKey) {
        this.in = in;
        this.out = out;
        this.mapper = mapper;
        this.sessionKey = sessionKey;
    }

    void send(SyncFrame frame) throws IOException {
        byte[] json = mapper.writeValueAsString(frame).getBytes(StandardCharsets.UTF_8);
        if (json.length > FrameCodec.MAX_FRAME_BYTES) {
            throw new IOException("Frame too large: " + json.length + " bytes");
        }
        byte[] mac = mac(sent++, json);
        out.writeInt(json.length);
        out.write(json);
        out.write(mac);
        out.flush();
    }

    SyncFrame receive() throws IOException {
        int length = in.readInt();
        if (length < 0 || length > FrameCodec.MAX_FRAME_BYTES) {
            throw new IOException("Bad frame length: " + length);
        }
        byte[] json = new byte[length];
        in.readFully(json);
        byte[] mac = new byte[MAC_BYTES];
        in.readFully(mac);
        if (!MessageDigest.isEqual(mac, mac(received++, json))) {
            throw new IOException(PeerAuth.REJECTED + "a frame failed its HMAC check (changed on the way?)");
        }
        return mapper.readValue(json, SyncFrame.class);
    }

    private byte[] mac(long number, byte[] json) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(sessionKey, "HmacSHA256"));
            mac.update(ByteBuffer.allocate(8).putLong(number).array());
            return mac.doFinal(json);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
