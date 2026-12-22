package com.error404.bondhunet.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

/**
 * One sync conversation over a TCP socket, as client (the laptop that started it) or server.
 * <pre>
 * client                                        server
 *   AUTH {my id, nonce C}             ------>
 *                                     <------   AUTH {my id, nonce S, proof S}    (or BUSY)
 *   AUTH {proof C}                    ------>
 *   ---- from here every frame carries an HMAC made with the session key ----
 *   HELLO {my summary}                ------>
 *                                     <------   HELLO {my summary}                (or BUSY)
 *                                     <------   BATCH {what you lack}
 *   BATCH {what you lack}             ------>
 *                                     <------   BYE {how many I got}
 * </pre>
 * proof = HMAC(network key, role | nonce C | nonce S | sender | receiver): only a laptop that knows the
 * shared network key can make it, and new nonces every time make an old proof useless. A wrong proof
 * ends the session on both sides as "Rejected", and nothing is exchanged.
 * Each side compares the other's summary (version vector) with its own data and sends only what
 * is missing. Received batches go to the DbWriter queue; this thread never writes to MySQL itself.
 */
public final class SyncSession {

    private static final Logger log = LoggerFactory.getLogger(SyncSession.class);
    private static final String WRONG_KEY = "the other laptop has a different network key";

    private SyncSession() {
    }

    /** The side that connected. The caller has already put the peer in {@code activePeers}. */
    public static SyncResult runClient(Socket socket, String peerNodeId, String peerName, SyncContext ctx) {
        long started = System.currentTimeMillis();
        String peerId = peerNodeId;
        String name = peerName;
        try (socket;
             DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            socket.setSoTimeout(ctx.readTimeoutMs());
            PeerAuth auth = ctx.auth();

            // 1. Handshake: prove we both know the network key
            String myNonce = auth.newNonce();
            FrameCodec.send(out, ctx.mapper(), SyncFrame.auth(ctx.nodeId(), ctx.nodeName(), myNonce, null));
            SyncFrame answer = FrameCodec.receive(in, ctx.mapper());
            if (answer.is(SyncFrame.BUSY)) {
                return SyncResult.failed(peerNodeId, peerName, true, "busy: " + answer.reason(), started);
            }
            expect(answer, SyncFrame.AUTH);
            checkProtocol(answer);
            peerId = answer.nodeId() != null ? answer.nodeId() : peerNodeId;
            name = answer.nodeName() != null ? answer.nodeName() : peerName;
            String theirNonce = nonce(answer);
            if (!auth.checkProof(answer.proof(), "server", myNonce, theirNonce, peerId, ctx.nodeId())) {
                // Tell the server too, so both laptops show "Rejected"
                FrameCodec.send(out, ctx.mapper(), SyncFrame.auth(ctx.nodeId(), ctx.nodeName(), null, null));
                return SyncResult.failed(peerId, name, true, PeerAuth.REJECTED + WRONG_KEY, started);
            }
            FrameCodec.send(out, ctx.mapper(), SyncFrame.auth(ctx.nodeId(), ctx.nodeName(), null,
                    auth.proof("client", myNonce, theirNonce, ctx.nodeId(), peerId)));
            SecureFrames frames = new SecureFrames(in, out, ctx.mapper(), auth.sessionKey(myNonce, theirNonce));

            // 2. Sync, every frame signed
            frames.send(SyncFrame.hello(ctx.nodeId(), ctx.nodeName(), ctx.store().summary()));
            SyncFrame hello = frames.receive();
            if (hello.is(SyncFrame.BUSY)) {
                return SyncResult.failed(peerId, name, true, "busy: " + hello.reason(), started);
            }
            expect(hello, SyncFrame.HELLO);

            SyncFrame theirs = frames.receive();
            expect(theirs, SyncFrame.BATCH);
            int received = deliver(theirs.batch(), ctx);

            SyncBatch mine = ctx.store().newerThan(hello.summary());
            frames.send(SyncFrame.batch(mine));

            expect(frames.receive(), SyncFrame.BYE);
            return new SyncResult(peerId, name, true, mine.size(), received, true, null, started,
                    System.currentTimeMillis());
        } catch (IOException | RuntimeException e) {
            log.debug("Sync with {} failed: {}", name, e.toString());
            return SyncResult.failed(peerId, name, true, e.getMessage(), started);
        }
    }

