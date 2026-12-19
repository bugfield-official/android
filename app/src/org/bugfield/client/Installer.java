package org.bugfield.client;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Installs a downloaded app update through Android's package installer. The game's files and the
 * logins stay. Android asks the player to confirm and, the first time, to let Bugfield install
 * apps. Once installed, Android closes the app, and the player opens it again as the new version.
 */
final class Installer {
    private static final String DONE = "org.bugfield.client.UPDATE_INSTALLED";

    private Installer() {}

    /** What Android answered. Called on the main thread. */
    interface Listener {
        /** The player turned the install down (or closed Android's question). */
        void cancelled();

        /** Android could not install it: its reason. */
        void failed(String why);
    }

    /**
     * Writes {@code apk} into an install session and commits it. Call off the main thread (the
     * APK is copied); the answers come on the main thread.
     */
    static void install(Activity activity, File apk, Listener listener) throws IOException {
        Context app = activity.getApplicationContext();
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_INHERIT_EXISTING);
        params.setAppPackageName(app.getPackageName());
        params.setSize(apk.length());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            listen(activity, id, listener);
            Intent done = new Intent(DONE).setPackage(app.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(app, id, done, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    /** Android's question to the player that a session's answer carries (null: none). */
    @SuppressWarnings("deprecation") // The typed form needs Android 13 (API 33).
    private static Intent question(Intent answer) {
        return Build.VERSION.SDK_INT >= 33
                ? answer.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                : answer.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    /** Hears the session's answers until it ends: Android's own question first. */
    private static void listen(Activity activity, int id, Listener listener) {
        Context app = activity.getApplicationContext();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return;
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent ask = question(intent);
                    if (ask != null) activity.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                }
                app.unregisterReceiver(this);
                if (status == PackageInstaller.STATUS_SUCCESS) return; // Android closes the app.
                if (status == PackageInstaller.STATUS_FAILURE_ABORTED) listener.cancelled();
                else {
                    String why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    listener.failed(why == null ? "status " + status : why);
                }
            }
        };
        IntentFilter filter = new IntentFilter(DONE);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, filter);
    }
}
