package dev.koede.perigee;

import android.app.WallpaperManager;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** The pages, side by side. */
final class Workspace extends ViewGroup {
    interface Moved { void at(float page); }

    private final Spring x;
    private final WallpaperManager wallpaper;
    private final Moved moved;
    private int current;

    Workspace(Context c, Moved moved) {
        super(c);
        this.moved = moved;
        setClipChildren(false);
        wallpaper = c.getSystemService(WallpaperManager.class);
        x = new Spring(0, 260, .95f, .5f, this::shift);
    }

    CellPage page(int n) { return n >= 0 && n < getChildCount() ? (CellPage) getChildAt(n) : null; }
    int current() { return Math.max(0, Math.min(current, getChildCount() - 1)); }
    CellPage currentPage() { return page(current()); }

    private void shift(float v) {
        setScrollX(Math.round(v));
        float w = Math.max(1, getWidth()), p = v / w;
        for (int n = 0; n < getChildCount(); n++) {
            float d = Math.abs(n - p);
            getChildAt(n).setVisibility(d < 1 ? VISIBLE : INVISIBLE);
        }
        moved.at(p);
        if (getWindowToken() != null && getChildCount() > 1) {
            wallpaper.setWallpaperOffsetSteps(1f / (getChildCount() - 1), 1);
            wallpaper.setWallpaperOffsets(getWindowToken(), Ui.clamp(p / (getChildCount() - 1), 0, 1), .5f);
        }
    }

    void drag(float dx) {
        float max = (getChildCount() - 1) * getWidth(), next = x.value - dx;
        if (next < 0 || next > max) next = x.value - dx * .3f;
        x.set(next);
    }

    void fling(float vx) {
        float at = x.value / Math.max(1, getWidth());
        int to = Math.abs(vx) > Ui.dp(getContext(), 260) ? vx < 0 ? (int) Math.floor(at) + 1 : (int) Math.ceil(at) - 1 : Math.round(at);
        go(to, -vx);
    }

    void go(int page) { go(page, 0); }

    private void go(int page, float v) {
        current = Math.max(0, Math.min(getChildCount() - 1, page));
        x.to(current * getWidth(), v, null);
    }

    /** Jumps without animating, for use after the pages have been rebuilt. */
    void snap() { x.set(current() * getWidth()); }

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
        for (int n = 0; n < getChildCount(); n++) getChildAt(n).measure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        for (int n = 0; n < getChildCount(); n++) {
            View v = getChildAt(n);
            v.layout(n * (r - l), 0, (n + 1) * (r - l), b - t);
        }
        // only when the size changes: widgets ask for a layout in the middle of a swipe, and must not undo it
        if (c) x.set(current() * (r - l));
    }
}
