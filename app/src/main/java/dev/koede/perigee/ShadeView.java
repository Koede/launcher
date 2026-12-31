package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.RemoteInput;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The pull-down panel: quick controls on top, notifications underneath. */
@SuppressLint("ViewConstructor")
final class ShadeView extends FrameLayout {
    interface Host {
        /** 0 is closed, 1 is fully open. */
        void shadeMoved(float progress);
        void shadeClosed();
    }

    private final Host host;
    private final Hub hub;
    private final Spring pull;
    private final FrameLayout sheet;
    private final Scroll scroll;
    private final LinearLayout col, notifs;
    private final FrameLayout mediaBox;
    private final TextView time, date;
    private final LinearLayout toggles;
    private final LinearLayout footer;
    private Bar light, sound;
    private String mediaShape = "", notifShape = "";
    private final Set<String> spread = new HashSet<>();
    private boolean replying;
    private int insetTop, insetBottom;
    private final Runnable changed = () -> { if (progress() > 0) bind(); };
    private final CameraManager camera;
    private String torchId;
    private boolean torch;

    ShadeView(Context c, Host host) {
        super(c);
        this.host = host;
        hub = Hub.get(c);
        camera = c.getSystemService(CameraManager.class);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDefaultFocusHighlightEnabled(false);
        sheet = new FrameLayout(c);
        addView(sheet, new LayoutParams(-1, -1));
        scroll = new Scroll(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        sheet.addView(scroll, new LayoutParams(-1, -1));
        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col, new LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.BOTTOM);
        head.setBaselineAligned(false);
        time = Ui.label(c, "", 52, Ui.text(c));
        time.setTypeface(Ui.display(c));
        time.setFontFeatureSettings("tnum");
        time.setIncludeFontPadding(true);
        time.setFallbackLineSpacing(true);
        head.addView(time);
        date = Ui.label(c, "", 15, Ui.dim(c));
        date.setPadding(dp(12), 0, 0, dp(10));
        date.setLineSpacing(dp(2), 1);
        head.addView(date, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.iconButton(c, R.drawable.ic_settings, Ui.text(c), "Phone settings", () -> go(new Intent(Settings.ACTION_SETTINGS))), new LinearLayout.LayoutParams(dp(48), dp(48)));
        col.addView(head);

        toggles = new LinearLayout(c);
        toggles.setOrientation(LinearLayout.VERTICAL);
        gap(col, toggles, 14);
        light = new Bar(c, R.drawable.ic_sun, "Brightness", v -> setBrightness(v));
        gap(col, light, 10);
        sound = new Bar(c, R.drawable.ic_volume_2, "Media volume", v -> {
            AudioManager a = getContext().getSystemService(AudioManager.class);
            a.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
        });
        gap(col, sound, 8);
        mediaBox = new FrameLayout(c);
        gap(col, mediaBox, 12);
        notifs = new LinearLayout(c);
        notifs.setOrientation(LinearLayout.VERTICAL);
        gap(col, notifs, 14);
        footer = new LinearLayout(c);
        footer.setGravity(Gravity.CENTER);
        gap(col, footer, 12);

        pull = new Spring(0, 300, .92f, .002f, this::moved);
        setVisibility(INVISIBLE);
        moved(0);
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }

    private void gap(LinearLayout into, View v, float top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        into.addView(v, p);
    }

    void insets(int top, int bottom) {
        insetTop = top;
        insetBottom = bottom;
        col.setPadding(dp(18), top + dp(14), dp(18), bottom + dp(40));
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets i) {
        if (Build.VERSION.SDK_INT >= 30) {
            int ime = i.getInsets(WindowInsets.Type.ime()).bottom;
            scroll.setPadding(0, 0, 0, ime);
        }
        return super.onApplyWindowInsets(i);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        hub.watch(changed, null);
        try {
            for (String id : camera.getCameraIdList())
                if (Boolean.TRUE.equals(camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { torchId = id; break; }
            camera.registerTorchCallback(torchWatch, Ui.MAIN);
        } catch (CameraAccessException | RuntimeException ignored) { }
    }

    @Override protected void onDetachedFromWindow() {
        hub.unwatch(changed, null);
        camera.unregisterTorchCallback(torchWatch);
        super.onDetachedFromWindow();
    }

    private final CameraManager.TorchCallback torchWatch = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (id.equals(torchId)) { torch = on; changed.run(); }
        }
    };

