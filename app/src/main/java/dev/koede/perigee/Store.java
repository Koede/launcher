package dev.koede.perigee;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Where everything on the home screen sits. Saved as one JSON file. */
final class Store {
    static final int BY_NAME = 0, BY_COLOR = 1, IN_FOLDERS = 2;

    private static Store it;
    private final Context c;
    private final AtomicFile file;
    final List<Item> items = new ArrayList<>();
    int cols, rows;
    private boolean fresh = true;

    static Store get(Context c) {
        if (it == null) it = new Store(c.getApplicationContext());
        return it;
    }

    private Store(Context c) {
        this.c = c;
        file = new AtomicFile(new File(c.getFilesDir(), "layout.json"));
        cols = Prefs.cols(c);
        rows = Prefs.rows(c);
        try {
            restore(new String(file.readFully(), StandardCharsets.UTF_8));
            fresh = false;
        } catch (IOException e) {
            fresh = true;
        } catch (JSONException e) {
            Log.w("Perigee", "Layout file unreadable, starting over", e);
        }
    }

    String snapshot() {
        try {
            JSONArray a = new JSONArray();
            for (Item i : items) a.put(i.json());
            return new JSONObject().put("v", 1).put("cols", cols).put("rows", rows).put("items", a).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void restore(String s) throws JSONException {
        JSONObject o = new JSONObject(s);
        JSONArray a = o.getJSONArray("items");
        List<Item> next = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) next.add(Item.from(a.getJSONObject(i)));
        items.clear();
        items.addAll(next);
        // the grid this layout was made for; regrid() moves things if the setting has changed since
        cols = o.optInt("cols", cols);
        rows = o.optInt("rows", rows);
    }

    void save() {
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(snapshot().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            Log.w("Perigee", "Could not save layout", e);
            if (out != null) file.failWrite(out);
        }
    }

    List<Item> dock() {
        List<Item> d = new ArrayList<>();
        for (Item i : items) if (i.page == Item.DOCK) d.add(i);
        d.sort((a, b) -> a.x - b.x);
        return d;
    }

    void setDock(List<Item> d) {
        items.removeIf(i -> i.page == Item.DOCK);
        for (int n = 0; n < d.size(); n++) items.add(d.get(n).at(Item.DOCK, n, 0));
    }

    int pages() {
        int p = 0;
        for (Item i : items) p = Math.max(p, i.page);
        return p + 1;
    }

    Item at(int page, int x, int y) {
        for (Item i : items) if (i.page == page && x >= i.x && x < i.x + i.w && y >= i.y && y < i.y + i.h) return i;
        return null;
    }

    boolean free(int page, int x, int y, int w, int h, Item ignore) {
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false;
        for (Item i : items)
            if (i != ignore && i.page == page && x < i.x + i.w && i.x < x + w && y < i.y + i.h && i.y < y + h) return false;
        return true;
    }

    /** The free spot closest to x,y on this page, or null. */
    int[] near(int page, int x, int y, int w, int h, Item ignore) {
        int[] best = null;
        int bestD = Integer.MAX_VALUE;
        for (int b = 0; b + h <= rows; b++) for (int a = 0; a + w <= cols; a++) {
            int d = (a - x) * (a - x) + (b - y) * (b - y);
            if (d < bestD && free(page, a, b, w, h, ignore)) { best = new int[]{a, b}; bestD = d; }
        }
        return best;
    }

    /** Puts an item in the first gap from this page on, adding a page if every page is full. */
    void place(Item i, int fromPage) {
        i.w = Math.min(i.w, cols);
        i.h = Math.min(i.h, rows);
        for (int p = Math.max(0, fromPage); ; p++) {
            int[] s = near(p, 0, 0, i.w, i.h, i);
            if (s != null) {
                // fill in reading order, not by distance from the corner
                outer:
                for (int b = 0; b + i.h <= rows; b++) for (int a = 0; a + i.w <= cols; a++)
                    if (free(p, a, b, i.w, i.h, i)) { i.at(p, a, b); break outer; }
                if (!items.contains(i)) items.add(i);
                return;
            }
        }
    }

    Item parentOf(Item child) {
        for (Item i : items) if (i.type == Item.FOLDER && i.children.contains(child)) return i;
        return null;
    }

    void remove(Item i) {
        if (items.remove(i)) {
            if (i.page == Item.DOCK) setDock(dock());
            return;
        }
        Item f = parentOf(i);
        if (f != null) {
            f.children.remove(i);
            tidyFolder(f);
        }
    }

    /** A folder with one thing left in it turns back into that thing. */
    void tidyFolder(Item f) {
        if (f.children.size() > 1) return;
        int n = items.indexOf(f);
        if (n < 0) return;
        items.remove(n);
        if (f.children.size() == 1) items.add(n, f.children.get(0).at(f.page, f.x, f.y));
        else if (f.page == Item.DOCK) setDock(dock());
    }

    void dropEmptyPages() {
        Set<Integer> used = new HashSet<>();
        for (Item i : items) used.add(i.page);
        for (int p = pages() - 1; p > 0; p--) {
            if (used.contains(p)) continue;
            for (Item i : items) if (i.page > p) i.page--;
        }
    }

    /** Matches the layout to the apps that are installed now. True if anything moved. */
    boolean sync(Map<String, AppRepo.App> apps) {
        if (apps.isEmpty()) return false;
        if (fresh) {
            fresh = false;
            firstRun(apps);
            return true;
        }
        String before = snapshot();
        Set<String> hidden = Prefs.hidden(c), placed = new HashSet<>();
        for (Item i : new ArrayList<>(items)) {
            if (i.type == Item.APP) {
                if (!apps.containsKey(i.key) || hidden.contains(i.key) || !placed.add(i.key)) remove(i);
            } else if (i.type == Item.FOLDER) {
                i.children.removeIf(k -> k.type == Item.APP && (!apps.containsKey(k.key) || hidden.contains(k.key) || !placed.add(k.key)));
                tidyFolder(i);
            }
        }
        for (String k : apps.keySet()) if (!placed.contains(k) && !hidden.contains(k)) place(Item.app(k), 0);
        return !before.equals(snapshot());
    }

    /** Moves whatever no longer fits after the grid size changes. */
    void regrid() {
        int nc = Prefs.cols(c), nr = Prefs.rows(c);
        if (nc == cols && nr == rows) return;
        cols = nc;
        rows = nr;
        List<Item> all = new ArrayList<>(items), move = new ArrayList<>();
        items.clear();
        for (Item i : all) {
            if (i.page == Item.DOCK) { items.add(i); continue; }
            if (i.type == Item.TILE && i.key.equals("clock")) i.w = cols;
            i.w = Math.min(i.w, cols);
            i.h = Math.min(i.h, rows);
            if (free(i.page, i.x, i.y, i.w, i.h, i)) items.add(i); else move.add(i);
        }
        List<Item> d = dock();
        while (d.size() > cols) move.add(d.remove(d.size() - 1));
        setDock(d);
        for (Item i : move) place(i, Math.max(0, i.page));
        dropEmptyPages();
        if (!fresh) save();
    }

    private void firstRun(Map<String, AppRepo.App> apps) {
        items.clear();
        List<Item> dock = new ArrayList<>();
        Intent[] want = {
                new Intent(Intent.ACTION_DIAL),
                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)};
        Set<String> used = new HashSet<>();
        for (Intent w : want) {
            String k = resolve(w, apps);
            if (k != null && used.add(k)) dock.add(Item.app(k));
        }
        setDock(dock);
        Item clock = Item.of(Item.TILE, "clock");
        clock.w = cols;
        clock.h = 2;
        place(clock, 0);
        for (String k : apps.keySet()) if (!used.contains(k)) place(Item.app(k), 0);
    }

