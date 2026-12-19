package org.bugfield.client;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What a build of the app ships beside the game, in its assets under {@code bugfield/}
 * (the Android side of the PC launcher's kit):
 * <pre>
 *   servers.txt    the servers to pick from, "name|region|address" a line (Server.parseKit;
 *                  optional: without it, Server.DEFAULT_KIT)
 *   local-ca.pem   Dev Mode: a local certificate, trusted for local servers only (optional)
 *   home.jpg       the background
 *   logo.png       the Bugfield logo, white on transparent
 *   font/regular.* the text font, otf or ttf (optional: without it, the phone's own)
 *   font/bold.*    its bold (optional: a variable regular is drawn at weight 700)
 *   version        the app's own version (AppUpdate), written by the build
 *   gamefiles      the files the game needs before it starts (GameFiles), written by the build
 * </pre>
 */
public final class Kit {
    public final List<Server> servers;
    public final byte[] localCa;
    public final Bitmap home;
    public final Bitmap logo;
    /** The kit's text font and its bold; null: the phone's own. */
    public final Typeface regular, bold;
    /** This app's version (AppUpdate.version; 0: unknown). */
    public final int appVersion;
    /** The files the game needs before it starts, as GameFiles reads them (null: not listed). */
    public final String gameFiles;

    private Kit(List<Server> servers, byte[] localCa, Bitmap home, Bitmap logo, Typeface[] font, int appVersion, String gameFiles) {
        this.gameFiles = gameFiles;
        this.appVersion = appVersion;
        this.regular = font[0];
        this.bold = font[1];
        this.servers = servers;
        this.localCa = localCa;
        this.home = home;
        this.logo = logo;
    }

    public static Kit load(Context context) {
        String list = text(context, "servers.txt");
        List<String> problems = new ArrayList<>();
        List<Server> servers = Server.kitOrDefault(list, problems);
        for (String p : problems) android.util.Log.w(GameActivity.TAG, "servers.txt " + p);
        android.util.DisplayMetrics screen = context.getResources().getDisplayMetrics();
        int w = screen.widthPixels, h = screen.heightPixels;
        if (android.os.Build.VERSION.SDK_INT >= 30 && context instanceof android.app.Activity) {
            android.graphics.Rect all = ((android.app.Activity) context).getWindowManager().getMaximumWindowMetrics().getBounds();
            w = all.width();
            h = all.height();
        }
        return new Kit(servers, bytes(context, "local-ca.pem"), cover(context, "home.jpg", w, h), picture(context, "logo.png"), font(context),
                AppUpdate.version(text(context, "version")), text(context, "gamefiles"));
    }

    /** The kit's font, regular and bold, or nulls. Logs what loading it cost (native heap, PSS,
    *  time). */
    private static Typeface[] font(Context context) {
        Typeface[] out = new Typeface[2];
        String regular = null, bold = null;
        try {
            String[] names = context.getAssets().list("bugfield/font");
            for (String n : names == null ? new String[0] : names) {
                if (n.startsWith("regular.")) regular = "bugfield/font/" + n;
                if (n.startsWith("bold.")) bold = "bugfield/font/" + n;
            }
        } catch (IOException e) {
            return out;
        }
        if (regular == null) {
            android.util.Log.i(GameActivity.TAG, "font: the phone's own");
            return out;
        }
        long native0 = android.os.Debug.getNativeHeapAllocatedSize(), pss0 = android.os.Debug.getPss();
        long t0 = android.os.SystemClock.elapsedRealtime();
        android.content.res.AssetManager assets = context.getAssets();
        out[0] = new Typeface.Builder(assets, regular).build();
        out[1] = bold != null
                ? new Typeface.Builder(assets, bold).build()
                : new Typeface.Builder(assets, regular).setFontVariationSettings("'wght' 700").build();
        long ms = android.os.SystemClock.elapsedRealtime() - t0;
        android.util.Log.i(GameActivity.TAG, "font: " + regular + (bold != null ? " + " + bold : " (variable)")
                + " native +" + (android.os.Debug.getNativeHeapAllocatedSize() - native0) / 1024 + " KiB, pss +"
                + (android.os.Debug.getPss() - pss0) + " KiB, " + ms + " ms");
        return out;
    }

    private static byte[] bytes(Context context, String name) {
        try (InputStream in = context.getAssets().open("bugfield/" + name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    /** The app's words in the phone's language, from {@code locales/<language>/*.ftl}
     *  (the launcher's launcher.ftl and the app's app.ftl). */
    public static Catalog catalog(Context context) {
        java.util.Map<String, List<String>> sources = new java.util.HashMap<>();
        try {
            String[] langs = context.getAssets().list("bugfield/locales");
            for (String lang : langs == null ? new String[0] : langs) {
                List<String> files = new ArrayList<>();
                for (String file : new String[] {"launcher.ftl", "app.ftl"}) {
                    String t = text(context, "locales/" + lang + "/" + file);
                    if (t != null) files.add(t);
                }
                sources.put(lang, files);
            }
        } catch (IOException e) {
            android.util.Log.w(GameActivity.TAG, "locales: " + e);
        }
        java.util.Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        List<String> problems = new ArrayList<>();
        Catalog c = Catalog.of(sources, locale, (language, n) ->
                android.icu.text.PluralRules.forLocale(java.util.Locale.forLanguageTag(language)).select(n), problems);
        for (String p : problems) android.util.Log.w(GameActivity.TAG, "locales " + p);
        return c;
    }

    private static String text(Context context, String name) {
        byte[] b = bytes(context, name);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    /** A picture to cover a {@code w} x {@code h} screen, decoded and kept no bigger than that
    *  needs (Scale.sampleSize, Scale.keptSize): full size on a big screen, smaller on a small
    *  one. */
    private static Bitmap cover(Context context, String name, int w, int h) {
        byte[] b = bytes(context, name);
        if (b == null) return null;
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, size);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = Scale.sampleSize(size.outWidth, size.outHeight, w, h);
        Bitmap full = BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (full == null) return null;
        int[] keep = Scale.keptSize(full.getWidth(), full.getHeight(), w, h);
        if (keep == null) return full;
        Bitmap kept = Bitmap.createScaledBitmap(full, keep[0], keep[1], true);
        if (kept != full) full.recycle();
        return kept;
    }

    private static Bitmap picture(Context context, String name) {
        byte[] b = bytes(context, name);
        return b == null ? null : BitmapFactory.decodeByteArray(b, 0, b.length);
    }
}
