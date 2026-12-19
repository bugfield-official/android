package org.bugfield.client;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The first screen: one card over the Bugfield art, with the server to play on, then that
 * server's login (Log in / Register) or, when the app is already logged in there, Start. A
 * server added with the game's own login ({@link ServerLogin#GAME}) shows only Start: the
 * game then logs in itself. Adding a server asks which login it uses ("Use Bugfield Login System").
 * The game is held until the card is done, so it talks to no server before one is chosen.
 * Shown again (locked to the game's server) when the game logs out; picking another server
 * then closes the app, since the game cannot change servers while it runs.
 */
public final class LoginCard {
    /** What the card hands back. */
    public interface Listener {
        /** Ready to play on {@code server}: {@code session} is the game's login for this start,
         *  or null where the game logs in itself (ServerLogin.GAME). Returns an error to show,
         *  or null when the game goes on. */
        String ready(Server server, Session session);

        /** The game's files are complete: start the app again, for the game to find them. */
        void startAgain();

        /** The player picked another server while the game runs: close the app. */
        void closeFor(Server server);
    }

    private final Activity activity;
    private final Kit kit;
    private final Store store;
    /** The server the game already talks to; null before the game has a server. */
    private final Address lockedTo;
    private final Listener listener;
    private final Palette pal;
    /** Every size and text times this (Scale.unit of the screen's short side). */
    private final float unit;
    private final Dialog dialog;
    private final LinearLayout card;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** Server address -> online (true), offline (false); absent: not checked yet. */
    private final Map<Address, Boolean> status = new HashMap<>();

    private Server server;
    private boolean registering;
    /** The form is open for one more account while others are logged in (Add account). */
    private boolean adding;
    /** The current account's Change password form is open (from the account menu). */
    private boolean changing;
    /** The Add address form is open (from the server list), in place of the server's form. */
    private boolean addingServer;
    private String typedAddress = "";
    /** The Add address form's "Use Bugfield Login System": ticked as the form opens. */
    private boolean useBugfield = true;
    /** A question on the card in place of the form (remove a server, close Bugfield for
     *  another); null when none is asked. */
    private Confirm confirm;
    private boolean busy;
    /** Why the last request or form failed, shown in the error colour. */
    private String message;
    /** A line that is not a failure (the password changed). */
    private String note;
    private String typedName = "";
    private String typedPassword = "";
    private String typedRepeat = "";
    private String typedCurrent = "";
    private String typedNew = "";
    private String typedNewRepeat = "";
    /** The player chose to see the passwords (Show); masked otherwise. */
    private boolean passwordShown;
    /** The password fields on the card now, shown or masked together. */
    private final List<EditText> secrets = new ArrayList<>();

    /** App updates, apart from the card's requests: a download takes a while. */
    private final ExecutorService updates = Executors.newSingleThreadExecutor();
    /** A newer app the chosen server's update host offers; null: none found (yet). */
    private AppUpdate.Offer offer;
    private UpdateStep updateStep = UpdateStep.NONE;
    private int updatePercent;
    /** Why the last update try failed, shown in the error colour. */
    private String updateProblem;
    /** The downloaded update, checked, kept to install again if the player turned it down. */
    private java.io.File downloaded;
    /** The update line on the card, refreshed in place (the form below keeps what is typed). */
    private LinearLayout updateSlot;
    private volatile boolean closed;

    /** The game's files, looked through and downloaded apart from the card's other work. */
    private final ExecutorService filesWork = Executors.newSingleThreadExecutor();
    /** The list of them; null: none listed, or the game runs already. */
    private GameFiles gameFiles;
    private FilesStep filesStep = FilesStep.NONE;
    /** The files still to download, and the server they come from. */
    private List<GameFiles.Item> filesMissing = java.util.Collections.emptyList();
    private Server filesFrom;
    private String filesProblem;
    private volatile boolean filesStopped;
    /** The download's line and bar, refreshed in place. */
    private TextView filesLine;
    private android.widget.ProgressBar filesBar;

    private enum FilesStep { NONE, NEEDED, DOWNLOADING, FAILED, READY }

    private enum UpdateStep { NONE, OFFERED, DOWNLOADING, INSTALLING, FAILED }

    public LoginCard(Activity activity, Kit kit, Store store, Address lockedTo, String message, Listener listener) {
        this.activity = activity;
        this.kit = kit;
        this.store = store;
        this.lockedTo = lockedTo;
        this.message = message;
        this.listener = listener;
        int night = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        this.pal = new Palette(night == Configuration.UI_MODE_NIGHT_YES);
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        this.unit = Scale.unit(Math.min(metrics.widthPixels, metrics.heightPixels) / metrics.density);

        dialog = Backdrop.window(activity);
        Window win = dialog.getWindow();
        FrameLayout root = Backdrop.view(activity, kit, night == Configuration.UI_MODE_NIGHT_YES, unit);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        FrameLayout centre = new FrameLayout(activity);
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(16));
        card.setBackground(rounded(pal.card, 0, dp(12)));
        int width = Math.min(dp(340), activity.getResources().getDisplayMetrics().widthPixels - dp(32));
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLp.setMargins(0, dp(10), 0, dp(10));
        centre.addView(card, cardLp);
        scroll.addView(centre, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(scroll, match());
        dialog.setContentView(root);
        if (win != null && Build.VERSION.SDK_INT >= 30) win.setDecorFitsSystemWindows(false);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }
        // Back closes a question or the Add address form first; otherwise the app goes to the
        // background.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != KeyEvent.KEYCODE_BACK) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (confirm != null) closeConfirm();
                else if (addingServer) {
                    if (!busy) closeAddServer();
                } else activity.moveTaskToBack(true);
            }
            return true;
        });
        server = pickStart();
    }

    public void show() {
        dialog.show();
        hideSystemBars();
        render();
        checkStatus(servers());
        checkUpdate(server);
        java.io.File files = activity.getExternalFilesDir(null);
        if (kit.gameFiles != null && lockedTo == null && files != null) {
            gameFiles = GameFiles.read(kit.gameFiles, files);
            filesWork.execute(() -> {
                filesMissing = gameFiles.missing();
                android.util.Log.i(GameActivity.TAG, "game files: " + filesMissing.size() + " to download");
            });
        }
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void dismiss() {
        forgetTyped();
        closed = true;
        work.shutdownNow();
        updates.shutdownNow();
        filesStopped = true;
        filesWork.shutdownNow();
        if (dialog.isShowing()) dialog.dismiss();
    }

    // ---- what to show ----

    private List<Server> servers() {
        return Server.withAdded(kit.servers, store.added());
    }

    /** The game's server when locked, else the one chosen last, else the first listed. */
    private Server pickStart() {
        List<Server> all = servers();
        Address want = lockedTo != null ? lockedTo : store.chosen();
        for (Server s : all) if (s.address.equals(want)) return s;
        if (lockedTo != null) return new Server(lockedTo.toString(), "", lockedTo, true, ServerLogin.BUGFIELD);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Every password typed on the card is dropped, and Show goes back to masked. */
    private void forgetTyped() {
        typedPassword = "";
        typedRepeat = "";
        typedCurrent = "";
        typedNew = "";
        typedNewRepeat = "";
        passwordShown = false;
    }

    /** Neither a failure nor a note shows any more. */
    private void clearLines() {
        message = null;
        note = null;
    }

    private void render() {
        card.removeAllViews();
        secrets.clear();
        card.addView(serverRow(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        View line = new View(activity);
        line.setBackgroundColor(pal.divider);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
        lineLp.setMargins(0, dp(2), 0, dp(6));
        card.addView(line, lineLp);
        updateSlot = new LinearLayout(activity);
        updateSlot.setOrientation(LinearLayout.HORIZONTAL);
        updateSlot.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(updateSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refreshUpdate();

        if (confirm != null) {
            renderConfirm();
            return;
        }
        if (addingServer) {
            renderAddServer();
            return;
        }
        if (filesStep != FilesStep.NONE) {
            renderFiles();
            return;
        }
        if (server == null) {
            card.addView(text(Texts.noServers(), 15, pal.muted, false));
            return;
        }
        if (gameLogin()) {
            renderGameLogin();
            return;
        }
        Login login = adding ? null : store.login(server.address);
        if (login == null) changing = false;
        if (changing) renderChangePassword(login);
        else if (login != null) renderSignedIn(login);
        else renderForm();
        if (adding && store.login(server.address) != null) {
            centredLink(Texts.cancel()).setOnClickListener(v -> {
                adding = false;
                clearLines();
                render();
            });
        }
        if (!TextUtils.isEmpty(message)) {
            TextView m = text(message, 13, pal.error, false);
            m.setPadding(0, dp(6), 0, 0);
            card.addView(m);
        }
        if (!TextUtils.isEmpty(note)) {
            TextView n = text(note, 13, pal.muted, false);
            n.setPadding(0, dp(6), 0, 0);
            card.addView(n);
        }
        if (login == null) {
            TextView old = text(Texts.oldUid(), 12, pal.muted, false);
            old.setPadding(0, dp(8), 0, 0);
            card.addView(old);
        }
    }

    /** Redraws the server row alone (status answers), leaving what is typed below alone. */
    private void refreshServerRow() {
        if (card.getChildCount() == 0) return;
        card.removeViewAt(0);
        card.addView(serverRow(), 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
    }

    private View serverRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(pressable(Color.TRANSPARENT, pal.divider, dp(8)));
        row.setPadding(dp(8), 0, dp(8), 0);
        TextView name = text(server == null ? Texts.chooseServer() : server.name, 16, pal.ink, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (server != null) {
            TextView detail = text(detail(server), 13, statusColor(server), false);
            detail.setPadding(dp(8), 0, dp(8), 0);
            row.addView(detail);
        }
        TextView arrow = text("▾", 18, pal.muted, false);
        row.addView(arrow);
        row.setContentDescription(Texts.chooseServer());
        row.setOnClickListener(v -> openServerList(row));
        return row;
    }

    /** Beside a server's name: its region, then that it is offline, or else that the game logs
     *  in itself there. */
    private String detail(Server s) {
        Boolean up = status.get(s.address);
        String region = s.region.isEmpty() ? "" : s.region;
        if (up == null) return region.isEmpty() ? Texts.checking() : region;
        String more = !up ? Texts.offline() : s.login == ServerLogin.GAME ? Texts.gameLogin() : "";
        if (more.isEmpty()) return region;
        return region.isEmpty() ? more : region + " · " + more;
    }

    /** A server with the game's own login: no account here, only Start (the game asks for its
     *  login itself). */
    private void renderGameLogin() {
        TextView why = text(Texts.gameLoginNote(), 14, pal.muted, false);
        why.setPadding(dp(8), dp(4), dp(8), 0);
        card.addView(why);
        TextView start = button(Texts.start());
        start.setOnClickListener(v -> startOwnLogin());
        addButton(start, 14);
        if (!TextUtils.isEmpty(message)) {
            TextView m = text(message, 13, pal.error, false);
            m.setPadding(0, dp(6), 0, 0);
            card.addView(m);
        }
    }

    private int statusColor(Server s) {
        Boolean up = status.get(s.address);
        return up != null && !up ? pal.error : pal.muted;
    }

    private void renderSignedIn(Login login) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(pressable(Color.TRANSPARENT, pal.divider, dp(8)));
        row.setPadding(dp(8), dp(8), dp(8), dp(8));
        TextView who = text(Texts.signedInAs(login.name), 14, pal.ink, false);
        who.setSingleLine(true);
        who.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(text("▾", 16, pal.muted, false));
        row.setContentDescription(Texts.accounts());
        row.setOnClickListener(v -> openAccountMenu(row, login));
        card.addView(row);
        TextView start = button(busy ? Texts.starting() : Texts.start());
        start.setOnClickListener(v -> start(login));
        addButton(start, 14);
    }

    private void renderForm() {
        LinearLayout tabs = new LinearLayout(activity);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.addView(tab(Texts.logIn(), !registering, () -> registering = false), new LinearLayout.LayoutParams(0, dp(34), 1));
        tabs.addView(tab(Texts.register(), registering, () -> registering = true), new LinearLayout.LayoutParams(0, dp(34), 1));
        card.addView(tabs);

        EditText name = field(Texts.accountName(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(24)});
        name.setText(typedName);
        name.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        nameLp.setMargins(0, dp(10), 0, 0);
        card.addView(name, nameLp);
        if (registering) card.addView(hint(Texts.accountNameHint()));

        name.addTextChangedListener(keep(s -> typedName = s));

        EditText pw = secretField(Texts.password(), typedPassword, s -> typedPassword = s, true, 12);
        if (registering) card.addView(hint(Texts.passwordHint()));
        EditText repeat = registering ? secretField(Texts.repeatPassword(), typedRepeat, s -> typedRepeat = s, false, 10) : null;

        TextView go = button(busy ? Texts.loggingIn() : registering ? Texts.createAccount() : Texts.logIn());
        Runnable submit = () -> submit(name.getText().toString().trim(), pw.getText().toString(),
                repeat == null ? "" : repeat.getText().toString());
        go.setOnClickListener(v -> submit.run());
        submitOnDone(repeat != null ? repeat : pw, submit);
        addButton(go, 14);
    }

    /** The current account's Change password form: its current password, the new one twice,
     *  and that every other login to the account ends; Cancel goes back to Start. */
    private void renderChangePassword(Login login) {
        card.addView(text(Texts.changePassword(), 16, pal.ink, true));
        TextView who = text(Texts.signedInAs(login.name), 13, pal.muted, false);
        who.setPadding(0, dp(2), 0, 0);
        card.addView(who);
        EditText current = secretField(Texts.currentPassword(), typedCurrent, s -> typedCurrent = s, true, 10);
        EditText next = secretField(Texts.newPassword(), typedNew, s -> typedNew = s, false, 10);
        card.addView(hint(Texts.passwordHint()));
        EditText again = secretField(Texts.repeatNewPassword(), typedNewRepeat, s -> typedNewRepeat = s, false, 10);
        TextView warn = hint(Texts.changePasswordNote());
        warn.setPadding(dp(4), dp(8), 0, 0);
        card.addView(warn);

        TextView go = button(busy ? Texts.changingPassword() : Texts.changePassword());
        Runnable submit = () -> changePassword(login, current.getText().toString(), next.getText().toString(),
                again.getText().toString());
        go.setOnClickListener(v -> submit.run());
        submitOnDone(again, submit);
        addButton(go, 12);

        centredLink(Texts.cancel()).setOnClickListener(v -> {
            if (busy) return;
            changing = false;
            forgetTyped();
            clearLines();
            render();
        });
    }

    /**
     * A password field, added to the card {@code top} dp below the last view: masked unless the
     * player chose Show, its text kept by {@code keep} across redraws. {@code withEye}: the
     * Show/Hide toggle sits in it, for every password field on the card at once.
     */
    private EditText secretField(String hint, String typed, java.util.function.Consumer<String> keep,
            boolean withEye, int top) {
        FrameLayout box = new FrameLayout(activity);
        EditText pw = field(hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setFilters(new InputFilter[] {new InputFilter.LengthFilter(128)});
        if (withEye) pw.setPadding(dp(14), 0, dp(64), 0);
        pw.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        pw.setText(typed);
        // The masking is set last: setSingleLine (in field()) replaces it with its own.
        mask(pw);
        secrets.add(pw);
        box.addView(pw, match());
        if (withEye) {
            TextView eye = link(passwordShown ? Texts.hide() : Texts.show());
            eye.setContentDescription(passwordShown ? Texts.hidePassword() : Texts.showPassword());
            eye.setPadding(dp(12), 0, dp(14), 0);
            eye.setGravity(Gravity.CENTER);
            eye.setOnClickListener(v -> {
                passwordShown = !passwordShown;
                for (EditText s : secrets) {
                    int at = s.getSelectionEnd();
                    mask(s);
                    s.setSelection(Math.max(0, Math.min(at, s.length())));
                }
                eye.setText(passwordShown ? Texts.hide() : Texts.show());
                eye.setContentDescription(passwordShown ? Texts.hidePassword() : Texts.showPassword());
            });
            box.addView(eye, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        }
        pw.addTextChangedListener(keep(keep));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        lp.setMargins(0, dp(top), 0, 0);
        card.addView(box, lp);
        return pw;
    }

    /** The keyboard's Done on the form's last field sends the form. */
    private static void submitOnDone(EditText last, Runnable submit) {
        last.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        last.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });
    }

    /** Keeps a field's text as it is typed. */
    private static android.text.TextWatcher keep(java.util.function.Consumer<String> into) {
        return new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable s) {
                into.accept(s.toString());
            }
        };
    }

    // ---- the server list ----

    private void openServerList(View anchor) {
        if (busy) return;
        List<Server> all = servers();
        List<String> rows = new ArrayList<>();
        for (Server s : all) {
            String d = detail(s);
            rows.add(d.isEmpty() ? s.name : s.name + "  ·  " + d);
        }
        rows.add(Texts.addAddress());
        ListPopupWindow list = new ListPopupWindow(activity);
        list.setAnchorView(anchor);
        list.setModal(true);
        list.setAdapter(new ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, rows) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                // Never reused: an added server's row is wrapped with its remove button.
                TextView t = (TextView) super.getView(position, null, parent);
                t.setTextColor(position == rows.size() - 1 ? pal.primary : pal.ink);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * unit);
                t.setTypeface(face(false));
                t.setMinHeight(dp(48));
                if (position >= all.size() || !all.get(position).added) return t;
                Server s = all.get(position);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView remove = text("×", 22, pal.muted, false);
                remove.setGravity(Gravity.CENTER);
                remove.setContentDescription(Texts.remove());
                remove.setBackground(pressable(Color.TRANSPARENT, pal.divider, dp(8)));
                remove.setFocusable(false);
                remove.setOnClickListener(v -> {
                    list.dismiss();
                    LoginCard.this.remove(s);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
                lp.setMargins(0, 0, dp(6), 0);
                row.addView(remove, lp);
                return row;
            }
        });
        list.setBackgroundDrawable(rounded(pal.card | 0xFF000000, pal.fieldLine, dp(10)));
        list.setOnItemClickListener((parent, view, position, id) -> {
            list.dismiss();
            if (position == all.size()) addAddress();
            else pick(all.get(position));
        });
        list.show();
    }

    private void pick(Server s) {
        if (lockedTo != null && !s.address.equals(lockedTo)) {
            ask(Texts.reopenFor(s.name), Texts.closeBugfield(), () -> {
                store.choose(s.address);
                dismiss();
                listener.closeFor(s);
            });
            return;
        }
        server = s;
        clearLines();
        adding = false;
        if (filesStep != FilesStep.DOWNLOADING && filesStep != FilesStep.READY) filesStep = FilesStep.NONE;
        changing = false;
        addingServer = false;
        confirm = null;
        forgetTyped();
        store.choose(s.address);
        render();
        checkStatus(java.util.Collections.singletonList(s));
        checkUpdate(s);
    }

    /** Opens the Add address form on the card, empty and with "Use Bugfield Login System"
    *  ticked. */
    private void addAddress() {
        addingServer = true;
        typedAddress = "";
        useBugfield = true;
        confirm = null;
        clearLines();
        render();
    }

    /** Back to the server's own form, the typed address dropped. */
    private void closeAddServer() {
        addingServer = false;
        typedAddress = "";
        useBugfield = true;
        clearLines();
        render();
    }

    /**
     * The Add address form: the address, "Use Bugfield Login System", Add and Cancel. Ticked, the
     * server is asked first and added only if it supports the Bugfield login; one that does not,
     * or does not answer, is refused with why. Unticked, it is added at once with the game's
     * own login. An address already listed is chosen as it is.
     */
    private void renderAddServer() {
        card.addView(text(Texts.addServerTitle(), 16, pal.ink, true));
        EditText input = field(Texts.addressHint(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Address.MAX_LENGTH)});
        input.setText(typedAddress);
        input.addTextChangedListener(keep(s -> typedAddress = s));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        inputLp.setMargins(0, dp(10), 0, 0);
        card.addView(input, inputLp);

        CheckBox bugfield = new CheckBox(activity);
        bugfield.setText(Texts.useBugfieldLogin());
        bugfield.setChecked(useBugfield);
        bugfield.setTextColor(pal.ink);
        bugfield.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * unit);
        bugfield.setTypeface(face(false));
        bugfield.setButtonTintList(ColorStateList.valueOf(pal.primary));
        bugfield.setEnabled(!busy);
        bugfield.setMinHeight(dp(40));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(0, dp(6), 0, 0);
        card.addView(bugfield, boxLp);

        TextView go = button(busy ? Texts.addChecking() : Texts.add());
        Runnable submit = () -> addServer(input.getText().toString());
        go.setOnClickListener(v -> submit.run());
        submitOnDone(input, submit);
        addButton(go, 16);

        centredLink(Texts.cancel()).setOnClickListener(v -> {
            if (!busy) closeAddServer();
        });
        TextView why = text(message == null ? "" : message, 13, pal.error, false);
        why.setPadding(0, dp(6), 0, 0);
        why.setVisibility(TextUtils.isEmpty(message) ? View.GONE : View.VISIBLE);
        card.addView(why);
        // A changed choice makes the last refusal stale.
        bugfield.setOnCheckedChangeListener((b, on) -> {
            useBugfield = on;
            message = null;
            why.setVisibility(View.GONE);
        });
    }

    /** Add on the Add address form. */
    private void addServer(String typed) {
        if (busy) return;
        AddServer add = AddServer.of(typed, servers(), useBugfield);
        switch (add.step) {
            case BAD_ADDRESS:
                message = Texts.badAddress();
                render();
                return;
            case LISTED:
                addingServer = false;
                pick(add.listed);
                return;
            case ADD_GAME:
                added(add.address, ServerLogin.GAME);
                return;
            case CHECK:
                break;
        }
        Address a = add.address;
        busy = true;
        clearLines();
        render();
        work.execute(() -> {
            String refused;
            try {
                refused = AddServer.refusal(ServerLogin.of(a));
            } catch (AccountError e) {
                refused = e.text();
            }
            String why = refused;
            activity.runOnUiThread(() -> {
                busy = false;
                if (why != null) {
                    message = why;
                    render();
                } else {
                    added(a, ServerLogin.BUGFIELD);
                }
            });
        });
    }

    /** A server went in: kept with its login, chosen. */
    private void added(Address a, ServerLogin login) {
        store.add(a, login);
        addingServer = false;
        typedAddress = "";
        useBugfield = true;
        for (Server s : servers()) if (s.address.equals(a)) pick(s);
    }

    private void remove(Server s) {
        ask(Texts.removeServer(s.name), Texts.remove(), () -> {
            store.remove(s.address);
            if (server != null && server.address.equals(s.address)) server = pickStart();
            render();
        });
    }

    // ---- questions ----

    /** A question on the card: its words, the button that does it, and Cancel. */
    private static final class Confirm {
        final String question;
        final String action;
        final Runnable yes;

        Confirm(String question, String action, Runnable yes) {
            this.question = question;
            this.action = action;
            this.yes = yes;
        }
    }

    /** Asks on the card, in place of the form, until answered or cancelled (or Back). */
    private void ask(String question, String action, Runnable yes) {
        confirm = new Confirm(question, action, yes);
        clearLines();
        render();
    }

    private void closeConfirm() {
        confirm = null;
        render();
    }

    private void renderConfirm() {
        Confirm c = confirm;
        TextView q = text(c.question, 15, pal.ink, false);
        q.setPadding(dp(8), dp(4), dp(8), 0);
        card.addView(q);
        TextView go = button(c.action);
        go.setOnClickListener(v -> {
            confirm = null;
            c.yes.run();
        });
        addButton(go, 14);
        centredLink(Texts.cancel()).setOnClickListener(v -> closeConfirm());
    }

    /** Asks each server whether it answers (its dispatch), one at a time, off the screen. */
    private void checkStatus(List<Server> list) {
        for (Server s : list) {
            work.execute(() -> {
                boolean up;
                try {
                    Account.servicePort(s.address);
                    up = true;
                } catch (AccountError e) {
                    up = e.kind != AccountError.Kind.UNREACHABLE;
                }
                boolean answer = up;
                activity.runOnUiThread(() -> {
                    status.put(s.address, answer);
                    if (dialog.isShowing()) refreshServerRow();
                });
            });
        }
    }

    // ---- the game's files ----

    /** The player may play: on to the game, or first to the files it still needs. */
    private void proceed(Server s, Session session) {
        busy = true;
        render();
        // Runs after the look through the files that show() began.
        filesWork.execute(() -> activity.runOnUiThread(() -> {
            busy = false;
            if (closed) return;
            if (!filesMissing.isEmpty()) {
                filesFrom = s;
                showFiles(FilesStep.NEEDED);
                return;
            }
            String refused = listener.ready(s, session);
            if (refused != null) {
                message = refused;
                render();
                return;
            }
            dismiss();
        }));
    }

    private void showFiles(FilesStep step) {
        filesStep = step;
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            if (step == FilesStep.DOWNLOADING) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        render();
    }

    private void renderFiles() {
        long size = GameFiles.size(filesMissing);
        boolean failed = filesStep == FilesStep.FAILED;
        String line = filesStep == FilesStep.READY ? Texts.filesReady()
                : filesStep == FilesStep.DOWNLOADING ? Texts.filesDownloading(Texts.bytes(0), Texts.bytes(size))
                : failed ? filesProblem : Texts.filesNeeded(Texts.bytes(size));
        filesLine = text(line, 15, failed ? pal.error : pal.ink, false);
        filesLine.setPadding(dp(8), dp(4), dp(8), 0);
        card.addView(filesLine);
        if (filesStep == FilesStep.READY) return;
        if (filesStep == FilesStep.DOWNLOADING) {
            filesBar = new android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            filesBar.setMax(1000);
            filesBar.setProgressTintList(android.content.res.ColorStateList.valueOf(pal.primary));
            filesBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(pal.muted));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
            lp.setMargins(dp(8), dp(12), dp(8), dp(4));
            card.addView(filesBar, lp);
            TextView open = text(Texts.filesKeepOpen(), 13, pal.muted, false);
            open.setPadding(dp(8), dp(4), dp(8), 0);
            card.addView(open);
            centredLink(Texts.filesPause()).setOnClickListener(v -> filesStopped = true);
            return;
        }
        if (!failed) {
            TextView wifi = text(Texts.filesWifi(), 13, pal.muted, false);
            wifi.setPadding(dp(8), dp(4), dp(8), 0);
            card.addView(wifi);
        }
        TextView go = button(failed ? Texts.tryAgain() : Texts.filesDownload());
        go.setOnClickListener(v -> downloadFiles());
        addButton(go, 14);
        centredLink(Texts.cancel()).setOnClickListener(v -> showFiles(FilesStep.NONE));
    }

    private void downloadFiles() {
        if (filesStep == FilesStep.DOWNLOADING) return;
        filesStopped = false;
        showFiles(FilesStep.DOWNLOADING);
        Server from = filesFrom;
        List<GameFiles.Item> wanted = filesMissing;
        long size = GameFiles.size(wanted);
        java.util.concurrent.atomic.AtomicLong shown = new java.util.concurrent.atomic.AtomicLong(-1);
        filesWork.execute(() -> {
            String problem = null;
            try {
                String host = AppUpdate.updatesOf(from.address);
                if (host == null) throw new GameFiles.Problem(GameFiles.Problem.Kind.NOT_OFFERED, "no update host");
                gameFiles.download(host, AppUpdate.tls(host, kit.localCa), wanted, got -> {
                    // The bar has a thousand steps. Each is drawn once.
                    long step = got * 1000 / size;
                    if (shown.getAndSet(step) == step) return;
                    activity.runOnUiThread(() -> {
                        if (filesStep != FilesStep.DOWNLOADING) return;
                        filesBar.setProgress((int) step);
                        filesLine.setText(Texts.filesDownloading(Texts.bytes(got), Texts.bytes(size)));
                    });
                }, () -> filesStopped);
            } catch (GameFiles.Problem e) {
                android.util.Log.w(GameActivity.TAG, "game files: " + e.kind + " " + e.getMessage());
                problem = e.kind == GameFiles.Problem.Kind.NOT_OFFERED ? Texts.filesNotOffered()
                        : e.kind == GameFiles.Problem.Kind.NO_ROOM ? Texts.filesNoRoom(Texts.bytes(size))
                        : e.kind == GameFiles.Problem.Kind.DAMAGED ? Texts.filesDamaged() : Texts.filesUnreachable();
            } catch (AppUpdate.Problem e) {
                android.util.Log.w(GameActivity.TAG, "game files: " + e.getMessage());
                problem = Texts.filesUnreachable();
            }
            if (closed) return;
            List<GameFiles.Item> left = gameFiles.missing();
            String why = problem;
            activity.runOnUiThread(() -> {
                if (closed) return;
                filesMissing = left;
                filesProblem = why;
                showFiles(left.isEmpty() ? FilesStep.READY : why != null ? FilesStep.FAILED : FilesStep.NEEDED);
                if (left.isEmpty()) card.postDelayed(listener::startAgain, 1500);
            });
        });
    }

    // ---- app updates ----

    /** Asks {@code s}'s update host for a newer app, once one is not already offered. A server
     *  that cannot say is passed over quietly: the card works without updates. */
    private void checkUpdate(Server s) {
        if (s == null || offer != null || closed) return;
        updates.execute(() -> {
            AppUpdate.Offer found;
            try {
                found = AppUpdate.check(s.address, kit.appVersion, kit.localCa);
            } catch (AppUpdate.Problem e) {
                android.util.Log.i(GameActivity.TAG, "app update check on " + s.address + ": " + e.getMessage());
                return;
            }
            if (found == null) return;
            activity.runOnUiThread(() -> {
                if (offer != null || closed) return;
                offer = found;
                updateStep = UpdateStep.OFFERED;
                refreshUpdate();
            });
        });
    }

    /** The update line: what the update is doing, and its button. Hidden while none is offered. */
    private void refreshUpdate() {
        if (updateSlot == null) return;
        updateSlot.removeAllViews();
        if (updateStep == UpdateStep.NONE) {
            updateSlot.setVisibility(View.GONE);
            return;
        }
        updateSlot.setVisibility(View.VISIBLE);
        updateSlot.setPadding(dp(8), 0, 0, dp(6));
        String line;
        String action = null;
        int colour = pal.muted;
        switch (updateStep) {
            case OFFERED:
                line = Texts.updateReady();
                action = Texts.update();
                break;
            case DOWNLOADING:
                line = Texts.updateDownloading(updatePercent);
                break;
            case INSTALLING:
                line = Texts.updateInstalling();
                break;
            default:
                line = updateProblem;
                action = Texts.tryAgain();
                colour = pal.error;
        }
        TextView t = text(line, 13, colour, false);
        updateSlot.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (action != null) {
            TextView b = link(action);
            b.setPadding(dp(8), dp(6), dp(8), dp(6));
            b.setOnClickListener(v -> startUpdate());
            updateSlot.addView(b);
        }
    }

    /** Downloads the offered update (unless it already is), then installs it. */
    private void startUpdate() {
        if (offer == null || updateStep == UpdateStep.DOWNLOADING || updateStep == UpdateStep.INSTALLING) return;
        AppUpdate.Offer o = offer;
        updateStep = UpdateStep.DOWNLOADING;
        updatePercent = 0;
        refreshUpdate();
        java.io.File dir = new java.io.File(activity.getCacheDir(), "update");
        updates.execute(() -> {
            java.io.File apk = downloaded;
            if (apk == null || !apk.isFile()) {
                java.io.File[] old = dir.listFiles();
                if (old != null) for (java.io.File f : old) f.delete();
                dir.mkdirs();
                apk = new java.io.File(dir, "bugfield-" + o.version + ".apk");
                try {
                    AppUpdate.download(o, apk, kit.localCa, got -> {
                        int percent = (int) (got * 100 / o.size);
                        activity.runOnUiThread(() -> {
                            if (updateStep != UpdateStep.DOWNLOADING || percent == updatePercent) return;
                            updatePercent = percent;
                            refreshUpdate();
                        });
                    });
                } catch (AppUpdate.Problem e) {
                    android.util.Log.w(GameActivity.TAG, "app update download: " + e.getMessage());
                    String why = e.kind == AppUpdate.Problem.Kind.UNREACHABLE ? Texts.updateUnreachable() : Texts.updateDamaged();
                    activity.runOnUiThread(() -> updateFailed(why));
                    return;
                }
            }
            java.io.File ready = apk;
            if (closed) return;
            activity.runOnUiThread(() -> {
                downloaded = ready;
                updateStep = UpdateStep.INSTALLING;
                refreshUpdate();
            });
            try {
                Installer.install(activity, ready, new Installer.Listener() {
                    @Override
                    public void cancelled() {
                        updateFailed(Texts.updateNotInstalled());
                    }

                    @Override
                    public void failed(String why) {
                        android.util.Log.w(GameActivity.TAG, "app update install: " + why);
                        downloaded = null; // The next try downloads it again.
                        updateFailed(Texts.updateInstallFailed(why));
                    }
                });
            } catch (java.io.IOException | RuntimeException e) {
                android.util.Log.w(GameActivity.TAG, "app update install", e);
                activity.runOnUiThread(() -> updateFailed(Texts.updateInstallFailed(String.valueOf(e.getMessage()))));
            }
        });
    }

    private void updateFailed(String why) {
        updateStep = UpdateStep.FAILED;
        updateProblem = why;
        refreshUpdate();
    }

    /** The chosen server was added with the game's own login. */
    private boolean gameLogin() {
        return server != null && server.login == ServerLogin.GAME;
    }

    // ---- actions ----

    private void submit(String name, String password, String repeat) {
        if (busy) return;
        String refused = FormCheck.login(registering, name, password, repeat);
        if (refused != null) {
            message = refused;
            note = null;
            render();
            return;
        }
        Server s = server;
        boolean register = registering;
        run(() -> {
            Account acc = Account.of(s.address, kit.localCa);
            Login login = register ? acc.register(name, password) : acc.login(name, password);
            Logins all = store.logins(s.address);
            Login replaced = all.set(login);
            store.save(s.address, all);
            if (replaced != null) logOutQuietly(acc, replaced);
            return acc.play(login);
        }, s, null);
    }

    private void start(Login login) {
        if (busy) return;
        Server s = server;
        run(() -> Account.of(s.address, kit.localCa).play(login), s, login);
    }

    /** Starts on a server with the game's own login: no account, no session. */
    private void startOwnLogin() {
        if (busy) return;
        proceed(server, null);
    }

    /** The account menu: this server's other accounts (tap to play as one), then Add account,
     *  Change password and Log out of the current one, as the PC launcher's. */
    private void openAccountMenu(View anchor, Login current) {
        if (busy) return;
        List<Login> others = store.logins(server.address).all();
        others.remove(0);
        List<String> rows = new ArrayList<>();
        for (Login l : others) rows.add(l.name);
        int add = rows.size(), change = add + 1;
        rows.add(Texts.addAccount());
        rows.add(Texts.changePassword());
        rows.add(Texts.logOutOf(current.name));
        ListPopupWindow list = new ListPopupWindow(activity);
        list.setAnchorView(anchor);
        list.setModal(true);
        list.setAdapter(new ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, rows) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convert, parent);
                t.setTextColor(position < add ? pal.ink : position <= change ? pal.primary : pal.error);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * unit);
                t.setTypeface(face(false));
                t.setMinHeight(dp(48));
                return t;
            }
        });
        list.setBackgroundDrawable(rounded(pal.card | 0xFF000000, pal.fieldLine, dp(10)));
        list.setOnItemClickListener((parent, view, position, id) -> {
            list.dismiss();
            if (position < add) switchTo(others.get(position));
            else if (position == add) addAccount();
            else if (position == change) openChangePassword();
            else logOut(current);
        });
        list.show();
    }

    private void switchTo(Login other) {
        Logins all = store.logins(server.address);
        if (all.switchTo(other.uid)) store.save(server.address, all);
        clearLines();
        render();
    }

    /** The form, for one more account beside the others (Cancel goes back to them). */
    private void addAccount() {
        adding = true;
        registering = false;
        typedName = "";
        forgetTyped();
        clearLines();
        render();
    }

    private void openChangePassword() {
        changing = true;
        forgetTyped();
        clearLines();
        render();
    }

    /**
     * Changes the current account's password. On success the app keeps the server's new login
     * in place of {@code login} (whose device the server ended, as every other login to the
     * account) and goes back to Start, saying so. A login the server no longer knows is
     * forgotten, as a start that finds it gone does.
     */
    private void changePassword(Login login, String current, String next, String repeat) {
        if (busy) return;
        String refused = FormCheck.change(current, next, repeat);
        if (refused != null) {
            message = refused;
            note = null;
            render();
            return;
        }
        Server s = server;
        busy = true;
        clearLines();
        render();
        work.execute(() -> {
            Login renewed = null;
            AccountError error = null;
            try {
                renewed = Account.of(s.address, kit.localCa).changePassword(login, current, next);
            } catch (AccountError e) {
                error = e;
            }
            Login done = renewed;
            AccountError failed = error;
            activity.runOnUiThread(() -> {
                busy = false;
                if (failed != null) {
                    if (failed.loggedOut()) {
                        store.forget(s.address, login.device);
                        changing = false;
                        forgetTyped();
                    }
                    if (failed.kind == AccountError.Kind.UNREACHABLE) status.put(s.address, false);
                    message = failed.text();
                    render();
                    return;
                }
                Logins all = store.logins(s.address);
                all.set(done);
                store.save(s.address, all);
                changing = false;
                forgetTyped();
                note = Texts.passwordChanged();
                render();
            });
        });
    }

    /** Logs the current account out of the app and the server; the one used before it
     *  becomes current, or the form shows when none is left. */
    private void logOut(Login login) {
        Address a = server.address;
        Logins all = store.logins(a);
        all.forget(login.device);
        store.save(a, all);
        clearLines();
        render();
        work.execute(() -> {
            try {
                logOutQuietly(Account.of(a, kit.localCa), login);
            } catch (AccountError ignored) {
                // The server is away: its login ends on its own (device_days).
            }
        });
    }

    /** The server forgets a login of this app; nothing to tell the player if that fails. */
    private static void logOutQuietly(Account acc, Login login) {
        try {
            acc.logout(login);
        } catch (AccountError ignored) {
        }
    }

    private interface Step {
        Session get() throws AccountError;
    }

    /** Runs a login off the screen; on success hands the session on, else shows why.
     *  {@code using}: the stored login it plays, forgotten if the server no longer knows it. */
    private void run(Step step, Server s, Login using) {
        busy = true;
        clearLines();
        render();
        work.execute(() -> {
            Session session = null;
            AccountError error = null;
            try {
                session = step.get();
            } catch (AccountError e) {
                error = e;
            }
            Session done = session;
            AccountError failed = error;
            activity.runOnUiThread(() -> {
                busy = false;
                if (failed != null) {
                    if (failed.loggedOut() && using != null) store.forget(s.address, using.device);
                    if (failed.kind == AccountError.Kind.UNREACHABLE) status.put(s.address, false);
                    message = failed.text();
                    render();
                    return;
                }
                status.put(s.address, true);
                adding = false;
                proceed(s, done);
            });
        });
    }

    // ---- views ----

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * unit, activity.getResources().getDisplayMetrics()));
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(1, stroke);
        return g;
    }

    private static StateListDrawable pressable(int normal, int pressed, int radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_pressed}, rounded(pressed, 0, radius));
        s.addState(new int[] {}, rounded(normal, 0, radius));
        return s;
    }

    // The kit's font where it has one, else the phone's own.
    private Typeface face(boolean bold) {
        if (bold) return kit.bold != null ? kit.bold : Typeface.DEFAULT_BOLD;
        return kit.regular != null ? kit.regular : Typeface.DEFAULT;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * unit);
        t.setTextColor(color);
        t.setTypeface(face(bold));
        return t;
    }

    private TextView hint(String s) {
        TextView t = text(s, 11, pal.muted, false);
        t.setPadding(dp(4), dp(2), 0, 0);
        return t;
    }

    /** A text button (Material 3): Label Large in the primary colour. */
    private TextView link(String s) {
        TextView t = label(s, pal.primary);
        t.setPadding(dp(8), dp(6), 0, dp(6));
        t.setBackground(pressable(Color.TRANSPARENT, pal.divider, dp(6)));
        return t;
    }

    /** A link added to the card centred under what is above it (Cancel). */
    private TextView centredLink(String s) {
        TextView t = link(s);
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(4), 0, 0);
        card.addView(t, lp);
        return t;
    }

    /**
     * A filled button (Material 3): Label Large in onPrimary on a fully rounded primary
     * container, 40 dp tall inside a 48 dp touch target ({@link #addButton}); pressed, the
     * label colour lies over it at 10%.
     */
    private TextView button(String text) {
        TextView b = label(text, pal.onPrimary);
        b.setGravity(Gravity.CENTER);
        int pressed = over(pal.primary, pal.onPrimary, 0.10f);
        int inset = dp(4);
        StateListDrawable fill = pressable(busy ? pressed : pal.primary, pressed, dp(20));
        b.setBackground(new InsetDrawable(fill, 0, inset, 0, inset));
        b.setPadding(dp(24), 0, dp(24), 0);
        b.setEnabled(!busy);
        b.setAlpha(busy ? 0.75f : 1f);
        return b;
    }

    /** Puts a filled button on the card, full width, {@code gap} dp below what is above it (to
     *  the button's edge, not its touch target). */
    private void addButton(TextView b, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(gap - 4), 0, 0);
        card.addView(b, lp);
    }

    /** Material 3's Label Large: 14 sp, medium weight, 0.1 sp letter spacing. */
    private TextView label(String s, int color) {
        TextView t = text(s, 14, color, false);
        t.setTypeface(medium());
        t.setLetterSpacing(0.1f / 14f);
        t.setAllCaps(false);
        return t;
    }

    /** The kit's font at medium weight (500), else the phone's own. */
    private Typeface medium() {
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(face(false), 500, false);
        return face(true);
    }

    /** {@code layer} over {@code base} at {@code alpha} (a Material state layer). */
    private static int over(int base, int layer, float alpha) {
        int r = Math.round(Color.red(base) * (1 - alpha) + Color.red(layer) * alpha);
        int g = Math.round(Color.green(base) * (1 - alpha) + Color.green(layer) * alpha);
        int b = Math.round(Color.blue(base) * (1 - alpha) + Color.blue(layer) * alpha);
        return Color.argb(Color.alpha(base), r, g, b);
    }

    private View tab(String label, boolean active, Runnable select) {
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView l = text(label, 15, active ? pal.ink : pal.muted, active);
        l.setGravity(Gravity.CENTER);
        t.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        View bar = new View(activity);
        bar.setBackgroundColor(active ? pal.primary : Color.TRANSPARENT);
        t.addView(bar, new LinearLayout.LayoutParams(dp(32), dp(3)));
        t.setOnClickListener(v -> {
            if (busy || active) return;
            select.run();
            clearLines();
            render();
        });
        return t;
    }

    /** Dots, or the password itself when the player chose Show. */
    private void mask(EditText pw) {
        pw.setTransformationMethod(passwordShown
                ? android.text.method.HideReturnsTransformationMethod.getInstance()
                : android.text.method.PasswordTransformationMethod.getInstance());
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(activity);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * unit);
        e.setTextColor(pal.ink);
        e.setHintTextColor(pal.muted);
        e.setTypeface(face(false));
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setBackground(rounded(pal.field, pal.fieldLine, dp(8)));
        e.setEnabled(!busy);
        return e;
    }

    private void hideSystemBars() {
        Backdrop.hideSystemBars(dialog);
    }
}
