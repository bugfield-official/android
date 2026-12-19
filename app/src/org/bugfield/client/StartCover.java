package org.bugfield.client;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Shown from the app's first frame until the login card is up: the card's backdrop with
 *  "Starting…", in place of the black screen while the game loads its resources. */
public final class StartCover {
    private final Dialog dialog;

    public StartCover(Activity activity, Kit kit) {
        int night = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = night == Configuration.UI_MODE_NIGHT_YES;
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        float unit = Scale.unit(Math.min(metrics.widthPixels, metrics.heightPixels) / metrics.density);

        dialog = Backdrop.window(activity);
        FrameLayout root = Backdrop.view(activity, kit, dark, unit);
        TextView note = new TextView(activity);
        note.setText(Texts.starting());
        note.setTextColor(0xE6FFFFFF);
        if (kit.regular != null) note.setTypeface(kit.regular);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13 * unit);
        note.setShadowLayer(Backdrop.dp(activity, 4, unit), 0, 0, 0x99000000);
        // Still text, no animation: redrawing this window every frame slowed the game's own start
        // (a spinner made it 22 s instead of 11 s), since the game's loading works per frame.
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(0, 0, 0, Backdrop.dp(activity, 18, unit));
        root.addView(note, lp);
        dialog.setContentView(root);
        if (dialog.getWindow() != null && android.os.Build.VERSION.SDK_INT >= 30) dialog.getWindow().setDecorFitsSystemWindows(false);
        android.view.Window win = dialog.getWindow();
        if (win != null) {
            // No fade in: it takes over from Android's own start screen.
            win.setWindowAnimations(0);
            // Only shown: the game's engine starts only while its own window has the focus.
            win.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        }
    }

    public void show() {
        dialog.show();
        Backdrop.hideSystemBars(dialog);
    }

    public void dismiss() {
        if (dialog.isShowing()) dialog.dismiss();
    }
}
