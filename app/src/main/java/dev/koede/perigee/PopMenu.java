package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The little menu that opens next to whatever was long-pressed. */
@SuppressLint("ViewConstructor")
final class PopMenu extends FrameLayout {
    private final LinearLayout list;
    private final ScrollView box;
    private final Runnable close;

    PopMenu(Context c, Runnable close) {
        super(c);
        this.close = close;
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 6);
        list.setPadding(p, p, p, p);
        box = new ScrollView(c);
        box.setVerticalScrollBarEnabled(false);
        box.setBackground(Ui.round(Ui.panel(c), Ui.dp(c, 22)));
        box.setElevation(Ui.dp(c, 10));
        box.setClipToOutline(true);
        box.addView(list);
        addView(box, new LayoutParams(Ui.dp(c, 232), -2));
    }

    PopMenu add(int icon, String text, Runnable r) { return add(getContext().getDrawable(icon), true, text, r); }

    PopMenu add(Drawable icon, boolean glyph, String text, Runnable r) {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 46));
        row.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        row.setBackground(Ui.press(c, 0, Ui.dp(c, 16)));
        ImageView i = new ImageView(c);
        i.setImageDrawable(icon);
        if (glyph) i.setImageTintList(ColorStateList.valueOf(Ui.accent(c)));
        int s = Ui.dp(c, glyph ? 20 : 26);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(s, s);
        ip.leftMargin = Ui.dp(c, glyph ? 3 : 0);
        ip.rightMargin = Ui.dp(c, glyph ? 15 : 12);
        row.addView(i, ip);
        TextView t = Ui.label(c, text, 15, Ui.text(c));
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> { close.run(); r.run(); });
        list.addView(row);
        return this;
    }

    PopMenu line() {
        View v = new View(getContext());
        v.setBackgroundColor(Ui.alpha(Ui.text(getContext()), .1f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(getContext(), 1));
        p.setMargins(Ui.dp(getContext(), 12), Ui.dp(getContext(), 4), Ui.dp(getContext(), 12), Ui.dp(getContext(), 4));
        list.addView(v, p);
        return this;
    }

    /** Opens above or below the anchor, whichever has more room. */
    void at(RectF anchor, int width, int height, int top, int bottom) {
        int gap = Ui.dp(getContext(), 10), side = Ui.dp(getContext(), 12);
        boolean below = height - bottom - anchor.bottom >= anchor.top - top;
        int room = (int) (below ? height - bottom - anchor.bottom : anchor.top - top) - 2 * gap;
        box.measure(MeasureSpec.makeMeasureSpec(Ui.dp(getContext(), 232), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(Ui.dp(getContext(), 160), room), MeasureSpec.AT_MOST));
        LayoutParams p = (LayoutParams) box.getLayoutParams();
        p.height = box.getMeasuredHeight();
        p.leftMargin = (int) Ui.clamp(anchor.centerX() - p.width / 2f, side, width - side - p.width);
        p.topMargin = (int) (below ? anchor.bottom + gap : Math.max(top, anchor.top - gap - p.height));
        box.setLayoutParams(p);
        box.setPivotX(anchor.centerX() - p.leftMargin);
        box.setPivotY(below ? 0 : p.height);
        box.setScaleX(.82f);
        box.setScaleY(.82f);
        box.setAlpha(0);
        box.animate().scaleX(1).scaleY(1).alpha(1).setDuration(150);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) close.run();
        return true;
    }
}
