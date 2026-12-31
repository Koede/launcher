package dev.koede.perigee;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

final class Prefs {
    static SharedPreferences of(Context c) {
        return c.getApplicationContext().getSharedPreferences("perigee", Context.MODE_PRIVATE);
    }

    static int cols(Context c) { return of(c).getInt("cols", 5); }
    static int rows(Context c) { return of(c).getInt("rows", 6); }
    static int iconDp(Context c) { return of(c).getInt("icon", 56); }
    static boolean labels(Context c) { return of(c).getBoolean("labels", true); }
    static boolean tinted(Context c) { return of(c).getBoolean("tinted", false); }
    static int dim(Context c) { return of(c).getInt("dim", 10); }
    static boolean island(Context c) { return of(c).getBoolean("island", true); }
    static boolean islandPeek(Context c) { return of(c).getBoolean("peek", true); }
    static int islandWidth(Context c) { return of(c).getInt("islandWidth", 104); }
    static int islandOffset(Context c) { return of(c).getInt("islandOffset", 0); }
    static boolean setupHidden(Context c) { return of(c).getBoolean("setupHidden", false); }

    static Set<String> hidden(Context c) { return new HashSet<>(of(c).getStringSet("hidden", new HashSet<>())); }

    static void hide(Context c, String key, boolean hide) {
        Set<String> s = hidden(c);
        if (hide) s.add(key); else s.remove(key);
        of(c).edit().putStringSet("hidden", s).apply();
    }

    /** Changes whenever a setting that affects how home is drawn changes. */
    static String look(Context c) {
        return cols(c) + "/" + rows(c) + "/" + iconDp(c) + "/" + labels(c) + "/" + tinted(c) + "/" + dim(c) + "/" + island(c) + "/" + islandWidth(c) + "/" + islandOffset(c);
    }
}
