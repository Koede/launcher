package dev.koede.perigee;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.List;

/** Picks an item up, follows the finger and puts the item down again. */
final class Drag {
    private final HomeActivity a;
    private Item item;
    private View from;
    private boolean live;
    private ImageView ghost;
    private float gx, gy, x, y;
    private int edge;
    private Cell over;
    private String before;
    private final Runnable turn = new Runnable() {
        @Override public void run() {
            if (!live || edge == 0) return;
            int to = a.workspace.current() + edge;
            if (to >= 0 && to < a.workspace.getChildCount()) { a.workspace.go(to); Ui.tick(a.root); }
            a.root.postDelayed(this, 700);
        }
    };

    Drag(HomeActivity a) { this.a = a; }

    /** Long-pressed, but the finger has not moved yet. */
    void arm(Item i, View v) { item = i; from = v; live = false; }
    boolean armed() { return item != null && !live; }
    void disarm() { if (!live) { item = null; from = null; } }
    boolean live() { return live; }

    void begin(float px, float py) {
        live = true;
        before = a.store.snapshot();
        a.closeMenu();
        int[] at = new int[2], base = new int[2];
        from.getLocationInWindow(at);
        a.root.getLocationInWindow(base);
        Bitmap b = Bitmap.createBitmap(Math.max(1, from.getWidth()), Math.max(1, from.getHeight()), Bitmap.Config.ARGB_8888);
        from.draw(new Canvas(b));
        ghost = new ImageView(a);
        ghost.setImageBitmap(b);
        a.root.addView(ghost, new FrameLayout.LayoutParams(b.getWidth(), b.getHeight()));
        gx = at[0] - base[0] - px;
        gy = at[1] - base[1] - py;
        ghost.animate().scaleX(1.08f).scaleY(1.08f).alpha(.92f).setDuration(140);
        from.setVisibility(View.INVISIBLE);
        Item it = item;
        a.root.post(() -> {
            if (item != it || !live) return;
            a.closeFolder();
            a.store.remove(it);
            a.rebuild(true);
        });
        move(px, py);
    }

    void move(float px, float py) {
        x = px;
        y = py;
        ghost.setTranslationX(px + gx);
        ghost.setTranslationY(py + gy);
        int side = Ui.dp(a, 26), was = edge;
        edge = overDock() ? 0 : px < side ? -1 : px > a.root.getWidth() - side ? 1 : 0;
        if (edge != was) {
            a.root.removeCallbacks(turn);
            if (edge != 0) a.root.postDelayed(turn, 420);
        }
        show();
    }

    private boolean overDock() { return y > a.dock.getTop() && item.type != Item.WIDGET && item.type != Item.TILE; }

    private boolean joins(Item t, float fx) { return t != null && (item.icon()) && (t.icon() || t.type == Item.FOLDER) && fx > .22f && fx < .78f; }

    /** Top-left cell for the item, from where its ghost is. */
    private int[] spot(CellPage p) {
        float left = x + gx - a.workspace.getLeft(), top = y + gy - a.workspace.getTop();
        if (item.w == 1 && item.h == 1) return p.cellAt(x, y - a.workspace.getTop());
        int[] s = p.cellAt(left + p.cw() / 2, top + p.ch() / 2);
        return new int[]{Math.min(s[0], p.cols - item.w), Math.min(s[1], p.rows - item.h)};
    }

    private void show() {
        CellPage p = a.workspace.currentPage();
        Cell next = null;
        int[] hint = null;
        if (overDock()) {
            Item t = dockAt();
            if (joins(t, dockFrac())) next = (Cell) a.dock.viewOf(t);
        } else if (p != null) {
            int[] c = p.cellAt(x, y - a.workspace.getTop());
            Item t = a.store.at(a.workspace.current(), c[0], c[1]);
            float fx = ((x - p.getPaddingLeft()) / p.cw()) % 1;
            if (joins(t, fx)) next = (Cell) p.viewOf(t);
            else {
                int[] s = spot(p);
                int[] f = a.store.near(a.workspace.current(), s[0], s[1], item.w, item.h, null);
                if (f != null) hint = new int[]{f[0], f[1], item.w, item.h};
            }
        }
        if (next != over) {
            if (over != null) over.target(false);
            over = next;
            if (over != null) { over.target(true); Ui.tick(a.root); }
        }
        for (int n = 0; n < a.workspace.getChildCount(); n++) a.workspace.page(n).hint(n == a.workspace.current() ? hint : null);
    }

    private float dockFrac() {
        int n = Math.max(1, a.store.dock().size());
        float w = a.dock.getWidth() / (float) n;
        return x / w % 1;
    }

    private Item dockAt() {
        List<Item> d = a.store.dock();
        if (d.isEmpty()) return null;
        return d.get(Math.max(0, Math.min(d.size() - 1, (int) (x / (a.dock.getWidth() / (float) d.size())))));
    }

    void drop() {
        if (!live) { disarm(); return; }
        a.root.removeCallbacks(turn);
        edge = 0;
        Store s = a.store;
        Item it = item;
        s.remove(it);
        int page = a.workspace.current();
        CellPage p = a.workspace.currentPage();
        boolean ok = true;
        if (overDock()) {
            List<Item> d = s.dock();
            Item t = dockAt();
            if (joins(t, dockFrac())) join(t, it);
            else if (d.size() >= s.cols) {
                a.say("The dock is full");
                ok = false;
            } else {
                int at = d.isEmpty() ? 0 : Math.round(x / (a.dock.getWidth() / (float) d.size()));
                d.add(Math.max(0, Math.min(d.size(), at)), it);
                s.setDock(d);
            }
        } else {
            int[] c = p.cellAt(x, y - a.workspace.getTop());
            Item t = s.at(page, c[0], c[1]);
            float fx = ((x - p.getPaddingLeft()) / p.cw()) % 1;
            if (joins(t, fx)) join(t, it);
            else {
                int[] q = spot(p), f = s.near(page, q[0], q[1], it.w, it.h, null);
                if (f != null) s.items.add(it.at(page, f[0], f[1]));
                else { s.place(it, page); a.workspace.go(it.page); a.say("That page is full, so it moved to the next one"); }
            }
        }
        if (!ok) try { s.restore(before); } catch (org.json.JSONException ignored) { }
        end();
    }

    private void join(Item t, Item add) {
        if (t.type == Item.FOLDER) { t.children.add(add); return; }
        Item f = Item.of(Item.FOLDER, "").at(t.page, t.x, t.y);
        int n = a.store.items.indexOf(t);
        a.store.items.set(n, f);
        f.children.add(t);
        f.children.add(add);
    }

    private void end() {
        if (over != null) over.target(false);
        over = null;
        a.root.removeView(ghost);
        ghost = null;
        item = null;
        from = null;
        live = false;
        a.store.dropEmptyPages();
        a.store.save();
        a.rebuild(false);
        Ui.tick(a.root);
    }
}
