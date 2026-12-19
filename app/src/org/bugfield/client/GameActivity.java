package org.bugfield.client;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.qk.unity.QuickUnityPlayerProxyActivity;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The game's activity with Bugfield in place of the QuickSDK. The game reaches the SDK by
 * calling these methods by name on its activity (Unity's currentActivity), and the SDK answers
 * through {@link #callUnityFunc}; so overriding them here takes the SDK's place without
 * touching the game.
 *
 * <ul>
 *   <li>{@code doInit}: the login card first. The game waits for its SDK before asking any
 *       server for anything, so it is answered ({@code onInitSuccess}) only once a server is
 *       chosen and logged in to, and the relay points there.</li>
 *   <li>{@code requestLogin}: the session the card fetched; later logins (after the game goes
 *       back to its title) fetch a fresh one for the same login without asking; after the
 *       game logged out, the card again.</li>
 *   <li>Analytics, ads, payments, the SDK's account center: nothing is sent anywhere.</li>
 * </ul>
 *
 * <p>On a server with the game's own login ({@link ServerLogin#GAME}), once the card chose it,
 * the SDK's own init, login, logout and account calls answer the game, as in the official
 * app; analytics and payments stay off.
 */
public class GameActivity extends QuickUnityPlayerProxyActivity {
    public static final String TAG = "Bugfield";
    /** The account kind the Android client tells the servers (the official SDK's channel). */
    static final String ANDROID_CHANNEL = "17777";

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Kit kit;
    private Store store;
    private Relay relay;
    private LoginCard card;
    /** Over the black screen while the game loads, until the card is up. */
    private StartCover cover;
    /** The server the game talks to; null until the card chose one. */
    private Server server;
    /** Fetched by the card for the game's first login. */
    private Session pending;
    /** The game's current login. */
    private volatile Session session;
    /** The chosen server keeps the game's own login: the SDK's own calls answer the game. */
    private volatile boolean ownLogin;
    /** The game logged out: its next login goes through the card. */
    private boolean loggedOut;
    private boolean asking;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Texts.use(Kit.catalog(this));
        kit = Kit.load(this);
        store = new Store(this);
        cover = new StartCover(this, kit);
        cover.show();
        openRelay();
    }

    private boolean openRelay() {
        if (relay != null) return true;
        try {
            relay = new Relay(Relay.PORT);
            return true;
        } catch (IOException e) {
            Log.e(TAG, "relay: " + e);
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        work.shutdownNow();
        if (card != null) card.dismiss();
        dropCover();
        if (relay != null) {
            try {
                relay.close();
            } catch (IOException ignored) {
            }
        }
        super.onDestroy();
    }

    // ---- the SDK's start and login ----

    @Override
    public void doInit() {
        Log.d(TAG, "doInit");
        ui.post(() -> {
            if (server == null) showCard(null);
            else if (ownLogin) super.doInit();
            else callUnityFunc("onInitSuccess", "{}");
        });
    }

    private void showCard(String message) {
        if (card != null && card.isShowing()) return;
        card = new LoginCard(this, kit, store, server == null ? null : server.address, message, new LoginCard.Listener() {
            @Override
            public String ready(Server chosen, Session fresh) {
                return onLoggedIn(chosen, fresh);
            }

            @Override
            public void closeFor(Server next) {
                closeApp();
            }

            @Override
            public void startAgain() {
                // The game looks through its files only as it starts.
                startActivity(android.content.Intent.makeRestartActivityTask(
                        getPackageManager().getLaunchIntentForPackage(getPackageName()).getComponent()));
                Runtime.getRuntime().exit(0);
            }
        });
        card.show();
        // The cover goes once the card has faded in over it, with the same backdrop underneath.
        ui.postDelayed(this::dropCover, 600);
    }

    private void dropCover() {
        if (cover == null) return;
        cover.dismiss();
        cover = null;
    }

    /** The card is done: the first time, the game may now go on to that server, with the
     *  card's session, or (none) with the SDK's own login. */
    private String onLoggedIn(Server chosen, Session fresh) {
        if (server == null) {
            if (!openRelay()) return Texts.noRelay();
            server = chosen;
            relay.pointAt(chosen.address);
            Log.d(TAG, "server " + chosen.address + ", game going on" + (fresh == null ? ", its own login" : ""));
            if (fresh == null) {
                ownLogin = true;
                super.doInit();
                return null;
            }
            pending = fresh;
            callUnityFunc("onInitSuccess", "{}");
        } else {
            loggedOut = false;
            answer(fresh);
        }
        return null;
    }

    @Override
    public void requestLogin() {
        Log.d(TAG, "requestLogin");
        if (ownLogin) super.requestLogin();
        else ui.post(this::login);
    }

    private void login() {
        if (pending != null) {
            Session s = pending;
            pending = null;
            answer(s);
            return;
        }
        Login login = server == null ? null : store.login(server.address);
        if (server == null || loggedOut || login == null) {
            showCard(null);
            return;
        }
        if (asking) return;
        asking = true;
        Address at = server.address;
        work.execute(() -> {
            Session s = null;
            AccountError error = null;
            try {
                s = Account.of(at, kit.localCa).play(login);
            } catch (AccountError e) {
                error = e;
            }
            Session got = s;
            AccountError failed = error;
            ui.post(() -> {
                asking = false;
                if (got != null) {
                    answer(got);
                    return;
                }
                if (failed.loggedOut()) store.forget(at, login.device);
                showCard(failed.text());
            });
        });
    }

    private void answer(Session s) {
        session = s;
        callUnityFunc("onLoginSuccess", Json.loginSuccess(s));
    }

    @Override
    public void requestLogout() {
        Log.d(TAG, "requestLogout");
        if (ownLogin) {
            super.requestLogout();
            return;
        }
        ui.post(() -> {
            session = null;
            pending = null;
            loggedOut = true;
            callUnityFunc("onLogoutSuccess", "success");
        });
    }

    @Override
    public void requestFreeLogin() {
        if (ownLogin) super.requestFreeLogin();
        else requestLogin();
    }

    @Override
    public void requestGoogleLogin() {
        if (ownLogin) super.requestGoogleLogin();
        else requestLogin();
    }

    @Override
    public void requestFacebookLogin() {
        if (ownLogin) super.requestFacebookLogin();
        else requestLogin();
    }

    @Override
    public void requestAppleLogin() {
        if (ownLogin) super.requestAppleLogin();
        else requestLogin();
    }

    @Override
    public String getUserId() {
        if (ownLogin) return super.getUserId();
        Session s = session;
        return s == null ? "" : s.uid;
    }

    @Override
    public boolean isUserGuest() {
        return ownLogin && super.isUserGuest();
    }

    @Override
    public boolean requestCheckLoginValid() {
        return ownLogin ? super.requestCheckLoginValid() : session != null;
    }

    @Override
    public String getChannelId() {
        return ownLogin ? super.getChannelId() : ANDROID_CHANNEL;
    }

    private void closeApp() {
        finishAndRemoveTask();
        ui.postDelayed(() -> System.exit(0), 300);
    }

    // ---- payments: Bugfield takes none ----

    @Override
    public void requestPay(String a0, String a1, String a2, String a3, String a4, String a5, String a6,
            String a7, String a8, String a9, String a10, String a11, String a12) {
        callUnityFunc("onPayFailed", Json.payFailed(""));
    }

    @Override
    public void requestCheckPendingHistoryOrder() {}

    @Override
    public void requestBillingConfigAsync() {}

    @Override
    public void requestQueryGoogleSku(String a0) {}

    @Override
    public void requestSingleGameOrderFinish(String a0) {}

    // ---- the SDK's own screens and services: none ----

    @Override
    public void requestUserCenter() {
        // The SDK's account center is part of the game's own login.
        if (ownLogin) super.requestUserCenter();
    }

    @Override
    public void requestShowFloat() {}

    @Override
    public void requestCloseFloat() {}

    @Override
    public void requestBindUser(String a0) {}

    @Override
    public void requestUserTrash() {}

    @Override
    public void requestUserTrashNoUI() {}

    @Override
    public void requestGoChatActivity() {}

    @Override
    public void requestOpenReview() {}

    @Override
    public void requestUpdateRole(String a0, String a1, String a2, String a3, String a4, String a5) {}

    // ---- analytics: nothing is sent ----

    @Override
    public void getFirebaseAppInstanceId() {
        callUnityFunc("onGetFirebaseAppInstanceId", "");
    }

    @Override
    public String requestAppsFlyerId() {
        return "";
    }

    @Override
    public void requestAppsFlyerEvent(String a0, String a1) {}

    @Override
    public void requestFirebaseEvent(String a0, String a1) {}

    @Override
    public void requestFacebookEvent(String a0, double a1, String a2) {}

    @Override
    public void requestFacebookInitiatedCheckout(String a0, String a1, String a2, int a3, boolean a4, String a5, double a6) {}

    @Override
    public void requestFacebookPurchase(double a0, String a1, String a2) {}

    @Override
    public void requestAdjustEvent(String a0) {}

    @Override
    public void requestAdjustEvent(String a0, String a1) {}

    @Override
    public void requestAdjustEvent(String a0, String a1, String a2, String a3) {}

    @Override
    public void requestAdjustEvent(String a0, String a1, String a2, String a3, String a4) {}

    @Override
    public void requestAdjustAdRevenue(String a0, String a1, String a2, int a3, String a4, String a5, String a6, String a7) {}

    @Override
    public void requestTapDBTrackEvent(String a0, String a1) {}

    @Override
    public void requestTapDBUserAdd(String a0) {}

    @Override
    public void requestTapDBUserInitialize(String a0) {}

    @Override
    public void requestTapDBUserUpdate(String a0) {}

    @Override
    public void requestTapDBDeviceAdd(String a0) {}

    @Override
    public void requestTapDBDeviceInitialize(String a0) {}

    @Override
    public void requestTapDBDeviceUpdate(String a0) {}

    @Override
    public void requestTapDBRegisterStaticProperties(String a0) {}

    @Override
    public void requestTapDBUnregisterStaticProperty(String a0) {}

    @Override
    public void requestTapDBClearStaticProperties() {}
}
