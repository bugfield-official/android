package org.bugfield.client;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.LongConsumer;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

/**
 * GET over plain HTTP or HTTPS, never following a redirect (a redirect is an answer like any
 * other). Plain HTTP goes over a socket of its own: Android's network policy keeps its HTTP
 * classes off plain HTTP (the game's own connections, Unity's, are not affected), and the
 * dispatch and a local update host are plain HTTP. A plain HTTP answer must say its length
 * (Content-Length), as the dispatch and the update hosts do; chunked answers are refused.
 */
final class Fetch {
    static final int TIMEOUT_MS = 10_000;
    /** The longest a head may be, in bytes. */
    static final int MAX_HEAD = 8192;

    private Fetch() {}

    /** The other side answered, but not as it should (not HTTP, no length, too long, cut off). */
    static final class BadReply extends IOException {
        BadReply(String why) {
            super(why);
        }
    }

    /** An answer whose body is still to be read: its status, its length (-1: not said). */
    static final class Answer implements Closeable {
        final int status;
        final long length;
        final InputStream body;
        private final Closeable owner;

        Answer(int status, long length, InputStream body, Closeable owner) {
            this.status = status;
            this.length = length;
            this.body = body;
            this.owner = owner;
        }

        @Override
        public void close() throws IOException {
            owner.close();
        }
    }

    /**
     * Asks for {@code url} (http or https). {@code tls}: what HTTPS trusts (null: the public
     * authorities).
     */
    static Answer open(String url, SSLContext tls) throws IOException {
        URI u;
        try {
            u = new URI(url);
        } catch (URISyntaxException e) {
            throw new BadReply("not a link: " + url);
        }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (u.getHost() == null || u.getHost().isEmpty()) throw new BadReply("no host: " + url);
        String path = u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath();
        if (u.getRawQuery() != null) path += "?" + u.getRawQuery();
        if (scheme.equals("http")) return plain(u.getHost(), u.getPort() < 0 ? 80 : u.getPort(), path);
        if (scheme.equals("https")) return https(u, tls);
        throw new BadReply("not an http or https link: " + url);
    }

    /** A plain HTTP GET of {@code path} on {@code host:port}. */
    static Answer plain(String host, int port, String path) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
            s.setSoTimeout(TIMEOUT_MS);
            OutputStream out = s.getOutputStream();
            String authority = host.indexOf(':') >= 0 ? "[" + host + "]" : host;
            out.write(("GET " + path + " HTTP/1.1\r\nHost: " + authority + ":" + port
                    + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = new java.io.BufferedInputStream(s.getInputStream());
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int b;
            while (!endsWithBlankLine(head)) {
                if ((b = in.read()) < 0) throw new BadReply("answer cut off");
                if (head.size() > MAX_HEAD) throw new BadReply("head too long");
                head.write(b);
            }
            String[] lines = head.toString("ISO-8859-1").split("\r\n");
            String[] statusLine = lines[0].split(" ", 3);
            if (statusLine.length < 2 || !statusLine[0].startsWith("HTTP/1.")) throw new BadReply("not HTTP");
            int status;
            try {
                status = Integer.parseInt(statusLine[1]);
            } catch (NumberFormatException e) {
                throw new BadReply("status " + statusLine[1]);
            }
            long length = -1;
            for (String l : lines) {
                int colon = l.indexOf(':');
                if (colon < 0) continue;
                String name = l.substring(0, colon).trim();
                String value = l.substring(colon + 1).trim();
                if (name.equalsIgnoreCase("Transfer-Encoding")) throw new BadReply("chunked");
                if (name.equalsIgnoreCase("Content-Length")) {
                    try {
                        length = Long.parseLong(value);
                    } catch (NumberFormatException e) {
                        throw new BadReply("length " + value);
                    }
                    if (length < 0) throw new BadReply("length " + value);
                }
            }
            return new Answer(status, length, in, s);
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e;
        }
    }

    private static Answer https(URI u, SSLContext tls) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) u.toURL().openConnection();
        if (tls != null) c.setSSLSocketFactory(tls.getSocketFactory());
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        try {
            int status = c.getResponseCode();
            InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
            if (in == null) in = new java.io.ByteArrayInputStream(new byte[0]);
            // Closing a body read to its end keeps the connection for the next file.
            return new Answer(status, c.getContentLengthLong(), in, in::close);
        } catch (IOException | RuntimeException e) {
            c.disconnect();
            throw e;
        }
    }

    /**
     * The body of an answer, at most {@code max} bytes: exactly its length when it says one
     * (a 200 must), else up to the end.
     */
    static byte[] body(Answer a, int max) throws IOException {
        if (a.length < 0 && a.status == 200 && a.owner instanceof Socket) throw new BadReply("no length");
        if (a.length > max) throw new BadReply("answer too long");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long want = a.length < 0 ? Long.MAX_VALUE : a.length;
        while (out.size() < want) {
            int n = a.body.read(buf, 0, (int) Math.min(buf.length, want - out.size()));
            if (n < 0) {
                if (a.length >= 0) throw new BadReply("answer cut off");
                break;
            }
            if (out.size() + n > max) throw new BadReply("answer too long");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** The text at {@code url}, at most {@code max} bytes: {status, body}. */
    static String[] text(String url, SSLContext tls, int max) throws IOException {
        try (Answer a = open(url, tls)) {
            return new String[] {String.valueOf(a.status), new String(body(a, max), StandardCharsets.UTF_8)};
        }
    }

    /**
     * Downloads {@code url} to {@code dest}: a 200 answer of exactly {@code size} bytes whose
     * SHA-256 is {@code sha256} (lower-case hex). Written beside {@code dest} first and moved
     * there only once it checks out; nothing is left behind on a failure. {@code progress}
     * hears the bytes so far, now and then. Another status or a cut-off answer is an
     * IOException (it may pass); another length or SHA-256 is a {@link BadReply}.
     */
    static void toFile(String url, SSLContext tls, long size, String sha256, File dest, LongConsumer progress)
            throws IOException {
        File part = new File(dest.getPath() + ".part");
        boolean done = false;
        try (Answer a = open(url, tls)) {
            if (a.status != 200) throw new IOException("status " + a.status);
            if (a.length != size) throw new BadReply("length " + a.length + ", not " + size);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                long got = 0, told = 0;
                while (got < size) {
                    int n = a.body.read(buf, 0, (int) Math.min(buf.length, size - got));
                    if (n < 0) throw new IOException("answer cut off at " + got + " bytes");
                    out.write(buf, 0, n);
                    digest.update(buf, 0, n);
                    got += n;
                    if (got - told >= 1 << 20 || got == size) {
                        progress.accept(got);
                        told = got;
                    }
                }
            }
            if (!hex(digest.digest()).equals(sha256)) throw new BadReply("damaged (SHA-256 differs)");
            if (dest.exists() && !dest.delete()) throw new IOException("cannot replace " + dest);
            if (!part.renameTo(dest)) throw new IOException("cannot move " + part);
            done = true;
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            if (!done) part.delete();
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) s.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return s.toString();
    }

    private static boolean endsWithBlankLine(ByteArrayOutputStream b) {
        byte[] a = b.toByteArray();
        int n = a.length;
        return n >= 4 && a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n';
    }
}
