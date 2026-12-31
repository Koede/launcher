package dev.koede.perigee;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

/** Keeps the island on screen in other apps, and opens the shade from it. Reads nothing from the screen. */
public class OverlayService extends AccessibilityService implements IslandView.Host, ShadeView.Host {
    private static OverlayService it;
    private static boolean homeShowing;

    private WindowManager wm;
    private Frame frame;
    private IslandView island;
    private ShadeView shade;
    private WindowManager.LayoutParams at;
    private int top;
    private boolean statusHidden;

    static boolean running() { return it != null; }
    static boolean act(int action) { return it != null && it.performGlobalAction(action); }

    /** Home draws its own island, so this one steps aside while home is in front. */
    static void home(boolean showing) {
        homeShowing = showing;
        if (it != null) it.sync();
    }

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { sync(); }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefs = (p, k) -> {
        if (k != null && k.startsWith("island")) { hide(); sync(); }
    };

    @Override protected void onServiceConnected() {
        it = this;
        wm = getSystemService(WindowManager.class);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefs);
        sync();
    }

    @Override public boolean onUnbind(Intent i) {
        hide();
        dropShade();
        unregisterReceiver(screen);
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefs);
        it = null;
        return super.onUnbind(i);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public void onConfigurationChanged(Configuration c) { hide(); sync(); }

    private void sync() {
        boolean locked = getSystemService(KeyguardManager.class).isKeyguardLocked();
        boolean flat = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (Prefs.island(this) && !homeShowing && !locked && !flat) show(); else hide();
        if (locked) dropShade();
    }

    private WindowManager.LayoutParams params(int w, int h, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return p;
    }

    private void show() {
        if (frame != null) return;
        frame = new Frame(this);
        island = new IslandView(this, this);
        frame.addView(island, new FrameLayout.LayoutParams(-1, -1));
        at = params(Ui.dp(this, Prefs.islandWidth(this) + 12), Ui.dp(this, 48),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        at.setTitle("Perigee island");
        Geometry g = Geometry.of(this);
        top = g.pillTop;
        at.y = top;
        island.setPill(g.pillHeight, g.width);
        wm.addView(frame, at);
    }

    private void hide() {
        if (frame == null) return;
        wm.removeView(frame);
        frame = null;
        island = null;
    }

    @Override public void room(int w, int h) {
        if (frame == null || at == null || at.width == w && at.height == h) return;
        at.width = w;
        at.height = h;
        if (frame.isAttachedToWindow()) wm.updateViewLayout(frame, at);
    }

    @Override public void openShade() {
        if (shade != null) return;
        shade = new ShadeView(this, this);
        Geometry g = Geometry.of(this);
        shade.insets(g.pillTop + g.pillHeight, g.bottom);
        WindowManager.LayoutParams p = params(-1, -1, 0);
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        p.setTitle("Perigee shade");
        if (android.os.Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled()) {
            p.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            p.setBlurBehindRadius(Ui.dp(this, 24));
        }
        wm.addView(shade, p);
        ShadeView s = shade;
        s.post(() -> s.open(true));
    }

    private void dropShade() {
        if (shade == null) return;
        wm.removeView(shade);
        shade = null;
    }

    @Override public void shadeMoved(float p) { }
    @Override public void shadeClosed() { Ui.MAIN.post(this::dropShade); }

    private final class Frame extends FrameLayout {
        Frame(Context c) { super(c); }

        @Override public WindowInsets onApplyWindowInsets(WindowInsets i) {
            // full-screen apps hide the status bar; get out of their way too
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                statusHidden = !i.isVisible(WindowInsets.Type.statusBars());
                if (island != null) island.setVisibility(statusHidden ? INVISIBLE : VISIBLE);
            }
            return i;
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { if (island != null) island.collapse(); return true; }
            return super.dispatchTouchEvent(e);
        }
    }
}
