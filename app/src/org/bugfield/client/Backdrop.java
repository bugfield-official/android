package org.bugfield.client;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** The full-screen window behind the app's own screens: the Bugfield art, dimmed, with the
 *  logo top right. The start cover and the login card both draw it, so one shows the other
 *  without a change of background. */
final class Backdrop {
    private Backdrop() {}

    /** How much the art is dimmed, light and dark. */
    static int scrim(boolean dark) {
        return dark ? 0x66000000 : 0x33000000;
    }

    /** A full-screen window over the game; Back sends the app to the background. */
    static Dialog window(Activity activity) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
        Window win = dialog.getWindow();
        if (win != null) {
            // The game's activity draws without the GPU; this window has its own, or it stutters.
            win.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
            // Draws into the camera cutout too, as the game does.
            WindowManager.LayoutParams attrs = win.getAttributes();
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            win.setAttributes(attrs);
            win.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }
        dialog.setCancelable(false);
        dialog.setOnKeyListener((d, code, e) -> {
            if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                activity.moveTaskToBack(true);
                return true;
            }
            return code == KeyEvent.KEYCODE_BACK;
        });
        return dialog;
    }

    /** The art (cover crop), the scrim and the logo; {@code unit} scales sizes as the card does. */
    static FrameLayout view(Activity activity, Kit kit, boolean dark, float unit) {
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);
        if (kit.home != null) {
            ImageView art = new ImageView(activity);
            art.setImageBitmap(kit.home);
            art.setScaleType(ImageView.ScaleType.MATRIX);
            art.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                float[] c = Scale.cover(kit.home.getWidth(), kit.home.getHeight(), r - l, b - t);
                if (c == null) return;
                Matrix m = new Matrix();
                m.setScale(c[0], c[0]);
                m.postTranslate(c[1], c[2]);
                art.setImageMatrix(m);
            });
            root.addView(art, match());
        }
        View scrim = new View(activity);
        scrim.setBackgroundColor(scrim(dark));
        root.addView(scrim, match());
        if (kit.logo != null) {
            ImageView logo = new ImageView(activity);
            logo.setImageBitmap(kit.logo);
            logo.setAdjustViewBounds(true);
            logo.setContentDescription("Bugfield");
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(activity, 104, unit), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
            lp.setMargins(0, dp(activity, 14, unit), dp(activity, 22, unit), 0);
            root.addView(logo, lp);
        }
        return root;
    }

    /** Hides the status and navigation bars (a swipe shows them for a moment), as the game does. */
    static void hideSystemBars(Dialog dialog) {
        Window w = dialog.getWindow();
        if (w == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    static int dp(Activity activity, float v, float unit) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * unit, activity.getResources().getDisplayMetrics()));
    }

    static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
