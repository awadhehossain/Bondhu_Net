package com.error404.bondhunet.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * Listens for other laptops on the TCP sync port. One dedicated "acceptor" thread blocks in
 * accept(); every connection it gets is handed to the sync worker pool, so several laptops can
 * sync with us at the same time while the acceptor keeps accepting.
 */
public class TcpSyncServer {

    private static final Logger log = LoggerFactory.getLogger(TcpSyncServer.class);

    private final int port;
    private final ExecutorService workers;
    private final SyncContext ctx;
    private final Consumer<SyncResult> onResult;
    private volatile ServerSocket serverSocket;
    private volatile Thread acceptor;
    private volatile boolean running;

    public TcpSyncServer(int port, ExecutorService workers, SyncContext ctx, Consumer<SyncResult> onResult) {
        this.port = port;
        this.workers = workers;
        this.ctx = ctx;
        this.onResult = onResult;
    }

    public synchronized void start() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(port), 50); // all network interfaces
        serverSocket = socket;
        running = true;
        acceptor = Thread.ofPlatform().name("bn-tcp-acceptor").daemon(true).start(this::acceptLoop);
        log.info("TCP sync server listening on port {}", port);
    }

    public synchronized void stop() {
        running = false;
        try {
            if (serverSocket != null) {
                serverSocket.close(); // makes accept() throw, so the acceptor thread ends
            }
        } catch (IOException ignored) {
            // closing anyway
        }
        if (acceptor != null) {
            try {
                acceptor.join(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("TCP sync server stopped");
    }

    public int port() {
        return serverSocket == null ? port : serverSocket.getLocalPort();
    }

    private void acceptLoop() {
        while (running) {
            Socket client;
            try {
                client = serverSocket.accept();
            } catch (SocketException e) {
                return; // server socket closed by stop()
            } catch (IOException e) {
                log.debug("accept() failed: {}", e.toString());
                continue;
            }
            try {
                workers.execute(() -> onResult.accept(SyncSession.runServer(client, ctx)));
            } catch (RejectedExecutionException e) {
                closeQuietly(client);
            }
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
