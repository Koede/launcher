package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Decides what a drag on the home screen means: turn the page, pull the shade, open search or move an icon. */
@SuppressLint("ViewConstructor")
final class HomeRoot extends FrameLayout {
    private static final int NONE = 0, PAGE = 1, PULL = 2, SEARCH = 3, DRAG = 4, DEAD = 5;
    private final HomeActivity a;
    private final int slop;
    private int mode;
    private float x0, y0, lastX;
    private boolean childOwns, onIsland, swallow;
    private VelocityTracker vt;

    HomeRoot(HomeActivity a) {
        super(a);
        this.a = a;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        setMotionEventSplittingEnabled(false);
    }

    @Override public void requestDisallowInterceptTouchEvent(boolean no) {
        // remember the wish, but keep watching: a long press may still turn into a drag
        if (no) childOwns = true;
    }

    private void begin(MotionEvent e) {
        mode = NONE;
        childOwns = false;
        x0 = lastX = e.getX();
        y0 = e.getY();
        if (vt != null) vt.recycle();
        vt = VelocityTracker.obtain();
        boolean wasOpen = a.islandOpen();
        onIsland = a.touched(e.getX(), e.getY());
        // the tap that closes the island should not also open the app under it
        swallow = wasOpen && !onIsland;
    }

    /** True once this touch belongs to the root. */
    private boolean decide(MotionEvent e) {
        if (mode != NONE) return mode != DEAD;
        float dx = e.getX() - x0, dy = e.getY() - y0;
        if (Math.hypot(dx, dy) < slop) return false;
        if (a.drag.armed()) {
            a.drag.begin(e.getX(), e.getY());
            mode = DRAG;
            return true;
        }
        Ui.log("drag " + (int) dx + "," + (int) dy + " busy=" + a.why() + " child=" + childOwns + " island=" + onIsland);
        if (a.busy() || childOwns) { mode = DEAD; return false; }
        // sideways and upward swipes on the island belong to the island
        if (onIsland && dy < Math.abs(dx)) { mode = DEAD; return false; }
        if (Math.abs(dx) > Math.abs(dy)) {
            if (scrolls(this, x0, y0, true, dx > 0 ? -1 : 1)) { mode = DEAD; return false; }
            mode = PAGE;
            lastX = x0 + Math.signum(dx) * slop;
        } else {
            if (scrolls(this, x0, y0, false, dy > 0 ? -1 : 1)) { Ui.log("something scrolls here"); mode = DEAD; return false; }
            mode = dy > 0 ? PULL : SEARCH;
            Ui.log(mode == PULL ? "pull shade" : "pull search");
            y0 += Math.signum(dy) * slop;
        }
        return true;
    }

    /** Whether something under the finger, such as a list in a widget, can use this movement itself. */
    private static boolean scrolls(View v, float x, float y, boolean across, int dir) {
        if (v.getVisibility() != VISIBLE) return false;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int n = g.getChildCount() - 1; n >= 0; n--) {
                View k = g.getChildAt(n);
                float cx = x + g.getScrollX() - k.getLeft() - k.getTranslationX(), cy = y + g.getScrollY() - k.getTop() - k.getTranslationY();
                if (cx >= 0 && cy >= 0 && cx < k.getWidth() && cy < k.getHeight() && scrolls(k, cx, cy, across, dir)) return true;
            }
        }
        return !(v instanceof Workspace) && (across ? v.canScrollHorizontally(dir) : v.canScrollVertically(dir));
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) begin(e);
        if (vt != null) vt.addMovement(e);
        if (swallow) return true;
        if (act == MotionEvent.ACTION_MOVE) return decide(e);
        if ((act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) && a.drag.armed()) a.drag.disarm();
        return false;
    }

    private void follow(MotionEvent e) {
        if (mode == PAGE) { a.workspace.drag(e.getX() - lastX); lastX = e.getX(); }
        if (mode == PULL) a.shade.drag(e.getY() - y0);
        if (mode == SEARCH) a.search.drag(y0 - e.getY());
        if (mode == DRAG) a.drag.move(e.getX(), e.getY());
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || swallow) return true;
        if (vt != null) vt.addMovement(e);
        if (act == MotionEvent.ACTION_MOVE) {
            if (mode != NONE || decide(e)) follow(e);
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            // a quick flick can deliver most of its distance with the finger already lifting
            if (act == MotionEvent.ACTION_UP && (mode != NONE || decide(e))) follow(e);
            vt.computeCurrentVelocity(1000);
            float vx = vt.getXVelocity(), vy = vt.getYVelocity();
            Ui.log("release " + mode + " v=" + (int) vx + "," + (int) vy);
            if (mode == PAGE) a.workspace.fling(vx);
            if (mode == PULL) a.shade.settle(vy);
            if (mode == SEARCH) a.search.settle(-vy);
            if (mode == DRAG) a.drag.drop();
            if (a.drag.armed()) a.drag.disarm();
            mode = NONE;
        }
        return true;
    }
}
