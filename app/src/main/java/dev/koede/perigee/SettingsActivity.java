package dev.koede.perigee;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.IntFunction;

public class SettingsActivity extends Activity {
    private LinearLayout col;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.panel(this));
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(s.left, s.top, s.right, s.bottom);
            } else v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom());
            return i;
        });
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(28), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override protected void onResume() { super.onResume(); fill(); }

    private int dp(float v) { return Ui.dp(this, v); }

    private void fill() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        TextView t = Ui.label(this, "Perigee", 40, Ui.text(this));
        t.setTypeface(Ui.display(this));
        col.addView(t);

        head("Setup");
        step("Use as home screen", "Perigee opens when you press Home", Setup.isHome(this), () -> {
            try { startActivityForResult(Setup.home(this), 1); } catch (RuntimeException e) { open(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        });
        step("Notification access", "Fills the pull-down shade, icon badges, music, calls and timers", Hub.allowed(this), () -> open(Setup.notificationAccess(this)));
        step("Island in every app", "Turn on “Perigee island” under Accessibility. Also makes double-tap lock the phone", Setup.overlayOn(this), () -> open(Setup.overlay()));
        step("Brightness and rotation", "Lets the shade change them", Settings.System.canWrite(this), () -> open(Setup.writeSettings(this)));
        if (!Hub.allowed(this) || !Setup.overlayOn(this)) {
            TextView n = Ui.label(this, "If Android says a setting is restricted: open Perigee's app info, tap the three dots at the top right, choose “Allow restricted settings”, then try again.", 14, Ui.dim(this));
            n.setLineSpacing(dp(3), 1);
            n.setPadding(0, dp(10), 0, dp(6));
            col.addView(n);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.topMargin = dp(4);
            col.addView(Ui.button(this, "Open app info", Ui.raised(this), Ui.text(this), () -> open(Setup.appInfo(this))), p);
        }

        head("Home screen");
        slide("Columns", "cols", 5, 4, 7, String::valueOf);
        slide("Rows", "rows", 6, 5, 9, String::valueOf);
        slide("Icon size", "icon", 56, 44, 72, n -> n + " dp");
        slide("Darken wallpaper", "dim", 10, 0, 70, n -> n + "%");
        toggle("App names", null, "labels", true);
        toggle("Icons in wallpaper colours", null, "tinted", false);

        head("Island");
        toggle("Show the island", null, "island", true);
        toggle("Show new messages in the island", null, "peek", true);
        slide("Width", "islandWidth", 104, 84, 170, n -> n + " dp");
        slide("Nudge up or down", "islandOffset", 0, -10, 24, n -> (n > 0 ? "+" : "") + n + " dp");

        java.util.Set<String> hidden = Prefs.hidden(this);
        if (!hidden.isEmpty()) {
            head("Hidden apps");
            for (String k : hidden) {
                AppRepo.App a = AppRepo.get(this).apps.get(k);
                if (a == null) continue;
                LinearLayout r = row(() -> { Prefs.hide(this, k, false); fill(); });
                ImageView i = new ImageView(this);
                i.setImageDrawable(new BitmapDrawable(getResources(), a.icon));
                r.addView(i, 0, new LinearLayout.LayoutParams(dp(36), dp(36)));
                words(r, a.label, null).setPadding(dp(14), 0, dp(12), 0);
                r.addView(Ui.medium(Ui.label(this, "Show on home", 14, Ui.accent(this))));
            }
        }
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void open(Intent i) {
        try { startActivity(i); }
        catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }

    private void head(String s) {
        TextView t = Ui.label(this, s, 22, Ui.accent(this));
        t.setTypeface(Ui.display(this));
        t.setPadding(0, dp(34), 0, dp(8));
        col.addView(t);
    }

    private LinearLayout row(Runnable r) {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setMinimumHeight(dp(60));
        v.setPadding(0, dp(8), 0, dp(8));
        if (r != null) { v.setBackground(Ui.press(this, 0, dp(12))); v.setOnClickListener(x -> r.run()); }
        col.addView(v);
        return v;
    }

    private LinearLayout words(LinearLayout row, String title, String sub) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(0, 0, dp(14), 0);
        t.addView(Ui.label(this, title, 17, Ui.text(this)));
        if (sub != null) {
            TextView s = Ui.label(this, sub, 14, Ui.dim(this));
            s.setLineSpacing(dp(2), 1);
            s.setPadding(0, dp(4), 0, 0);
            t.addView(s);
        }
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }

    private void step(String title, String sub, boolean done, Runnable r) {
        LinearLayout v = row(r);
        words(v, title, sub);
        if (done) {
            ImageView i = Ui.icon(this, R.drawable.ic_check, Ui.accent(this));
            i.setContentDescription("Done");
            v.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        } else v.addView(Ui.button(this, "Turn on", Ui.accent(this), Ui.onAccent(this), r));
    }

    private void toggle(String title, String sub, String key, boolean def) {
        Switch s = new Switch(this);
        s.setChecked(Prefs.of(this).getBoolean(key, def));
        s.setContentDescription(title);
        s.setOnCheckedChangeListener((x, on) -> Prefs.of(this).edit().putBoolean(key, on).apply());
        words(row(s::toggle), title, sub);
        ((LinearLayout) col.getChildAt(col.getChildCount() - 1)).addView(s);
    }

    private void slide(String title, String key, int def, int min, int max, IntFunction<String> show) {
        int now = Prefs.of(this).getInt(key, def);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(0, dp(12), 0, dp(6));
        LinearLayout top = new LinearLayout(this);
        top.addView(Ui.label(this, title, 17, Ui.text(this)), new LinearLayout.LayoutParams(0, -2, 1));
        TextView n = Ui.label(this, show.apply(now), 16, Ui.dim(this));
        top.addView(n);
        v.addView(top);
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(now);
        s.setContentDescription(title);
        s.setPadding(dp(8), dp(12), dp(8), dp(12));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { n.setText(show.apply(p)); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { Prefs.of(SettingsActivity.this).edit().putInt(key, b.getProgress()).apply(); }
        });
        v.addView(s);
        col.addView(v);
    }
}
