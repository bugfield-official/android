package org.bugfield.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * The game's way to the chosen server. The game's own settings name {@code 127.0.0.1:PORT}
 * as its login server (and update address); every connection made there is passed on, byte
 * for byte, to the chosen server's dispatch. The dispatch then names the game server and the
 * update files itself, so only this one way needs passing on. Connections arriving before a
 * server is chosen are closed.
 */
public final class Relay implements AutoCloseable {
    /** Where the game's settings point (InitConfig LoginServer, FallBackLoginServer, CDN). */
    public static final int PORT = 18880;
    static final int CONNECT_MS = 10_000;

    private final ServerSocket listener;
    private volatile Address target;

    /** Listens on this device only, at {@code port} (0: any free one, for tests). */
    public Relay(int port) throws IOException {
        listener = new ServerSocket();
        listener.setReuseAddress(true);
        listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 64);
        Thread t = new Thread(this::accept, "bugfield-relay");
        t.setDaemon(true);
        t.start();
    }

    public int port() {
        return listener.getLocalPort();
    }

    /** From now on connections go to this server's dispatch. */
    public void pointAt(Address address) {
        target = address;
    }

    private void accept() {
        while (!listener.isClosed()) {
            Socket game;
            try {
                game = listener.accept();
            } catch (IOException e) {
                continue;
            }
            Address to = target;
            if (to == null) {
                closeQuietly(game);
                continue;
            }
            Thread t = new Thread(() -> join(game, to), "bugfield-relay-conn");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void join(Socket game, Address to) {
        Socket server = new Socket();
        try {
            server.connect(new InetSocketAddress(to.host, to.port), CONNECT_MS);
            server.setTcpNoDelay(true);
            game.setTcpNoDelay(true);
        } catch (IOException e) {
            closeQuietly(game);
            closeQuietly(server);
            return;
        }
        Thread up = new Thread(() -> pump(game, server), "bugfield-relay-up");
        up.setDaemon(true);
        up.start();
        pump(server, game);
        try {
            up.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        closeQuietly(game);
        closeQuietly(server);
    }

    /** Copies one way. When {@code from} has sent everything, {@code to} is told so (its
     *  sending side is shut) and the other way goes on; a broken connection ends both ways. */
    private static void pump(Socket from, Socket to) {
        byte[] buf = new byte[64 * 1024];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                out.flush();
            }
            to.shutdownOutput();
        } catch (IOException e) {
            closeQuietly(from);
            closeQuietly(to);
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    @Override
    public void close() throws IOException {
        listener.close();
    }
}
