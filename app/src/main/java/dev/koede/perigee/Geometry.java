package dev.koede.perigee;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/** Where the camera is, and so where the island sits. */
final class Geometry {
    int width, bottom, pillTop, pillHeight;
    /** Camera holes in the corners push the status text inwards. */
    int left, right;

    static Geometry of(Context c) {
        WindowManager wm = c.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics m = wm.getMaximumWindowMetrics();
            WindowInsets i = m.getWindowInsets();
            return make(c, m.getBounds().width(), i.getDisplayCutout(), i.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top, i.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom);
        }
        Point p = new Point();
        wm.getDefaultDisplay().getRealSize(p);
        return make(c, p.x, wm.getDefaultDisplay().getCutout(), Ui.dp(c, 24), Ui.dp(c, 16));
    }

    private static Geometry make(Context c, int width, DisplayCutout cut, int status, int nav) {
        Geometry g = new Geometry();
        g.width = width;
        g.bottom = nav;
        g.pillHeight = Ui.dp(c, 30);
        int bar = Math.max(status, Ui.dp(c, 36));
        int middle = bar / 2;
        Rect r = cut == null ? null : cut.getBoundingRectTop();
        if (r != null && !r.isEmpty()) {
            if (r.centerX() > width / 3 && r.centerX() < width * 2 / 3) {
                // some phones report the cutout from the screen edge, so measure the hole as at most square
                int hole = Math.min(r.height(), Math.max(r.width(), Ui.dp(c, 20)));
                middle = Math.max(r.bottom - hole / 2, Ui.dp(c, 16));
                g.pillHeight = Math.max(g.pillHeight, Math.min(hole + Ui.dp(c, 6), Ui.dp(c, 42)));
            } else if (r.centerX() <= width / 3) g.left = r.right;
            else g.right = width - r.left;
        }
        g.pillTop = Math.max(Ui.dp(c, 2), middle - g.pillHeight / 2) + Ui.dp(c, Prefs.islandOffset(c));
        return g;
    }
}
