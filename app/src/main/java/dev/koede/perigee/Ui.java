package dev.koede.perigee;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** Shared colours, sizes and small view builders. Colours follow the wallpaper on Android 12 and up. */
final class Ui {
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Typeface display;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static int sys(Context c, int res, int fallback) {
        return Build.VERSION.SDK_INT >= 31 ? c.getColor(res) : fallback;
    }

    static int accent(Context c) { return sys(c, android.R.color.system_accent1_200, 0xFFB7C4FF); }
    static int onAccent(Context c) { return sys(c, android.R.color.system_accent1_800, 0xFF1B2D6B); }
    static int accentDeep(Context c) { return sys(c, android.R.color.system_accent1_700, 0xFF33458B); }
    static int warm(Context c) { return sys(c, android.R.color.system_accent3_200, 0xFFFFC46B); }
    static int panel(Context c) { return sys(c, android.R.color.system_neutral1_900, 0xFF1A1B21); }
    static int raised(Context c) { return sys(c, android.R.color.system_neutral2_800, 0xFF2D3039); }
    static int text(Context c) { return sys(c, android.R.color.system_neutral1_50, 0xFFF1F0F7); }
    static int dim(Context c) { return sys(c, android.R.color.system_neutral2_300, 0xFFABACB8); }

    static int alpha(int color, float a) {
        return Color.argb(Math.round(255 * a), Color.red(color), Color.green(color), Color.blue(color));
    }

    static Typeface display(Context c) {
        if (display == null) {
            try { display = c.getResources().getFont(R.font.bricolage); }
            catch (RuntimeException e) { display = Typeface.create("sans-serif-condensed", Typeface.BOLD); }
        }
        return display;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static Drawable press(Context c, int color, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(alpha(text(c), .18f)), color == 0 ? null : round(color, radiusPx), round(0xFFFFFFFF, radiusPx));
    }

    static TextView label(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView medium(TextView t) {
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static TextView button(Context c, CharSequence s, int bg, int fg, Runnable r) {
        TextView t = medium(label(c, s, 14, fg));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 44));
        t.setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8));
        t.setBackground(press(c, bg, dp(c, 22)));
        t.setOnClickListener(v -> r.run());
        return t;
    }

    static ImageView icon(Context c, int res, int color) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(color));
        i.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return i;
    }

    static ImageView iconButton(Context c, int res, int color, String description, Runnable r) {
        ImageView i = icon(c, res, color);
        i.setContentDescription(description);
        int p = dp(c, 12);
        i.setPadding(p, p, p, p);
        i.setBackground(press(c, 0, dp(c, 24)));
        i.setOnClickListener(v -> r.run());
        return i;
    }

    static void buzz(View v) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }
    static void tick(View v) { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }

    /** A superellipse, the shape every app icon is cut to. */
    static Path squircle(float size) {
        Path p = new Path();
        float r = size / 2f;
        double n = 2.0 / 4.6;
        for (int i = 0; i <= 90; i++) {
            double t = i * Math.PI * 2 / 90, cos = Math.cos(t), sin = Math.sin(t);
            float x = (float) (r + r * Math.signum(cos) * Math.pow(Math.abs(cos), n));
            float y = (float) (r + r * Math.signum(sin) * Math.pow(Math.abs(sin), n));
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        return p;
    }

    /** Quiet unless `adb shell setprop log.tag.Perigee DEBUG`. */
    static void log(String s) { if (android.util.Log.isLoggable("Perigee", android.util.Log.DEBUG)) android.util.Log.d("Perigee", s); }

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