    private String resolve(Intent w, Map<String, AppRepo.App> apps) {
        ResolveInfo r = c.getPackageManager().resolveActivity(w, 0);
        if (r == null) return null;
        String own = AppRepo.get(c).keyOf(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
        if (apps.containsKey(own)) return own;
        for (String k : apps.keySet()) if (AppRepo.pkg(k).equals(r.activityInfo.packageName)) return k;
        return null;
    }

    /** Re-lays every app. Widgets, tiles and the dock stay where they are. */
    void arrange(int how, Map<String, AppRepo.App> apps) {
        Set<String> hidden = Prefs.hidden(c), docked = new HashSet<>();
        for (Item i : dock()) {
            if (i.type == Item.APP) docked.add(i.key);
            for (Item k : i.children) docked.add(k.key);
        }
        List<Item> shortcuts = new ArrayList<>();
        for (Item i : new ArrayList<>(items)) {
            if (i.page == Item.DOCK) continue;
            if (i.type == Item.SHORTCUT) shortcuts.add(i);
            for (Item k : i.children) if (k.type == Item.SHORTCUT) shortcuts.add(k);
            if (i.icon() || i.type == Item.FOLDER) items.remove(i);
        }
        List<AppRepo.App> list = new ArrayList<>();
        for (AppRepo.App a : apps.values()) if (!hidden.contains(a.key) && !docked.contains(a.key)) list.add(a);
        if (how == BY_COLOR) list.sort((a, b) -> Float.compare(hueRank(a.color), hueRank(b.color)));
        if (how == IN_FOLDERS) {
            Map<String, Item> folders = new LinkedHashMap<>();
            for (String n : new String[]{"Social", "Work", "Media", "Photos", "News", "Travel", "Games", "Tools", "System", "More"}) {
                Item f = Item.of(Item.FOLDER, "");
                f.title = n;
                folders.put(n, f);
            }
            for (AppRepo.App a : list) folders.get(category(a)).children.add(Item.app(a.key));
            for (Item f : folders.values()) {
                if (f.children.size() > 1) place(f, 0);
                else for (Item k : f.children) place(k, 0);
            }
        } else {
            for (AppRepo.App a : list) place(Item.app(a.key), 0);
        }
        for (Item s : shortcuts) place(s, 0);
        dropEmptyPages();
        save();
    }

    static float hueRank(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        // greys go last, light to dark; reds that wrap past 345 degrees join the other reds
        if (hsv[1] < .18f) return 1000 - hsv[2] * 100;
        return hsv[0] >= 345 ? hsv[0] - 360 : hsv[0];
    }

    private static String category(AppRepo.App a) {
        switch (a.category) {
            case ApplicationInfo.CATEGORY_GAME: return "Games";
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO: return "Media";
            case ApplicationInfo.CATEGORY_IMAGE: return "Photos";
            case ApplicationInfo.CATEGORY_SOCIAL: return "Social";
            case ApplicationInfo.CATEGORY_NEWS: return "News";
            case ApplicationInfo.CATEGORY_MAPS: return "Travel";
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return "Work";
        }
        String p = a.cn.getPackageName().toLowerCase(java.util.Locale.ROOT);
        String[][] hints = {
                {"Social", "messag", "whatsapp", "telegram", "discord", "signal", "instagram", "facebook", "twitter", "reddit", "snap", "dialer", "contacts", "slack", "bsky"},
                {"Media", "music", "spotify", "youtube", "video", "podcast", "netflix", "audio", "player", "twitch"},
                {"Photos", "camera", "photo", "gallery"},
                {"Work", "docs", "calendar", "mail", ".gm", "notes", "keep", "office", "notion", "drive", "todo", "linear"},
                {"Travel", "maps", "uber", "lyft", "transit"},
                {"Tools", "calculator", "clock", "files", "browser", "chrome", "firefox", "weather", "recorder", "termux", "github"},
                {"System", "settings", "vending", "wallet"}};
        for (String[] h : hints) for (int i = 1; i < h.length; i++) if (p.contains(h[i])) return h[0];
        return a.system ? "System" : "More";
    }
}
