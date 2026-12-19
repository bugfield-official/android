package org.bugfield.client;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every text the app shows, by its message in the {@link Catalog}: the PC launcher's
 * {@code launcher.ftl} where the launcher says the same, the app's own {@code app.ftl}
 * (ids starting {@code app-}) otherwise.
 */
public final class Texts {
    private Texts() {}

    /** Until the app's catalog is read: no words, only message ids. */
    private static volatile Catalog catalog = Catalog.of(Collections.<String, List<String>>emptyMap(),
            Locale.ENGLISH, Catalog.ENGLISH_PLURALS, new java.util.ArrayList<>());

    /** From now on, every text comes from catalog {@code c}. */
    public static void use(Catalog c) {
        catalog = c;
    }

    /** Every message id the app uses, to check each catalog has them. */
    public static final List<String> IDS = Collections.unmodifiableList(java.util.Arrays.asList(
            "log-in", "app-register", "create-account", "account-name", "account-name-hint", "password",
            "password-hint", "app-show", "app-hide", "app-show-password", "app-hide-password", "app-start",
            "logging-in", "start-starting", "add-account", "app-accounts", "old-uid", "login-fill-in",
            "app-offline", "app-checking", "app-add-address", "app-address-hint", "add-server", "cancel",
            "remove-server", "app-bad-address", "start-choose-server", "app-no-servers", "app-close-bugfield",
            "log-out-of", "app-signed-in-as", "app-reopen-for", "account-unreachable", "app-no-service",
            "account-bad-reply", "app-no-relay", "account-wrong-login", "account-no-password",
            "account-name-taken", "account-bad-name", "account-bad-password", "account-too-many",
            "account-busy", "account-logged-out", "account-server-error", "repeat-password", "register-fill-in",
            "passwords-differ", "change-password", "current-password", "new-password", "repeat-new-password",
            "password-fill-in", "changing-password", "change-password-note", "password-changed",
            "account-wrong-password", "app-game-login", "app-game-login-note", "add-server-use-bugfield-login", "add-server-checking",
            "add-server-no-bugfield-login", "add-server-title", "remove-server-question", "app-update-ready",
            "app-update", "app-update-downloading", "app-update-installing", "app-update-unreachable",
            "app-update-damaged", "app-update-not-installed", "app-update-install-failed", "app-try-again",
            "app-files-needed", "app-files-wifi", "app-files-download", "app-files-downloading",
            "app-files-keep-open", "app-files-pause", "app-files-ready", "app-files-unreachable",
            "app-files-not-offered", "app-files-damaged", "app-files-no-room"));

    private static String t(String id, Object... args) {
        return catalog.format(id, args);
    }