    // ---- opening and closing ----

    float progress() { return pull.value; }
    boolean open() { return pull.target > 0 || pull.value > .01f; }

    private void moved(float p) {
        p = Math.max(0, p);
        boolean show = p > .001f;
        if (show && getVisibility() != VISIBLE) { setVisibility(VISIBLE); mediaShape = notifShape = ""; bind(); }
        if (!show && getVisibility() == VISIBLE) setVisibility(INVISIBLE);
        float q = Math.min(1, p);
        setBackgroundColor(Ui.alpha(Ui.panel(getContext()), .88f * q));
        // contents slide a little further than the finger and fade in over the first half
        sheet.setTranslationY((q - 1) * dp(150) + Math.max(0, p - 1) * dp(120));
        sheet.setAlpha(Ui.clamp((q - .12f) / .5f, 0, 1));
        host.shadeMoved(q);
    }

    void drag(float dy) {
        float full = Math.max(1, getResources().getDisplayMetrics().heightPixels * .42f);
        float p = dy / full;
        pull.set(p > 1 ? 1 + (p - 1) * .18f : p);
    }

    void settle(float velocityY) {
        float full = Math.max(1, getResources().getDisplayMetrics().heightPixels * .42f);
        boolean go = Math.abs(velocityY) > dp(300) ? velocityY > 0 : pull.value > .4f;
        if (go) openNow(velocityY / full); else close(velocityY / full);
    }

    void open(boolean animate) { if (animate) openNow(0); else pull.set(1); }

    private void openNow(float v) {
        pull.to(1, v, null);
        requestFocus();
    }

    void close() { close(0); }

    private void close(float v) {
        if (replying) hideKeyboard();
        pull.to(0, v, () -> {
            scroll.scrollTo(0, 0);
            spread.clear();
            host.shadeClosed();
        });
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) close();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Hands an upward drag to the shade once the list cannot scroll any further. */
    private final class Scroll extends ScrollView {
        private float y0, x0;
        private boolean closing;
        private VelocityTracker vt;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();

        Scroll(Context c) { super(c); }

