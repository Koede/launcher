package dev.koede.perigee;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.UserHandle;
import android.os.UserManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Every launchable app on the phone, with its icon already drawn. */
final class AppRepo extends LauncherApps.Callback {
    static final class App {
        String key, label;
        ComponentName cn;
        UserHandle user;
        Bitmap icon;
        int color, category;
        boolean system;
    }

    private static AppRepo it;
    private final Context c;
    final LauncherApps launcher;
    private final UserManager users;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Sorted by name. Only replaced on the main thread, never changed in place. */
    Map<String, App> apps = new LinkedHashMap<>();
    boolean loaded;
    private boolean wantReload;
    private final List<Runnable> watchers = new ArrayList<>();

    static AppRepo get(Context c) {
        if (it == null) it = new AppRepo(c.getApplicationContext());
        return it;
    }

    private AppRepo(Context c) {
        this.c = c;
        launcher = c.getSystemService(LauncherApps.class);
        users = c.getSystemService(UserManager.class);
        launcher.registerCallback(this, Ui.MAIN);
        reload();
    }

    void watch(Runnable r) { watchers.add(r); }
    void unwatch(Runnable r) { watchers.remove(r); }

    void reload() {
        if (wantReload) return;
        wantReload = true;
        Ui.MAIN.postDelayed(() -> {
            wantReload = false;
            boolean tinted = Prefs.tinted(c);
            int size = Ui.dp(c, Prefs.iconDp(c));
            worker.execute(() -> load(size, tinted));
        }, loaded ? 250 : 0);
    }

    private void load(int size, boolean tinted) {
        List<App> list = new ArrayList<>();
        for (UserHandle u : launcher.getProfiles()) {
            List<LauncherActivityInfo> found;
            try { found = launcher.getActivityList(null, u); }
            catch (RuntimeException e) { continue; }
            long serial = users.getSerialNumberForUser(u);
            for (LauncherActivityInfo info : found) {
                App a = new App();
                a.cn = info.getComponentName();
                a.user = u;
                a.key = key(a.cn, serial);
                a.label = String.valueOf(info.getLabel());
                ApplicationInfo ai = info.getApplicationInfo();
                a.category = ai.category;
                a.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                try {
                    Drawable d = info.getIcon(c.getResources().getDisplayMetrics().densityDpi);
                    Bitmap plain = draw(c, d, size, false);
                    a.color = dominant(plain);
                    a.icon = badge(tinted ? draw(c, d, size, true) : plain, u);
                } catch (RuntimeException | OutOfMemoryError e) {
                    a.icon = draw(c, c.getPackageManager().getDefaultActivityIcon(), size, false);
                }
                list.add(a);
            }
        }
        Collator order = Collator.getInstance();
        list.sort((a, b) -> order.compare(a.label, b.label));
        Map<String, App> next = new LinkedHashMap<>();
        for (App a : list) next.put(a.key, a);
        Ui.MAIN.post(() -> {
            apps = next;
            loaded = true;
            changed();
        });
    }

    private void changed() { for (Runnable r : new ArrayList<>(watchers)) r.run(); }

