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
 * client                                   server
 *   HELLO {my summary}           ------>
 *                                <------   HELLO {my summary}      (or BUSY)
 *                                <------   BATCH {what you lack}
 *   BATCH {what you lack}        ------>
 *                                <------   BYE {how many I got}
 * </pre>
 * Each side compares the other's summary (version vector) with its own data and sends only what
 * is missing. Received batches go to the DbWriter queue; this thread never writes to MySQL itself.
 */
public final class SyncSession {

    private static final Logger log = LoggerFactory.getLogger(SyncSession.class);

    private SyncSession() {
    }

    /** The side that connected. The caller has already put the peer in {@code activePeers}. */
    public static SyncResult runClient(Socket socket, String peerNodeId, String peerName, SyncContext ctx) {
        long started = System.currentTimeMillis();
        try (socket;
             DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            socket.setSoTimeout(ctx.readTimeoutMs());

            FrameCodec.send(out, ctx.mapper(), SyncFrame.hello(ctx.nodeId(), ctx.nodeName(), ctx.store().summary()));
            SyncFrame hello = FrameCodec.receive(in, ctx.mapper());
            if (hello.is(SyncFrame.BUSY)) {
                return SyncResult.failed(peerNodeId, peerName, true, "busy: " + hello.reason(), started);
            }
            expect(hello, SyncFrame.HELLO);
            checkProtocol(hello);
            String peerId = hello.nodeId() != null ? hello.nodeId() : peerNodeId;
            String name = hello.nodeName() != null ? hello.nodeName() : peerName;

            SyncFrame theirs = FrameCodec.receive(in, ctx.mapper());
            expect(theirs, SyncFrame.BATCH);
            int received = deliver(theirs.batch(), ctx);

            SyncBatch mine = ctx.store().newerThan(hello.summary());
            FrameCodec.send(out, ctx.mapper(), SyncFrame.batch(mine));

            expect(FrameCodec.receive(in, ctx.mapper()), SyncFrame.BYE);
            return new SyncResult(peerId, name, true, mine.size(), received, true, null, started,
                    System.currentTimeMillis());
        } catch (IOException | RuntimeException e) {
            log.debug("Sync with {} failed: {}", peerName, e.toString());
            return SyncResult.failed(peerNodeId, peerName, true, e.getMessage(), started);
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

            SyncFrame hello = FrameCodec.receive(in, ctx.mapper());
            expect(hello, SyncFrame.HELLO);
            checkProtocol(hello);
            peerId = hello.nodeId();
            peerName = hello.nodeName() != null ? hello.nodeName() : peerName;
            if (peerId == null || peerId.equals(ctx.nodeId())) {
                FrameCodec.send(out, ctx.mapper(), SyncFrame.busy("same laptop"));
                return SyncResult.failed(peerId, peerName, false, "same laptop", started);
            }
            // One session per peer: if we are already syncing with this laptop, ask it to try later
            if (!ctx.activePeers().add(peerId)) {
                FrameCodec.send(out, ctx.mapper(), SyncFrame.busy("already syncing"));
                return SyncResult.failed(peerId, peerName, false, "busy", started);
            }
            registered = true;

            FrameCodec.send(out, ctx.mapper(), SyncFrame.hello(ctx.nodeId(), ctx.nodeName(), ctx.store().summary()));
            SyncBatch mine = ctx.store().newerThan(hello.summary());
            FrameCodec.send(out, ctx.mapper(), SyncFrame.batch(mine));

            SyncFrame theirs = FrameCodec.receive(in, ctx.mapper());
            expect(theirs, SyncFrame.BATCH);
            int received = deliver(theirs.batch(), ctx);

            // Free this peer before the last frame, so a sync it starts right after BYE isn't turned away
            ctx.activePeers().remove(peerId);
            registered = false;
            FrameCodec.send(out, ctx.mapper(), SyncFrame.bye(received));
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