    /** The side that accepted the connection (runs on a sync worker thread). */
    public static SyncResult runServer(Socket socket, SyncContext ctx) {
        long started = System.currentTimeMillis();
        String peerId = null;
        String peerName = socket.getInetAddress().getHostAddress();
        boolean registered = false;
        try (socket;
             DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            socket.setSoTimeout(ctx.readTimeoutMs());
            PeerAuth auth = ctx.auth();

            // 1. Handshake
            SyncFrame first = FrameCodec.receive(in, ctx.mapper());
            checkProtocol(first);
            expect(first, SyncFrame.AUTH);
            peerId = first.nodeId();
            peerName = first.nodeName() != null ? first.nodeName() : peerName;
            if (peerId == null || peerId.equals(ctx.nodeId())) {
                FrameCodec.send(out, ctx.mapper(), SyncFrame.busy("same laptop"));
                return SyncResult.failed(peerId, peerName, false, "same laptop", started);
            }
            String theirNonce = nonce(first);
            String myNonce = auth.newNonce();
            FrameCodec.send(out, ctx.mapper(), SyncFrame.auth(ctx.nodeId(), ctx.nodeName(), myNonce,
                    auth.proof("server", theirNonce, myNonce, ctx.nodeId(), peerId)));
            SyncFrame proof = FrameCodec.receive(in, ctx.mapper());
            expect(proof, SyncFrame.AUTH);
            if (!auth.checkProof(proof.proof(), "client", theirNonce, myNonce, peerId, ctx.nodeId())) {
                return SyncResult.failed(peerId, peerName, false, PeerAuth.REJECTED + WRONG_KEY, started);
            }
            SecureFrames frames = new SecureFrames(in, out, ctx.mapper(), auth.sessionKey(theirNonce, myNonce));

            // 2. Sync, every frame signed
            SyncFrame hello = frames.receive();
            expect(hello, SyncFrame.HELLO);
            // One session per peer: if we are already syncing with this laptop, ask it to try later
            if (!ctx.activePeers().add(peerId)) {
                frames.send(SyncFrame.busy("already syncing"));
                return SyncResult.failed(peerId, peerName, false, "busy", started);
            }
            registered = true;

            frames.send(SyncFrame.hello(ctx.nodeId(), ctx.nodeName(), ctx.store().summary()));
            SyncBatch mine = ctx.store().newerThan(hello.summary());
            frames.send(SyncFrame.batch(mine));

            SyncFrame theirs = frames.receive();
            expect(theirs, SyncFrame.BATCH);
            int received = deliver(theirs.batch(), ctx);

            // Free this peer before the last frame, so a sync it starts right after BYE isn't turned away
            ctx.activePeers().remove(peerId);
            registered = false;
            frames.send(SyncFrame.bye(received));
            return new SyncResult(peerId, peerName, false, mine.size(), received, true, null, started,
                    System.currentTimeMillis());
        } catch (IOException | RuntimeException e) {
            log.debug("Sync from {} failed: {}", peerName, e.toString());
            return SyncResult.failed(peerId, peerName, false, e.getMessage(), started);
        } finally {
            if (registered) {
                ctx.activePeers().remove(peerId);
            }
        }
    }

    private static String nonce(SyncFrame frame) throws IOException {
        String n = frame.nonce();
        if (n == null || n.length() < 16 || n.length() > 64) {
            throw new IOException("Bad handshake nonce");
        }
        return n;
    }

    private static int deliver(SyncBatch batch, SyncContext ctx) {
        if (batch == null || batch.isEmpty()) {
            return 0;
        }
        ctx.sink().accept(batch);
        return batch.size();
    }

    private static void expect(SyncFrame frame, String type) throws IOException {
        if (frame == null || !frame.is(type)) {
            throw new IOException("Expected " + type + " but got " + (frame == null ? "nothing" : frame.type()));
        }
    }

    private static void checkProtocol(SyncFrame hello) throws IOException {
        if (hello.protocol() == null || hello.protocol() != SyncFrame.PROTOCOL) {
            throw new IOException("Other laptop speaks sync protocol " + hello.protocol()
                    + ", this one speaks " + SyncFrame.PROTOCOL + ". Update BondhuNet on both.");
        }
    }
}
