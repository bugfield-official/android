package org.bugfield.client;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;

/**
 * The files the game needs before it can start, and before it downloads anything itself. The
 * official app brings them in asset packs; this one downloads them once, from the server's
 * update host, into the game's own cache:
 *
 * <pre>
 *   CacheFiles/&lt;first two of the MD5&gt;/&lt;MD5&gt;/__data   the file
 *                                              __info   its CRC (length, text) and its size
 * </pre>
 *
 * A file counts once both are there and right, so a download that stopped goes on where it was.
 * The list is in the app ({@code assets/bugfield/gamefiles}, made by {@code tools/gamefiles.py}).
 * The game looks through its cache as it starts: the app must start again after a download.
 *
 * <p>When files are missing, the cache was emptied or never filled. A newer list of files from an
 * earlier update would then name others the game needs at once and lacks, so it goes too: the
 * game starts from the list in the app and updates itself again.
 */
public final class GameFiles {
    /** Files downloaded at the same time. */
    static final int AT_ONCE = 6;
    /** How often a file is tried before the download stops. */
    static final int TRIES = 4;
    /** The wait before the second try, in milliseconds; each later one waits that much longer. */
    static long retryMs = 1000;
    /** Free space left on the phone beside the files, in bytes. */
    static final long RESERVE = 200L << 20;
    private static final Pattern LINE = Pattern.compile("([0-9a-f]{32}) ([1-9][0-9]{0,11}) ([0-9a-f]{8})");
    private static final Pattern MD5 = Pattern.compile("[0-9a-f]{32}");
    private static final String LIST = "PackageManifest_DefaultPackage";
    private static final Pattern PROGRAM = Pattern.compile("[0-9]+(-[0-9]+)*");

    /** A file of the game: its MD5 (its name on the host), size, and CRC as the game writes it. */
    static final class Item {
        final String md5;
        final long size;
        final String crc;

        Item(String md5, long size, String crc) {
            this.md5 = md5;
            this.size = size;
            this.crc = crc;
        }

        /** What the game's cache notes beside the file. */
        byte[] info() {
            byte[] text = crc.getBytes(StandardCharsets.US_ASCII);
            return ByteBuffer.allocate(2 + text.length + 8).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort((short) text.length).put(text).putLong(size).array();
        }
    }

    /** Why the files could not all be had. */
    public static final class Problem extends Exception {
        public enum Kind { UNREACHABLE, NOT_OFFERED, DAMAGED, NO_ROOM }

        public final Kind kind;

        Problem(Kind kind, String why) {
            super(why);
            this.kind = kind;
        }
    }

    private final String program;
    private final List<Item> items;
    private final File cache;
    /** The lists of files the game downloaded with its updates. */
    private final File lists;
    private final File parts;

    private GameFiles(String program, List<Item> items, File files) {
        this.program = program;
        this.items = items;
        this.cache = new File(files, "yoo/DefaultPackage/CacheFiles");
        this.lists = new File(files, "yoo/DefaultPackage/ManifestFiles");
        this.parts = new File(files, "bugfield-part");
    }