    public static String logIn() { return t("log-in"); }
    public static String filesNeeded(String size) { return t("app-files-needed", "size", size); }
    public static String filesWifi() { return t("app-files-wifi"); }
    public static String filesDownload() { return t("app-files-download"); }
    public static String filesDownloading(String done, String size) { return t("app-files-downloading", "done", done, "size", size); }
    public static String filesKeepOpen() { return t("app-files-keep-open"); }
    public static String filesPause() { return t("app-files-pause"); }
    public static String filesReady() { return t("app-files-ready"); }
    public static String filesUnreachable() { return t("app-files-unreachable"); }
    public static String filesNotOffered() { return t("app-files-not-offered"); }
    public static String filesDamaged() { return t("app-files-damaged"); }
    public static String filesNoRoom(String size) { return t("app-files-no-room", "size", size); }
    /** Bytes as players read them: "2.3 GB", "45 MB". */
    public static String bytes(long n) {
        if (n >= 100_000_000L) return String.format(java.util.Locale.getDefault(), "%.1f GB", n / 1e9);
        return String.format(java.util.Locale.getDefault(), "%d MB", (n + 999_999) / 1_000_000);
    }
    public static String updateReady() { return t("app-update-ready"); }
    public static String update() { return t("app-update"); }
    public static String updateDownloading(int percent) { return t("app-update-downloading", "percent", percent); }
    public static String updateInstalling() { return t("app-update-installing"); }
    public static String updateUnreachable() { return t("app-update-unreachable"); }
    public static String updateDamaged() { return t("app-update-damaged"); }
    public static String updateNotInstalled() { return t("app-update-not-installed"); }
    public static String updateInstallFailed(String why) { return t("app-update-install-failed", "why", why); }
    public static String tryAgain() { return t("app-try-again"); }
    public static String register() { return t("app-register"); }
    public static String createAccount() { return t("create-account"); }
    public static String accountName() { return t("account-name"); }
    public static String accountNameHint() { return t("account-name-hint"); }
    public static String password() { return t("password"); }
    public static String passwordHint() { return t("password-hint"); }
    public static String show() { return t("app-show"); }
    public static String hide() { return t("app-hide"); }
    public static String showPassword() { return t("app-show-password"); }
    public static String hidePassword() { return t("app-hide-password"); }
    public static String start() { return t("app-start"); }
    public static String loggingIn() { return t("logging-in"); }
    public static String starting() { return t("start-starting"); }
    public static String addAccount() { return t("add-account"); }
    public static String accounts() { return t("app-accounts"); }
    public static String oldUid() { return t("old-uid"); }
    public static String fillIn() { return t("login-fill-in"); }
    public static String registerFillIn() { return t("register-fill-in"); }
    public static String passwordsDiffer() { return t("passwords-differ"); }
    public static String repeatPassword() { return t("repeat-password"); }
    public static String changePassword() { return t("change-password"); }
    public static String currentPassword() { return t("current-password"); }
    public static String newPassword() { return t("new-password"); }
    public static String repeatNewPassword() { return t("repeat-new-password"); }
    public static String passwordFillIn() { return t("password-fill-in"); }
    public static String changingPassword() { return t("changing-password"); }
    public static String changePasswordNote() { return t("change-password-note"); }
    public static String passwordChanged() { return t("password-changed"); }
    public static String offline() { return t("app-offline"); }
    public static String gameLogin() { return t("app-game-login"); }
    public static String gameLoginNote() { return t("app-game-login-note"); }
    public static String useBugfieldLogin() { return t("add-server-use-bugfield-login"); }
    public static String addChecking() { return t("add-server-checking"); }
    public static String noBugfieldLogin() { return t("add-server-no-bugfield-login"); }
    public static String checking() { return t("app-checking"); }
    public static String addAddress() { return t("app-add-address"); }
    public static String addServerTitle() { return t("add-server-title"); }
    public static String addressHint() { return t("app-address-hint"); }
    public static String add() { return t("add-server"); }
    public static String cancel() { return t("cancel"); }
    public static String remove() { return t("remove-server"); }

    public static String removeServer(String server) {
        return t("remove-server-question", "server", server);
    }

    public static String badAddress() { return t("app-bad-address"); }
    public static String chooseServer() { return t("start-choose-server"); }
    public static String noServers() { return t("app-no-servers"); }
    public static String closeBugfield() { return t("app-close-bugfield"); }
    public static String noService() { return t("app-no-service"); }
    public static String badReply() { return t("account-bad-reply"); }
    public static String noRelay() { return t("app-no-relay"); }

    public static String logOutOf(String name) {
        return t("log-out-of", "name", name);
    }

    public static String signedInAs(String name) {
        return t("app-signed-in-as", "name", name);
    }

    /** Picking another server once the game has talked to one: the app restarts. */
    public static String reopenFor(String server) {
        return t("app-reopen-for", "server", server);
    }

    public static String unreachable(String detail) {
        return t("account-unreachable", "detail", detail);
    }

    /** The account service's refusal codes, in the player's words. */
    public static String refused(String code) {
        return t(REFUSALS.getOrDefault(code, "account-server-error"));
    }

    private static final Map<String, String> REFUSALS = refusals();

    private static Map<String, String> refusals() {
        Map<String, String> m = new java.util.HashMap<>();
        m.put("wrong-login", "account-wrong-login");
        m.put("wrong-password", "account-wrong-password");
        m.put("no-password", "account-no-password");
        m.put("name-taken", "account-name-taken");
        m.put("bad-name", "account-bad-name");
        m.put("bad-password", "account-bad-password");
        m.put("too-many-attempts", "account-too-many");
        m.put("busy", "account-busy");
        m.put("bad-device", "account-logged-out");
        return m;
    }
}