        private boolean want(MotionEvent e) {
            float dy = e.getRawY() - y0;
            return dy < -slop * 1.4f && -dy > Math.abs(e.getRawX() - x0) * 1.3f && !canScrollVertically(1);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) start(e);
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && want(e)) { y0 = e.getRawY(); closing = true; return true; }
            return super.onInterceptTouchEvent(e);
        }

        private void start(MotionEvent e) {
            y0 = e.getRawY();
            x0 = e.getRawX();
            closing = false;
            if (vt != null) vt.recycle();
            vt = VelocityTracker.obtain();
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) start(e);
            if (vt == null) vt = VelocityTracker.obtain();
            MotionEvent raw = MotionEvent.obtain(e);
            raw.setLocation(e.getRawX(), e.getRawY());
            vt.addMovement(raw);
            raw.recycle();
            if (!closing && a == MotionEvent.ACTION_MOVE && want(e)) { closing = true; y0 = e.getRawY(); }
            if (closing) {
                float dy = Math.min(0, e.getRawY() - y0);
                if (a == MotionEvent.ACTION_MOVE) pull.set(Math.max(0, 1 + dy / (getHeight() * .55f)));
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getYVelocity();
                    if (v < -dp(250) || pull.value < .72f) close(Math.min(0, v) / Math.max(1, getHeight())); else pull.to(1, 0, null);
                }
                return true;
            }
            if (a == MotionEvent.ACTION_UP && Math.abs(e.getRawY() - y0) < slop && Math.abs(e.getRawX() - x0) < slop) close();
            return super.onTouchEvent(e);
        }
    }

    // ---- contents ----

    private void bind() {
        Context c = getContext();
        Date now = new Date();
        time.setText(DateFormat.format(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", now));
        date.setText(DateFormat.format(DateFormat.getBestDateTimePattern(getResources().getConfiguration().getLocales().get(0), "EEEEMMMMd"), now)
                + (hub.battery < 0 ? "" : "\nBattery " + hub.battery + "%" + (hub.charging ? ", charging" : "")));
        bindToggles();
        light.show(brightness());
        AudioManager a = c.getSystemService(AudioManager.class);
        sound.show((float) a.getStreamVolume(AudioManager.STREAM_MUSIC) / Math.max(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
        String m = hub.media == null ? "" : hub.media.shape();
        if (!m.equals(mediaShape) || mediaBox.getChildCount() == 0 && hub.media != null) { mediaShape = m; bindMedia(); }
        if (!replying) bindNotifs();
    }

    private void go(Intent i) {
        try { getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); close(); }
        catch (ActivityNotFoundException | SecurityException e) { android.widget.Toast.makeText(getContext(), "This phone has no screen for that", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    private void bindToggles() {
        Context c = getContext();
        toggles.removeAllViews();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        boolean wifi = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI), cell = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        boolean blue = false;
        try { blue = bm != null && bm.getAdapter() != null && bm.getAdapter().isEnabled(); } catch (SecurityException ignored) { }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        boolean dnd = nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
        AudioManager am = c.getSystemService(AudioManager.class);
        int ring = am.getRingerMode();
        boolean spin = Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;

        LinearLayout r1 = row(), r2 = row();
        chip(r1, R.drawable.ic_wifi, "Internet", wifi ? "Wi-Fi" : cell ? "Mobile" : "Off", wifi || cell, () -> go(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)));
        chip(r1, R.drawable.ic_bluetooth, "Bluetooth", blue ? "On" : "Off", blue, () -> go(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        chip(r1, R.drawable.ic_flashlight, "Flashlight", torchId == null ? "None" : torch ? "On" : "Off", torch, () -> {
            try { if (torchId != null) camera.setTorchMode(torchId, !torch); } catch (CameraAccessException | RuntimeException ignored) { }
        });
        chip(r2, R.drawable.ic_moon, "Quiet", dnd ? "On" : "Off", dnd, () -> {
            if (!nm.isNotificationPolicyAccessGranted()) { go(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return; }
            nm.setInterruptionFilter(dnd ? NotificationManager.INTERRUPTION_FILTER_ALL : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            postDelayed(changed, 200);
        });
        chip(r2, ring == 0 ? R.drawable.ic_volume_x : ring == 1 ? R.drawable.ic_vibrate : R.drawable.ic_bell, "Ringer", ring == 0 ? "Silent" : ring == 1 ? "Vibrate" : "Ring", ring == 2, () -> {
            int next = ring == 2 ? 1 : ring == 1 && nm.isNotificationPolicyAccessGranted() ? 0 : 2;
            try { am.setRingerMode(next); } catch (SecurityException e) { am.setRingerMode(2); }
            postDelayed(changed, 100);
        });
        chip(r2, R.drawable.ic_rotate_cw, "Rotate", spin ? "Auto" : "Locked", spin, () -> {
            if (!canWrite()) return;
            Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, spin ? 0 : 1);
            postDelayed(changed, 60);
        });
        toggles.addView(r1);
        gap(toggles, r2, 8);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(getContext());
        r.setBaselineAligned(false);
        return r;
    }

    private void chip(LinearLayout into, int icon, String name, String state, boolean on, Runnable r) {
        Context c = getContext();
        int fg = on ? Ui.onAccent(c) : Ui.text(c);
        LinearLayout v = new LinearLayout(c);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(12), 0, dp(6), 0);
        v.setBackground(Ui.press(c, on ? Ui.accent(c) : Ui.raised(c), dp(on ? 18 : 30)));
        v.addView(Ui.icon(c, icon, fg), new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(8), 0, 0, 0);
        TextView a = Ui.medium(Ui.label(c, name, 13, fg)), b = Ui.label(c, state, 12, on ? fg : Ui.dim(c));
        a.setSingleLine();
        b.setSingleLine();
        b.setPadding(0, dp(2), 0, 0);
        t.addView(a);
        t.addView(b);
        v.addView(t);
        v.setContentDescription(name + ", " + state);
        v.setOnClickListener(x -> { Ui.tick(x); r.run(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(58), 1);
        if (into.getChildCount() > 0) p.leftMargin = dp(8);
        into.addView(v, p);
    }

    private boolean canWrite() {
        if (Settings.System.canWrite(getContext())) return true;
        go(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getContext().getPackageName())));
        return false;
    }

    private float brightness() {
        int v = Settings.System.getInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        return (float) Math.sqrt(Ui.clamp(v / 255f, 0, 1));
    }

    private void setBrightness(float v) {
        if (!canWrite()) return;
        Settings.System.putInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
        Settings.System.putInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.round(v * v * 255)));
    }

    private void bindMedia() {
        Context c = getContext();
        mediaBox.removeAllViews();
        Live l = hub.media;
        if (l == null) return;
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(14), dp(14), dp(14), dp(4));
        v.setBackground(Ui.press(c, Ui.raised(c), dp(24)));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView art = new ImageView(c);
        art.setImageDrawable(l.icon);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(Ui.round(Ui.panel(c), dp(12)));
        art.setClipToOutline(true);
        top.addView(art, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), 0, 0, 0);
        t.addView(one(Ui.medium(Ui.label(c, l.title, 16, Ui.text(c)))));
        TextView s = one(Ui.label(c, l.text, 14, Ui.dim(c)));
        s.setPadding(0, dp(3), 0, 0);
        t.addView(s);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        v.addView(top);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(24));
        p.topMargin = dp(6);
        v.addView(IslandView.mediaBar(c, l), p);
        v.addView(IslandView.mediaButtons(c, l, Ui.text(c)));
        v.setOnClickListener(x -> { if (hub.send(l.open, null)) close(); });
        mediaBox.addView(v);
    }

    private static TextView one(TextView t) {
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private void bindNotifs() {
        Context c = getContext();
        boolean access = Hub.allowed(c);
        StringBuilder sig = new StringBuilder().append(access);
        for (StatusBarNotification s : hub.notifs) sig.append('|').append(s.getKey()).append(s.getPostTime());
        for (String s : spread) sig.append(s);
        sig.append(System.currentTimeMillis() / 60000);
        if (sig.toString().equals(notifShape)) return;
        notifShape = sig.toString();
        notifs.removeAllViews();
        footer.removeAllViews();
        if (!access) {
            LinearLayout v = new LinearLayout(c);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setPadding(dp(18), dp(18), dp(18), dp(18));
            v.setBackground(Ui.round(Ui.raised(c), dp(24)));
            v.addView(Ui.medium(Ui.label(c, "Show your notifications here", 16, Ui.text(c))));
            TextView t = Ui.label(c, "Android asks you to allow this once. It also lets the island show music, calls and timers.", 14, Ui.dim(c));
            t.setLineSpacing(dp(2), 1);
            t.setPadding(0, dp(6), 0, dp(14));
            v.addView(t);
            v.addView(Ui.button(c, "Allow notification access", Ui.accent(c), Ui.onAccent(c), () -> go(Setup.notificationAccess(c))));
            notifs.addView(v);
            return;
        }
        Map<String, List<StatusBarNotification>> groups = new LinkedHashMap<>();
        boolean clearable = false;
        for (StatusBarNotification s : hub.notifs) {
            if (s.getNotification().extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            groups.computeIfAbsent(s.getPackageName(), k -> new ArrayList<>()).add(s);
            clearable |= s.isClearable();
        }
        for (Map.Entry<String, List<StatusBarNotification>> g : groups.entrySet()) {
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(Ui.raised(c), dp(24)));
            box.setClipToOutline(true);
            List<StatusBarNotification> l = g.getValue();
            int show = spread.contains(g.getKey()) ? l.size() : Math.min(l.size(), 2);
            for (int i = 0; i < show; i++) box.addView(note(l.get(i), i == 0));
            if (show < l.size()) {
                TextView more = Ui.medium(Ui.label(c, "Show " + (l.size() - show) + " more", 13, Ui.accent(c)));
                more.setPadding(dp(66), dp(4), dp(16), dp(16));
                more.setOnClickListener(v -> { spread.add(g.getKey()); bindNotifs(); });
                box.addView(more);
            }
            gap(notifs, box, notifs.getChildCount() == 0 ? 0 : 8);
        }
        if (groups.isEmpty()) {
            TextView t = Ui.label(c, "No notifications", 15, Ui.dim(c));
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(28), 0, dp(20));
            notifs.addView(t);
        }
        if (clearable) footer.addView(Ui.button(c, "Clear all", Ui.raised(c), Ui.text(c), () -> { Ui.tick(this); hub.cancelAll(); }));
        if (OverlayService.running()) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            if (clearable) p.leftMargin = dp(8);
            footer.addView(Ui.button(c, "Android's panel", Ui.raised(c), Ui.text(c), () -> { close(); OverlayService.act(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); }), p);
        }
    }

    private View note(StatusBarNotification s, boolean first) {
        Context c = getContext();
        Notification n = s.getNotification();
        LinearLayout v = new LinearLayout(c);
        v.setPadding(dp(14), dp(first ? 14 : 8), dp(14), dp(14));
        v.setBackground(Ui.press(c, Ui.raised(c), 0));
        ImageView pic = new ImageView(c);
        pic.setImageDrawable(hub.picture(s));
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (n.getLargeIcon() != null) {
            pic.setBackground(Ui.round(Ui.panel(c), dp(20)));
            pic.setClipToOutline(true);
        }
        v.addView(pic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, 0, 0);
        long age = System.currentTimeMillis() - s.getPostTime();
        CharSequence when = age < 60_000 ? "now" : DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL);
        t.addView(one(Ui.label(c, hub.appName(s.getPackageName()) + ", " + when, 12, Ui.dim(c))));
        String title = Hub.str(n.extras, Notification.EXTRA_TITLE), text = Hub.str(n.extras, Notification.EXTRA_TEXT), big = Hub.str(n.extras, Notification.EXTRA_BIG_TEXT);
        if (!title.isEmpty()) {
            TextView a = one(Ui.medium(Ui.label(c, title, 15, Ui.text(c))));
            a.setPadding(0, dp(3), 0, 0);
            t.addView(a);
        }
        String body = big.length() > text.length() ? big : text;
        if (!body.isEmpty()) {
            TextView b = Ui.label(c, body, 14, Ui.text(c));
            b.setAlpha(.82f);
            b.setLineSpacing(dp(1), 1);
            b.setMaxLines(spread.contains(s.getPackageName()) ? 12 : 3);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(0, dp(3), 0, 0);
            t.addView(b);
        }
        if (n.actions != null && n.actions.length > 0) {
            LinearLayout acts = new LinearLayout(c);
            for (int i = 0; i < Math.min(3, n.actions.length); i++) {
                Notification.Action a = n.actions[i];
                if (TextUtils.isEmpty(a.title)) continue;
                TextView b = one(Ui.medium(Ui.label(c, a.title, 14, Ui.accent(c))));
                b.setPadding(0, dp(12), dp(22), dp(2));
                b.setOnClickListener(x -> {
                    RemoteInput[] in = a.getRemoteInputs();
                    if (in != null && in.length > 0) reply(t, acts, a, in);
                    else { hub.send(a.actionIntent, null); if (a.actionIntent != null && Build.VERSION.SDK_INT >= 31 && a.actionIntent.isActivity()) close(); }
                });
                acts.addView(b);
            }
            t.addView(acts);
        }
        v.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        v.setOnClickListener(x -> {
            if (!hub.send(n.contentIntent, null)) return;
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) hub.cancel(s.getKey());
            close();
        });
        v.setOnLongClickListener(x -> {
            Ui.buzz(x);
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, s.getPackageName());
            go(i);
            return true;
        });
        Swipe w = new Swipe(c, s.isClearable(), () -> hub.cancel(s.getKey()));
        w.addView(v);
        return w;
    }

    private void reply(LinearLayout into, View acts, Notification.Action a, RemoteInput[] in) {
        Context c = getContext();
        replying = true;
        acts.setVisibility(GONE);
        EditText e = new EditText(c);
        e.setHint(in[0].getLabel() == null ? "Reply" : in[0].getLabel());
        e.setTextColor(Ui.text(c));
        e.setHintTextColor(Ui.dim(c));
        e.setTextSize(15);
        e.setSingleLine();
        e.setImeOptions(EditorInfo.IME_ACTION_SEND);
        e.setBackground(Ui.round(Ui.panel(c), dp(20)));
        e.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(10);
        into.addView(e, p);
        e.setOnEditorActionListener((x, id, ev) -> {
            if (e.getText().length() == 0) return true;
            Bundle b = new Bundle();
            b.putCharSequence(in[0].getResultKey(), e.getText());
            Intent fill = new Intent();
            RemoteInput.addResultsToIntent(in, fill, b);
            hub.send(a.actionIntent, fill);
            hideKeyboard();
            return true;
        });
        e.setOnFocusChangeListener((x, has) -> { if (!has && replying) { replying = false; notifShape = ""; post(changed); } });
        e.requestFocus();
        e.postDelayed(() -> c.getSystemService(InputMethodManager.class).showSoftInput(e, 0), 80);
    }

    private void hideKeyboard() {
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        replying = false;
        notifShape = "";
        requestFocus();
        post(changed);
    }

    /** Slides a notification sideways to clear it. */
    private final class Swipe extends FrameLayout {
        private final boolean can;
        private final Runnable gone;
        private float x0, y0;
        private boolean on;
        private VelocityTracker vt;

        Swipe(Context c, boolean can, Runnable gone) { super(c); this.can = can; this.gone = gone; }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x0 = e.getRawX();
                y0 = e.getRawY();
                on = false;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(e.getRawX() - x0);
                if (dx > ViewConfiguration.get(getContext()).getScaledTouchSlop() && dx > Math.abs(e.getRawY() - y0) * 1.4f) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    x0 = e.getRawX();
                    return on = true;
                }
            }
            return false;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!on || getChildCount() == 0) return false;
            View v = getChildAt(0);
            MotionEvent raw = MotionEvent.obtain(e);
            raw.setLocation(e.getRawX(), 0);
            vt.addMovement(raw);
            raw.recycle();
            float dx = e.getRawX() - x0;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                v.setTranslationX(can ? dx : dx * .2f);
                v.setAlpha(can ? 1 - Math.min(1, Math.abs(dx) / getWidth()) : 1);
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                vt.computeCurrentVelocity(1000);
                boolean go = can && e.getActionMasked() == MotionEvent.ACTION_UP && (Math.abs(dx) > getWidth() * .38f || Math.abs(vt.getXVelocity()) > dp(700) && Math.signum(vt.getXVelocity()) == Math.signum(dx));
                if (go) v.animate().translationX(Math.signum(dx) * getWidth()).alpha(0).setDuration(140).withEndAction(gone);
                else v.animate().translationX(0).alpha(1).setDuration(180);
            }
            return true;
        }
    }

    /** A thick slider with its icon inside. */
    @SuppressLint("ViewConstructor")
    private final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final Drawable icon;
        private final java.util.function.Consumer<Float> set;
        private float v, x0, v0;
        private boolean held;

        Bar(Context c, int icon, String name, java.util.function.Consumer<Float> set) {
            super(c);
            this.icon = c.getDrawable(icon).mutate();
            this.set = set;
            setContentDescription(name);
        }

        void show(float n) { if (!held && n != v) { v = n; invalidate(); } }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), dp(48)); }

        @Override protected void onDraw(Canvas k) {
            Context c = getContext();
            float w = getWidth(), h = getHeight(), r = h / 2;
            clip.rewind();
            clip.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
            k.save();
            k.clipPath(clip);
            p.setColor(Ui.raised(c));
            k.drawRect(0, 0, w, h, p);
            p.setColor(Ui.accent(c));
            float edge = v * w;
            k.drawRoundRect(-r, 0, edge, h, dp(12), dp(12), p);
            k.restore();
            int s = dp(20), x = dp(16), y = (int) (h - s) / 2;
            icon.setBounds(x, y, x + s, y + s);
            icon.setTint(edge > x + s ? Ui.onAccent(c) : Ui.text(c));
            icon.draw(k);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getX();
                    v0 = v;
                    held = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!held && Math.abs(e.getX() - x0) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) return true;
                    if (!held) { held = true; x0 = e.getX(); getParent().requestDisallowInterceptTouchEvent(true); }
                    put(v0 + (e.getX() - x0) / getWidth());
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!held) put(e.getX() / getWidth());
                    held = false;
                    return true;
            }
            held = false;
            return true;
        }

        private void put(float n) {
            n = Ui.clamp(n, 0, 1);
            if (n == v) return;
            v = n;
            invalidate();
            set.accept(v);
        }
    }
}
