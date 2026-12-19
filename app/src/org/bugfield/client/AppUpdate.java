package org.bugfield.client;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongConsumer;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.net.ssl.SSLContext;

/**
 * Updates of this app (not the game's data, which the game downloads itself). A server's
 * dispatch names its update host ({@code updates} in {@code /bugfield/launcher}); the host
 * lists the newest app at {@code /Apps/android/latest.json}:
 *
 * <pre>
 *   {"version": 2, "file": "bugfield-2.apk", "size": 298000367, "sha256": "&lt;64 hex&gt;"}
 * </pre>
 *
 * The file sits beside the list. The APK keeps the game's version code; the app's own version is
 * the number in {@code assets/bugfield/version}. A downloaded APK must carry the version the list
 * named. Android installs only an APK signed with the app's own key, and a changed file breaks
 * the signature, so no server can pass off another or an older app as newer.
 */
public final class AppUpdate {
    /** Where the app's own version is, in the APK and among the assets. */
    static final String VERSION_ENTRY = "assets/bugfield/version";
    static final String LIST = "/Apps/android/latest.json";
    static final int MAX_LIST = 16 * 1024;
    /** The largest APK downloaded, in bytes. */
    static final long MAX_APK = 1L << 30;
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]*\\.apk");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    private AppUpdate() {}

    /** What went wrong: the host could not be reached, it answered wrongly, or the file it gave
     *  is not the update it named. */
    public static final class Problem extends Exception {
        public enum Kind { UNREACHABLE, BAD_REPLY, BAD_FILE }

        public final Kind kind;

        Problem(Kind kind, String why) {
            super(why);
            this.kind = kind;
        }
    }

    /** A newer app on the update host. */
    public static final class Offer {
        public final int version;
        public final String url;
        public final long size;
        public final String sha256;

        Offer(int version, String url, long size, String sha256) {
            this.version = version;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    /** The app's version from the text of its version file: a whole number from 1; 0 when it
     *  does not read (then any update is newer). */
    public static int version(String text) {
        if (text == null) return 0;
        try {
            int v = Integer.parseInt(text.trim());
            return v >= 1 ? v : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The list's address on the update host that {@code updates} names: its scheme, host and
     *  port only (the path is the game data's). */
    static String listUrl(String updates) throws Problem {
        URI u;
        try {
            u = new URI(updates);
        } catch (URISyntaxException e) {
            throw new Problem(Problem.Kind.BAD_REPLY, "update host " + updates);
        }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        if (!(scheme.equals("http") || scheme.equals("https")) || u.getHost() == null || u.getHost().isEmpty()) {
            throw new Problem(Problem.Kind.BAD_REPLY, "update host " + updates);
        }
        String host = u.getHost().indexOf(':') >= 0 && !u.getHost().startsWith("[") ? "[" + u.getHost() + "]" : u.getHost();
        return scheme + "://" + host + (u.getPort() < 0 ? "" : ":" + u.getPort()) + LIST;
    }

    /**
     * The update the list at {@code listUrl} offers, or null when its version is not newer than
     * {@code own}. Every field must read: a whole version from 1, a plain .apk name beside the
     * list, a size from 1 to {@link #MAX_APK}, a lower-case SHA-256.
     */
    static Offer read(String json, String listUrl, int own) throws Problem {
        Map<String, Object> m;
        try {
            m = JsonReader.object(json);
        } catch (IllegalArgumentException e) {
            throw new Problem(Problem.Kind.BAD_REPLY, "list: " + e.getMessage());
        }
        long version = whole(m.get("version"), "version");
        long size = whole(m.get("size"), "size");
        Object file = m.get("file");
        Object sha = m.get("sha256");
        if (version < 1 || version > Integer.MAX_VALUE) throw new Problem(Problem.Kind.BAD_REPLY, "list: version " + version);
        if (!(file instanceof String) || !FILE.matcher((String) file).matches()) throw new Problem(Problem.Kind.BAD_REPLY, "list: file " + file);
        if (size < 1 || size > MAX_APK) throw new Problem(Problem.Kind.BAD_REPLY, "list: size " + size);
        if (!(sha instanceof String) || !SHA256.matcher((String) sha).matches()) throw new Problem(Problem.Kind.BAD_REPLY, "list: sha256 " + sha);
        if (version <= own) return null;
        String dir = listUrl.substring(0, listUrl.lastIndexOf('/') + 1);
        return new Offer((int) version, dir + file, size, (String) sha);
    }

    private static long whole(Object v, String what) throws Problem {
        if (!(v instanceof Double)) throw new Problem(Problem.Kind.BAD_REPLY, "list: " + what);
        double d = (Double) v;
        if (d != Math.rint(d) || Math.abs(d) > 1e15) throw new Problem(Problem.Kind.BAD_REPLY, "list: " + what + " " + d);
        return (long) d;
    }

    /**
     * Asks {@code server} for a newer app than {@code own}: its dispatch for the update host,
     * then the host's list. Null when there is none, or the server names no update host.
     * {@code localCa}: trusted for an update host on this device or a private network.
     */
    public static Offer check(Address server, int own, byte[] localCa) throws Problem {
        String updates = updatesOf(server);
        if (updates == null) return null;
        String list = listUrl(updates);
        String[] answer;
        try {
            answer = Fetch.text(list, tls(list, localCa), MAX_LIST);
        } catch (Fetch.BadReply e) {
            throw new Problem(Problem.Kind.BAD_REPLY, e.getMessage());
        } catch (IOException e) {
            throw new Problem(Problem.Kind.UNREACHABLE, String.valueOf(e.getMessage()));
        }
        if (answer[0].equals("404")) return null;
        if (!answer[0].equals("200")) throw new Problem(Problem.Kind.BAD_REPLY, "list status " + answer[0]);
        return read(answer[1], list, own);
    }

    /** The address {@code server}'s game data is under on its update host ({@code updates} in
     *  its dispatch's answer), or null when it names none. */
    static String updatesOf(Address server) throws Problem {
        String[] reply;
        try {
            reply = Account.plainGet(server, "/bugfield/launcher");
        } catch (AccountError e) {
            throw new Problem(e.kind == AccountError.Kind.UNREACHABLE ? Problem.Kind.UNREACHABLE : Problem.Kind.BAD_REPLY, e.getMessage());
        }
        if (reply[0].equals("404")) return null;
        if (!reply[0].equals("200")) throw new Problem(Problem.Kind.BAD_REPLY, "dispatch status " + reply[0]);
        Object updates;
        try {
            updates = JsonReader.object(reply[1]).get("updates");
        } catch (IllegalArgumentException e) {
            throw new Problem(Problem.Kind.BAD_REPLY, "dispatch: " + e.getMessage());
        }
        if (updates == null) return null;
        if (!(updates instanceof String)) throw new Problem(Problem.Kind.BAD_REPLY, "dispatch: updates");
        return (String) updates;
    }

    /**
     * Downloads the offer to {@code dest} ({@link Fetch#toFile}), then checks the APK says the
     * offered version. {@code progress} hears the bytes so far.
     */
    public static void download(Offer offer, File dest, byte[] localCa, LongConsumer progress) throws Problem {
        try {
            Fetch.toFile(offer.url, tls(offer.url, localCa), offer.size, offer.sha256, dest, progress);
        } catch (Fetch.BadReply e) {
            throw new Problem(Problem.Kind.BAD_FILE, e.getMessage());
        } catch (IOException e) {
            throw new Problem(Problem.Kind.UNREACHABLE, String.valueOf(e.getMessage()));
        }
        int inside = apkVersion(dest);
        if (inside != offer.version) {
            dest.delete();
            throw new Problem(Problem.Kind.BAD_FILE, "the APK is version " + inside + ", not " + offer.version);
        }
    }

    /** The app version an APK carries ({@link #VERSION_ENTRY}); 0 when it has none or is no zip. */
    static int apkVersion(File apk) {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry e = zip.getEntry(VERSION_ENTRY);
            if (e == null || e.getSize() > 64) return 0;
            try (InputStream in = zip.getInputStream(e)) {
                byte[] buf = new byte[64];
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                return version(new String(buf, 0, n, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            return 0;
        }
    }

    /** The kit's local certificate for a host on this device or a private network, else the
     *  public authorities. */
    static SSLContext tls(String url, byte[] localCa) throws Problem {
        if (localCa == null) return null;
        Address host;
        try {
            host = Address.parse(URI.create(url).getHost());
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (host == null || !host.isLocal()) return null;
        try {
            return Account.trusting(localCa);
        } catch (GeneralSecurityException | IOException e) {
            throw new Problem(Problem.Kind.BAD_REPLY, "local certificate: " + e.getMessage());
        }
    }
}
