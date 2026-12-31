package dev.koede.perigee;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Collects notifications, media and power state for the shade and the island. Main thread only. */
final class Hub {
    interface Flasher { void flash(Live l); }

    private static Hub it;
    final Context c;
    NotifService service;
    /** Newest first, group summaries left out. */
    List<StatusBarNotification> notifs = new ArrayList<>();
    final Map<String, Integer> counts = new HashMap<>();
    List<Live> lives = new ArrayList<>();
    Live media;
    int battery = -1;
    boolean charging;
    private MediaController controller;
    private long pausedAt;
    private final List<Runnable> watchers = new ArrayList<>();
    private final List<Flasher> flashers = new ArrayList<>();
    private final Set<String> dismissedLives = new HashSet<>();
    private boolean queued;
    private int ringer = -1;

    static Hub get(Context c) {
        if (it == null) it = new Hub(c.getApplicationContext());
        return it;
    }

    private Hub(Context c) {
        this.c = c;
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        c.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) { system(i); }
        }, f);
    }

    void watch(Runnable r, Flasher f) { watchers.add(r); if (f != null) flashers.add(f); }
    void unwatch(Runnable r, Flasher f) { watchers.remove(r); flashers.remove(f); }

    static boolean allowed(Context c) {
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c, NotifService.class));
    }

    private void system(Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
            int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int now = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, scale);
            boolean plug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            if (now == battery && plug == charging) return;
            battery = now;
            charging = plug;
            changed();
        } else if (Intent.ACTION_POWER_CONNECTED.equals(a)) {
            Live l = new Live();
            l.id = "power";
            l.kind = Live.POWER;
            l.icon = c.getDrawable(R.drawable.ic_battery_charging);
            l.glyph = true;
            l.title = "Charging";
            l.text = battery < 0 ? "" : battery + "%";
            l.color = 0xFF7CE38B;
            flash(l);
        } else {
            int mode = i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, 2);
            if (ringer != -1 && ringer != mode) {
                Live l = new Live();
                l.id = "sound";
                l.kind = Live.SOUND;
                l.icon = c.getDrawable(mode == 0 ? R.drawable.ic_volume_x : mode == 1 ? R.drawable.ic_vibrate : R.drawable.ic_volume_2);
                l.glyph = true;
                l.title = mode == 0 ? "Silent" : mode == 1 ? "Vibrate" : "Ring";
                l.color = mode == 2 ? 0xFFFFFFFF : 0xFFFFB37A;
                flash(l);
            }
            ringer = mode;
            changed();
        }
    }

    private void flash(Live l) { for (Flasher f : new ArrayList<>(flashers)) f.flash(l); }

    private void changed() {
        if (queued) return;
        queued = true;
        Ui.MAIN.postDelayed(() -> {
            queued = false;
            for (Runnable r : new ArrayList<>(watchers)) r.run();
        }, 16);
    }

    // ---- notifications ----

    void connected(NotifService s) {
        service = s;
        MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
        try {
            ComponentName me = new ComponentName(c, NotifService.class);
            m.addOnActiveSessionsChangedListener(sessions, me, Ui.MAIN);
            pick(m.getActiveSessions(me));
        } catch (SecurityException ignored) { }
        refresh();
    }

    void disconnected() {
        service = null;
        c.getSystemService(MediaSessionManager.class).removeOnActiveSessionsChangedListener(sessions);
        if (controller != null) controller.unregisterCallback(callback);
        controller = null;
        media = null;
        notifs = new ArrayList<>();
        counts.clear();
        lives = new ArrayList<>();
        changed();
    }

    void refresh() {
        if (service == null) return;
        StatusBarNotification[] raw;
        try { raw = service.getActiveNotifications(); }
        catch (RuntimeException e) { return; }
        if (raw == null) return;
        List<StatusBarNotification> list = new ArrayList<>();
        counts.clear();
        Set<String> live = new HashSet<>();
        for (StatusBarNotification s : raw) {
            Notification n = s.getNotification();
            live.add(s.getKey());
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 && grouped(raw, s)) continue;
            list.add(s);
            if (s.isClearable() && !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) && importance(s.getKey()) >= NotificationManager.IMPORTANCE_LOW)
                counts.merge(s.getPackageName(), Math.max(1, n.number), Integer::sum);
        }
        dismissedLives.retainAll(live);
        list.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        notifs = list;
        rebuild();
    }

    private static boolean grouped(StatusBarNotification[] all, StatusBarNotification summary) {
        for (StatusBarNotification s : all)
            if (s != summary && s.getGroupKey().equals(summary.getGroupKey()) && (s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) return true;
        return false;
    }

    private int importance(String key) {
        NotificationListenerService.Ranking r = new NotificationListenerService.Ranking();
        try { return service.getCurrentRanking().getRanking(key, r) ? r.getImportance() : 3; }
        catch (RuntimeException e) { return 3; }
    }

    void posted(StatusBarNotification s, boolean isNew) {
        refresh();
        Notification n = s.getNotification();
        if (!Prefs.islandPeek(c) || s.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if (!isNew && (n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0) return;
        if (importance(s.getKey()) < NotificationManager.IMPORTANCE_DEFAULT || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        int filter = c.getSystemService(NotificationManager.class).getCurrentInterruptionFilter();
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return;
        flash(describe(s, Live.MESSAGE));
    }

    static String str(Bundle b, String k) {
        CharSequence s = b.getCharSequence(k);
        return s == null ? "" : s.toString();
    }

    String appName(String pkg) {
        try {
            PackageManager p = c.getPackageManager();
            return p.getApplicationLabel(p.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    /** The sender's photo if there is one, otherwise the app's icon. */
    Drawable picture(StatusBarNotification s) {
        try {
            Icon large = s.getNotification().getLargeIcon();
            if (large != null) { Drawable d = large.loadDrawable(c); if (d != null) return d; }
        } catch (RuntimeException ignored) { }
        for (AppRepo.App a : AppRepo.get(c).apps.values())
            if (a.cn.getPackageName().equals(s.getPackageName())) return new BitmapDrawable(c.getResources(), a.icon);
        try { return c.getPackageManager().getApplicationIcon(s.getPackageName()); }
        catch (PackageManager.NameNotFoundException e) { return c.getDrawable(R.drawable.ic_bell); }
    }

    private Live describe(StatusBarNotification s, int kind) {
        Notification n = s.getNotification();
        Live l = new Live();
        l.id = s.getKey();
        l.kind = kind;
        l.icon = picture(s);
        l.title = str(n.extras, Notification.EXTRA_TITLE);
        l.text = str(n.extras, Notification.EXTRA_TEXT);
        if (l.title.isEmpty()) l.title = appName(s.getPackageName());
        l.open = n.contentIntent;
        l.actions = n.actions == null ? new Notification.Action[0] : n.actions;
        l.color = readable(n.color);
        l.max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
        l.progress = l.max > 0 ? n.extras.getInt(Notification.EXTRA_PROGRESS, 0) : -1;
        if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) {
            l.when = n.when;
            l.countDown = n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN);
        }
        return l;
    }

    /** Lightens a colour until it can be read on the island's black. */
    static int readable(int color) {
        if (color == 0) return 0xFFFFFFFF;
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        hsv[2] = Math.max(hsv[2], .85f);
        hsv[1] = Math.min(hsv[1], .65f);
        return android.graphics.Color.HSVToColor(hsv);
    }

    private void rebuild() {
        List<Live> next = new ArrayList<>();
        for (StatusBarNotification s : notifs) {
            Notification n = s.getNotification();
            if (dismissedLives.contains(s.getKey()) || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            boolean chrono = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER);
            int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
            if (Notification.CATEGORY_CALL.equals(n.category)) next.add(describe(s, Live.CALL));
            else if (Notification.CATEGORY_NAVIGATION.equals(n.category) && s.isOngoing()) next.add(describe(s, Live.NAV));
            else if (s.isOngoing() && chrono) next.add(describe(s, Live.TIMER));
            else if (max > 0 && n.extras.getInt(Notification.EXTRA_PROGRESS, 0) < max) next.add(describe(s, Live.PROGRESS));
        }
        if (media != null && (media.playing || SystemClock.elapsedRealtime() - pausedAt < 120_000)) next.add(media);
        next.sort((a, b) -> a.kind - b.kind);
        lives = next;
        changed();
    }

    void dismissLive(Live l) {
        if (l.kind == Live.MEDIA) pausedAt = -200_000; else dismissedLives.add(l.id);
        rebuild();
        if (l.kind == Live.MEDIA) { lives.remove(l); changed(); }
    }

    void cancel(String key) { if (service != null) try { service.cancelNotification(key); } catch (RuntimeException ignored) { } }
    void cancelAll() { if (service != null) try { service.cancelAllNotifications(); } catch (RuntimeException ignored) { } }

    boolean send(PendingIntent p, Intent fill) {
        if (p == null) return false;
        try {
            Bundle o = null;
            if (Build.VERSION.SDK_INT >= 34)
                o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            p.send(c, 0, fill, null, null, null, o);
            return true;
        } catch (PendingIntent.CanceledException e) { return false; }
    }

    // ---- media ----

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::pick;

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { readMedia(); }
        @Override public void onMetadataChanged(MediaMetadata m) { readMedia(); }
        @Override public void onSessionDestroyed() {
            controller = null;
            media = null;
            rebuild();
        }
    };

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) for (MediaController m : list) {
            PlaybackState s = m.getPlaybackState();
            if (best == null) best = m;
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = m; break; }
        }
        if (controller != null) controller.unregisterCallback(callback);
        controller = best;
        if (best != null) best.registerCallback(callback, Ui.MAIN);
        readMedia();
    }

    private void readMedia() {
        Live old = media;
        media = null;
        if (controller != null) {
            MediaMetadata m = controller.getMetadata();
            PlaybackState s = controller.getPlaybackState();
            String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (m != null && title != null && s != null && s.getState() != PlaybackState.STATE_NONE && s.getState() != PlaybackState.STATE_STOPPED) {
                Live l = new Live();
                l.id = "media:" + controller.getPackageName();
                l.kind = Live.MEDIA;
                l.media = controller;
                l.title = title;
                String artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
                l.text = artist == null ? appName(controller.getPackageName()) : artist;
                l.playing = s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING;
                l.open = controller.getSessionActivity();
                Bitmap art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (art != null) {
                    if (art.getConfig() == Bitmap.Config.HARDWARE) art = art.copy(Bitmap.Config.ARGB_8888, false);
                    l.icon = new BitmapDrawable(c.getResources(), art);
                    l.color = readable(AppRepo.dominant(art));
                } else {
                    try { l.icon = c.getPackageManager().getApplicationIcon(controller.getPackageName()); }
                    catch (PackageManager.NameNotFoundException e) { l.icon = c.getDrawable(R.drawable.ic_play); }
                    l.color = 0xFFFFFFFF;
                }
                if (old != null && old.playing && !l.playing) {
                    pausedAt = SystemClock.elapsedRealtime();
                    Ui.MAIN.postDelayed(this::rebuild, 121_000);
                }
                media = l;
            }
        }
        rebuild();
    }

    static long position(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        if (s == null) return 0;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0)
            p += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        return Math.max(0, p);
    }

    static long duration(MediaController m) {
        MediaMetadata d = m.getMetadata();
        return d == null ? 0 : d.getLong(MediaMetadata.METADATA_KEY_DURATION);
    }
}
