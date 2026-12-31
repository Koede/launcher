package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetHostView;
import android.os.Bundle;
import android.util.SizeF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import java.util.ArrayList;

/** Holds a widget or tile and notices a long press even when the content handles touches itself. */
@SuppressLint("ViewConstructor")
final class WidgetBox extends FrameLayout {
    private final Runnable held;
    private boolean fired;
    private float x0, y0;
    private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private final Runnable check = this::fire;

    WidgetBox(HomeActivity a, View content, Runnable held) {
        super(a);
        this.held = held;
        if (content.getParent() != null) ((android.view.ViewGroup) content.getParent()).removeView(content);
        addView(content, new LayoutParams(-1, -1));
    }

    private void fire() {
        fired = true;
        Ui.buzz(this);
        held.run();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                fired = false;
                x0 = e.getX();
                y0 = e.getY();
                postDelayed(check, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > slop) removeCallbacks(check);
                break;
            default:
                removeCallbacks(check);
        }
        return fired;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE && Math.hypot(e.getX() - x0, e.getY() - y0) > slop || a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) removeCallbacks(check);
        return true;
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(check); super.onDetachedFromWindow(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (!(getChildAt(0) instanceof AppWidgetHostView) || w == 0 || h == 0) return;
        AppWidgetHostView v = (AppWidgetHostView) getChildAt(0);
        float d = getResources().getDisplayMetrics().density;
        post(() -> {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    ArrayList<SizeF> s = new ArrayList<>();
                    s.add(new SizeF(w / d, h / d));
                    v.updateAppWidgetSize(new Bundle(), s);
                } else v.updateAppWidgetSize(null, (int) (w / d), (int) (h / d), (int) (w / d), (int) (h / d));
            } catch (RuntimeException ignored) { }
        });
    }
}