    private Bitmap badge(Bitmap b, UserHandle u) {
        if (u.equals(android.os.Process.myUserHandle())) return b;
        Drawable d = c.getPackageManager().getUserBadgedIcon(new android.graphics.drawable.BitmapDrawable(c.getResources(), b), u);
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, b.getWidth(), b.getHeight());
        d.draw(new Canvas(out));
        return out;
    }

    static String key(ComponentName cn, long serial) { return cn.flattenToShortString() + "#" + serial; }

    String keyOf(ComponentName cn) {
        return cn == null ? null : key(cn, users.getSerialNumberForUser(android.os.Process.myUserHandle()));
    }

    long serial(UserHandle u) { return users.getSerialNumberForUser(u); }

    UserHandle userOf(String key) {
        int i = key.lastIndexOf('#');
        try { return users.getUserForSerialNumber(Long.parseLong(key.substring(i + 1))); }
        catch (RuntimeException e) { return android.os.Process.myUserHandle(); }
    }

    static String pkg(String key) {
        int i = key.indexOf('/');
        return i < 0 ? key : key.substring(0, i);
    }

    /** Long-press shortcuts. Android only hands these to the default home app. */
    List<ShortcutInfo> shortcuts(String pkg, UserHandle u, int flags) {
        try {
            if (!launcher.hasShortcutHostPermission()) return new ArrayList<>();
            List<ShortcutInfo> l = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(flags), u);
            return l == null ? new ArrayList<>() : l;
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    ShortcutInfo shortcut(Item i) {
        String id = i.key.substring(i.key.indexOf('/') + 1, i.key.lastIndexOf('#'));
        for (ShortcutInfo s : shortcuts(pkg(i.key), userOf(i.key), LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST))
            if (s.getId().equals(id)) return s;
        return null;
    }

    static Bitmap draw(Context c, Drawable d, int size, boolean tinted) {
        Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(raw);
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d.mutate();
            int o = size / 4;
            Drawable mono = tinted && Build.VERSION.SDK_INT >= 33 ? a.getMonochrome() : null;
            if (mono != null) {
                k.drawColor(Ui.accentDeep(c));
                mono = mono.mutate();
                mono.setTint(Ui.accent(c));
                mono.setBounds(-o, -o, size + o, size + o);
                mono.draw(k);
            } else {
                for (Drawable layer : new Drawable[]{a.getBackground(), a.getForeground()}) {
                    if (layer == null) continue;
                    layer.setBounds(-o, -o, size + o, size + o);
                    layer.draw(k);
                }
                if (tinted) raw = duotone(c, raw);
            }
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            new Canvas(out).drawPath(Ui.squircle(size), p);
            return out;
        }
        int in = Math.round(size * .04f);
        d.setBounds(in, in, size - in, size - in);
        d.draw(k);
        return tinted ? duotone(c, raw) : raw;
    }

    private static Bitmap duotone(Context c, Bitmap b) {
        int lo = Ui.accentDeep(c), hi = Ui.accent(c);
        float[] m = new float[20];
        int[] a = {Color.red(lo), Color.green(lo), Color.blue(lo)}, z = {Color.red(hi), Color.green(hi), Color.blue(hi)};
        for (int i = 0; i < 3; i++) {
            float s = (z[i] - a[i]) / 255f;
            m[i * 5] = .3f * s;
            m[i * 5 + 1] = .59f * s;
            m[i * 5 + 2] = .11f * s;
            m[i * 5 + 4] = a[i];
        }
        m[18] = 1;
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(m)));
        new Canvas(out).drawBitmap(b, 0, 0, p);
        return out;
    }

    /** The colour a person would name if asked what colour the picture is. */
    static int dominant(Bitmap src) {
        Bitmap b = Bitmap.createScaledBitmap(src, 16, 16, true);
        float[] weight = new float[12];
        float[][] sum = new float[12][3];
        float[] hsv = new float[3];
        float grey = 0;
        int n = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int p = b.getPixel(x, y);
            if (Color.alpha(p) < 128) continue;
            Color.colorToHSV(p, hsv);
            float w = hsv[1] * hsv[2];
            int k = Math.min(11, (int) (hsv[0] / 30));
            weight[k] += w;
            for (int i = 0; i < 3; i++) sum[k][i] += w * (p >> (16 - 8 * i) & 255);
            grey += hsv[2];
            n++;
        }
        int best = 0;
        float total = 0;
        for (int i = 0; i < 12; i++) { total += weight[i]; if (weight[i] > weight[best]) best = i; }
        if (n == 0) return Color.GRAY;
        if (total < n * .08f) { int g = Math.round(255 * grey / n); return Color.rgb(g, g, g); }
        return Color.rgb((int) (sum[best][0] / weight[best]), (int) (sum[best][1] / weight[best]), (int) (sum[best][2] / weight[best]));
    }

    @Override public void onPackageRemoved(String p, UserHandle u) { reload(); }
    @Override public void onPackageAdded(String p, UserHandle u) { reload(); }
    @Override public void onPackageChanged(String p, UserHandle u) { reload(); }
    @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { reload(); }
    @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { reload(); }
}
