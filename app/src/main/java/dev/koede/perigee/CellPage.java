package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** One page of the grid. Children carry their Item as a tag. */
@SuppressLint("ViewConstructor")
final class CellPage extends ViewGroup {
    final int cols, rows;
    private final GestureDetector taps;
    private int[] hint;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    CellPage(Context c, int cols, int rows, HomeActivity home) {
        super(c);
        this.cols = cols;
        this.rows = rows;
        setClipChildren(false);
        setWillNotDraw(false);
        int side = Ui.dp(c, 10);
        setPadding(side, 0, side, 0);
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public void onLongPress(MotionEvent e) { Ui.buzz(CellPage.this); home.homeMenu(e.getRawX(), e.getRawY()); }
            @Override public boolean onDoubleTap(MotionEvent e) { home.lock(); return true; }
        });
    }

    float cw() { return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) cols; }
    float ch() { return getHeight() / (float) rows; }

    int[] cellAt(float x, float y) {
        int a = (int) Math.floor((x - getPaddingLeft()) / cw()), b = (int) Math.floor(y / ch());
        return new int[]{Math.max(0, Math.min(cols - 1, a)), Math.max(0, Math.min(rows - 1, b))};
    }

    View viewOf(Item i) {
        for (int n = 0; n < getChildCount(); n++) if (getChildAt(n).getTag() == i) return getChildAt(n);
        return null;
    }

    /** Outlines the cells a dragged item would land in. Null clears it. */
    void hint(int[] h) {
        if (java.util.Arrays.equals(h, hint)) return;
        hint = h;
        invalidate();
    }

    @Override protected void onDraw(Canvas k) {
        if (hint == null) return;
        float w = cw(), h = ch(), in = Ui.dp(getContext(), 4), r = Ui.dp(getContext(), 20);
        float x = getPaddingLeft() + hint[0] * w, y = hint[1] * h;
        p.setColor(Ui.alpha(Ui.accent(getContext()), .22f));
        k.drawRoundRect(x + in, y + in, x + hint[2] * w - in, y + hint[3] * h - in, r, r, p);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        float cw = (w - getPaddingLeft() - getPaddingRight()) / (float) cols, ch = h / (float) rows;
        for (int n = 0; n < getChildCount(); n++) {
            View v = getChildAt(n);
            Item i = (Item) v.getTag();
            v.measure(MeasureSpec.makeMeasureSpec(Math.round(cw * i.w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(ch * i.h), MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        for (int n = 0; n < getChildCount(); n++) {
            View v = getChildAt(n);
            Item i = (Item) v.getTag();
            int x = Math.round(getPaddingLeft() + i.x * cw()), y = Math.round(i.y * ch());
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return taps.onTouchEvent(e) || e.getActionMasked() == MotionEvent.ACTION_DOWN; }
}
