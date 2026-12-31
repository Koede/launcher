package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Four handles round a widget. Drag one to change its size, a cell at a time. */
@SuppressLint("ViewConstructor")
final class ResizeFrame extends View {
    private final HomeActivity a;
    private final Item item;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int side = -1;

    ResizeFrame(HomeActivity a, Item item) {
        super(a);
        this.a = a;
        this.item = item;
    }

    private float cw() { return a.workspace.currentPage().cw(); }
    private float ch() { return a.workspace.currentPage().ch(); }
    private float left() { return a.workspace.currentPage().getPaddingLeft() + item.x * cw(); }
    private float top() { return a.workspace.getTop() + item.y * ch(); }

    @Override protected void onDraw(Canvas k) {
        float l = left(), t = top(), r = l + item.w * cw(), b = t + item.h * ch(), q = Ui.dp(a, 24), d = Ui.dp(a, 9);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(a, 2.5f));
        p.setColor(Ui.accent(a));
        k.drawRoundRect(l, t, r, b, q, q, p);
        p.setStyle(Paint.Style.FILL);
        k.drawCircle(l, (t + b) / 2, d, p);
        k.drawCircle((l + r) / 2, t, d, p);
        k.drawCircle(r, (t + b) / 2, d, p);
        k.drawCircle((l + r) / 2, b, d, p);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float l = left(), t = top(), r = l + item.w * cw(), b = t + item.h * ch(), best = Ui.dp(a, 44);
            float[][] h = {{l, (t + b) / 2}, {(l + r) / 2, t}, {r, (t + b) / 2}, {(l + r) / 2, b}};
            side = -1;
            for (int i = 0; i < 4; i++) {
                float d = (float) Math.hypot(x - h[i][0], y - h[i][1]);
                if (d < best) { best = d; side = i; }
            }
            if (side < 0) a.endResize();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && side >= 0) {
            int cx = Math.round((x - a.workspace.currentPage().getPaddingLeft()) / cw()), cy = Math.round((y - a.workspace.getTop()) / ch());
            int nx = item.x, ny = item.y, nw = item.w, nh = item.h;
            if (side == 0) { nx = Math.min(cx, item.x + item.w - 1); nw = item.x + item.w - nx; }
            if (side == 1) { ny = Math.min(cy, item.y + item.h - 1); nh = item.y + item.h - ny; }
            if (side == 2) nw = Math.max(1, cx - item.x);
            if (side == 3) nh = Math.max(1, cy - item.y);
            if ((nx != item.x || ny != item.y || nw != item.w || nh != item.h) && a.store.free(item.page, nx, ny, nw, nh, item)) {
                item.at(item.page, nx, ny);
                item.w = nw;
                item.h = nh;
                Ui.tick(this);
                a.workspace.currentPage().requestLayout();
                invalidate();
            }
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) a.store.save();
        return true;
    }
}
