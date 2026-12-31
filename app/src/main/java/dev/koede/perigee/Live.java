package dev.koede.perigee;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;

/** One thing the island can show. */
final class Live {
    static final int CALL = 0, TIMER = 1, MEDIA = 2, NAV = 3, PROGRESS = 4, MESSAGE = 5, POWER = 6, SOUND = 7;

    String id;
    int kind;
    Drawable icon;
    /** True if the icon is a one-colour glyph that needs tinting. */
    boolean glyph;
    String title = "", text = "";
    int color;
    PendingIntent open;
    Notification.Action[] actions = {};
    MediaController media;
    /** Wall-clock time the timer counts from, or down to. Zero if there is none. */
    long when;
    boolean countDown;
    int progress = -1, max;
    boolean playing;

    boolean same(Live o) { return o != null && kind == o.kind && id.equals(o.id); }

    /** Everything that decides which views are shown; times and progress update in place. */
    String shape() {
        StringBuilder s = new StringBuilder(id).append('|').append(title).append('|').append(text).append('|').append(playing).append('|').append(when).append('|').append(max > 0);
        for (Notification.Action a : actions) s.append('|').append(a.title);
        return s.toString();
    }
}