    /**
     * The list {@code text} (the game's program version, then "MD5 size CRC" a line), for the
     * game whose files folder is {@code files}. Every line must read.
     */
    public static GameFiles read(String text, File files) {
        String[] lines = text.split("\n");
        if (!PROGRAM.matcher(lines[0]).matches()) throw new IllegalArgumentException("program " + lines[0]);
        List<Item> items = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            Matcher m = LINE.matcher(lines[i]);
            if (!m.matches()) throw new IllegalArgumentException("line " + (i + 1) + ": " + lines[i]);
            items.add(new Item(m.group(1), Long.parseLong(m.group(2)), m.group(3)));
        }
        return new GameFiles(lines[0], items, files);
    }

    private File folder(Item i) {
        return new File(new File(cache, i.md5.substring(0, 2)), i.md5);
    }

    private boolean has(Item i) {
        File folder = folder(i);
        if (new File(folder, "__data").length() != i.size) return false;
        try {
            return Arrays.equals(Files.readAllBytes(new File(folder, "__info").toPath()), i.info());
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * The files to download before the game can start. Once the game has updated itself, it
     * starts from its newer list and has deleted what that replaced: then only the files still
     * named there count. When one of those is gone, the cache was emptied, and the game starts
     * over from the list in the app, with all of them.
     */
    public List<Item> missing() {
        Set<String> newer = newerList();
        boolean updated = false, whole = true;
        for (Item i : items) {
            if (!newer.contains(i.md5)) continue;
            updated = true;
            if (!has(i)) {
                whole = false;
                break;
            }
        }
        List<Item> out = new ArrayList<>();
        if (updated && whole) return out;
        for (Item i : items) if (!has(i)) out.add(i);
        return out;
    }

    /** The MD5s of the files in the list the game's last finished update left; none without one.
     *  Such a list holds, for each file, its MD5 and CRC as texts with their lengths before them. */
    private Set<String> newerList() {
        Set<String> out = new HashSet<>();
        byte[] b;
        try {
            String version = new String(Files.readAllBytes(new File(lists, LIST + ".version").toPath()), StandardCharsets.US_ASCII).trim();
            if (version.equals(program) || !PROGRAM.matcher(version).matches()) return out;
            b = Files.readAllBytes(new File(lists, LIST + "_" + version + ".bytes").toPath());
        } catch (IOException e) {
            return out;
        }
        for (int at = 0; at + 36 <= b.length; at++) {
            if (b[at] != 32 || b[at + 1] != 0 || b[at + 34] != 8 || b[at + 35] != 0) continue;
            String md5 = new String(b, at + 2, 32, StandardCharsets.ISO_8859_1);
            if (MD5.matcher(md5).matches()) out.add(md5);
        }
        return out;
    }

    /** The size of these files together, in bytes. */
    public static long size(List<Item> files) {
        long sum = 0;
        for (Item i : files) sum += i.size;
        return sum;
    }

    /**
     * Downloads {@code wanted} from the update host ({@code updates}: the address its game data
     * is under) into the game's cache, several at once, each checked by its size and MD5 and
     * tried again when it fails. {@code progress} hears the bytes so far, from several threads.
     * Returns once all are there, or early when {@code stopped} says so; what arrived stays.
     */
    public void download(String updates, SSLContext tls, List<Item> wanted, LongConsumer progress, BooleanSupplier stopped)
            throws Problem {
        cache.mkdirs();
        parts.mkdirs();
        File[] old = wanted.isEmpty() ? null : lists.listFiles();
        if (old != null) for (File f : old) f.delete();
        if (cache.getUsableSpace() < size(wanted) + RESERVE) throw new Problem(Problem.Kind.NO_ROOM, "free space " + cache.getUsableSpace());
        String base = (updates.endsWith("/") ? updates : updates + "/") + program + "/";
        AtomicInteger next = new AtomicInteger();
        AtomicLong got = new AtomicLong();
        AtomicReference<Problem> failed = new AtomicReference<>();
        Runnable work = () -> {
            int at;
            while (failed.get() == null && !stopped.getAsBoolean() && (at = next.getAndIncrement()) < wanted.size()) {
                try {
                    persist(base, tls, wanted.get(at), got, progress, () -> failed.get() != null || stopped.getAsBoolean());
                } catch (Problem e) {
                    failed.compareAndSet(null, e);
                }
            }
        };
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < Math.min(AT_ONCE, wanted.size()); i++) {
            Thread t = new Thread(work, "game-files-" + i);
            t.start();
            threads.add(t);
        }
        for (Thread t : threads) {
            boolean over = false;
            while (!over) {
                try {
                    t.join();
                    over = true;
                } catch (InterruptedException e) {
                    // The card was closed. Its "stopped" ends the threads soon.
                }
            }
        }
        File[] left = parts.listFiles();
        if (left != null) for (File f : left) f.delete();
        parts.delete();
        if (failed.get() != null) throw failed.get();
    }

    /** One file, tried up to {@link #TRIES} times. A file the host does not have is not retried. */
    private void persist(String base, SSLContext tls, Item i, AtomicLong got, LongConsumer progress, BooleanSupplier stopped)
            throws Problem {
        for (int attempt = 1; ; attempt++) {
            long[] mine = {0};
            try {
                if (fetch(base + i.md5 + ".bundle", tls, i, stopped, n -> {
                    mine[0] += n;
                    progress.accept(got.addAndGet(n));
                })) return;
                got.addAndGet(-mine[0]);
                return;
            } catch (Fetch.BadReply | Problem e) {
                got.addAndGet(-mine[0]);
                if (e instanceof Problem) throw (Problem) e;
                if (attempt == TRIES) throw new Problem(Problem.Kind.DAMAGED, i.md5 + ": " + e.getMessage());
            } catch (IOException e) {
                got.addAndGet(-mine[0]);
                if (attempt == TRIES) throw new Problem(Problem.Kind.UNREACHABLE, i.md5 + ": " + e.getMessage());
            }
            try {
                Thread.sleep(retryMs * attempt);
            } catch (InterruptedException e) {
                return;
            }
            if (stopped.getAsBoolean()) return;
        }
    }

    /** Downloads one file and puts it in the cache; false when stopped on the way. */
    private boolean fetch(String url, SSLContext tls, Item i, BooleanSupplier stopped, LongConsumer more) throws IOException, Problem {
        File part = new File(parts, i.md5);
        try (Fetch.Answer a = Fetch.open(url, tls)) {
            if (a.status == 404) throw new Problem(Problem.Kind.NOT_OFFERED, url);
            if (a.status != 200) throw new IOException("status " + a.status);
            if (a.length != i.size) throw new Fetch.BadReply("length " + a.length + ", not " + i.size);
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                long left = i.size;
                while (left > 0) {
                    if (stopped.getAsBoolean()) return false;
                    int n = a.body.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) throw new IOException("answer cut off");
                    out.write(buf, 0, n);
                    digest.update(buf, 0, n);
                    left -= n;
                    more.accept(n);
                }
            }
            if (!Fetch.hex(digest.digest()).equals(i.md5)) throw new Fetch.BadReply("MD5 differs");
            File folder = folder(i);
            folder.mkdirs();
            File data = new File(folder, "__data");
            Files.write(new File(folder, "__info").toPath(), i.info());
            if (data.exists() && !data.delete()) throw new IOException("cannot replace " + data);
            if (!part.renameTo(data)) throw new IOException("cannot move " + part);
            return true;
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            part.delete();
        }
    }
}
