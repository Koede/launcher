package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.content.pm.ShortcutInfo;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

/** An app, shortcut or folder: one icon with its name under it. */
@SuppressLint("ViewConstructor")
final class Cell extends View {
    final Item item;
    private final int icon;
    private final boolean label;
    private Bitmap bitmap;
    private Bitmap[] minis = {};
    private String name = "";
    private int count;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private boolean target;

    Cell(Context c, Item item, boolean label) {
        super(c);
        this.item = item;
        this.label = label;
        icon = Ui.dp(c, Prefs.iconDp(c));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(Ui.dp(c, 12) * Math.min(1.3f, getResources().getConfiguration().fontScale));
        text.setColor(0xFFFFFFFF);
        text.setShadowLayer(Ui.dp(c, 3), 0, Ui.dp(c, 1), 0xB0000000);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(true);
        load();
    }

    private static Bitmap shortcutIcon(Context c, Item i, int size) {
        ShortcutInfo s = AppRepo.get(c).shortcut(i);
        Drawable d = null;
        try { if (s != null) d = AppRepo.get(c).launcher.getShortcutIconDrawable(s, c.getResources().getDisplayMetrics().densityDpi); }
        catch (RuntimeException ignored) { }
        return AppRepo.draw(c, d == null ? c.getPackageManager().getDefaultActivityIcon() : d, size, Prefs.tinted(c));
    }

    static Bitmap picture(Context c, Item i, int size) {
        if (i.type == Item.SHORTCUT) return shortcutIcon(c, i, size);
        AppRepo.App a = AppRepo.get(c).apps.get(i.key);
        return a == null ? null : a.icon;
    }

    static String nameOf(Context c, Item i) {
        if (i.type == Item.APP) {
            AppRepo.App a = AppRepo.get(c).apps.get(i.key);
            return i.title.isEmpty() ? a == null ? "" : a.label : i.title;
        }
        return i.type == Item.FOLDER && i.title.isEmpty() ? "Folder" : i.title;
    }

    void load() {
        Context c = getContext();
        name = nameOf(c, item);
        if (item.type == Item.FOLDER) {
            minis = new Bitmap[Math.min(4, item.children.size())];
            for (int n = 0; n < minis.length; n++) minis[n] = picture(c, item.children.get(n), icon);
        } else bitmap = picture(c, item, icon);
        counts();
        invalidate();
    }

    void counts() {
        Hub h = Hub.get(getContext());
        int n = 0;
        if (item.type == Item.APP) n = h.counts.getOrDefault(AppRepo.pkg(item.key), 0);
        for (Item k : item.children) if (k.type == Item.APP) n += h.counts.getOrDefault(AppRepo.pkg(k.key), 0);
        if (n != count) { count = n; invalidate(); }
        setContentDescription(name + (item.type == Item.FOLDER ? ", folder of " + item.children.size() : "") + (count > 0 ? ", " + count + " notifications" : ""));
    }

    /** Where the icon itself is, for menus and launch animations. */
    RectF iconRect() {
        float x = (getWidth() - icon) / 2f;
        float block = icon + (label ? Ui.dp(getContext(), 6) + text.getTextSize() : 0);
        float y = Math.max(0, (getHeight() - block) / 2f);
        return new RectF(x, y, x + icon, y + icon);
    }

    /** Lights up when something is about to be dropped onto it. */
    void target(boolean on) {
        if (target == on) return;
        target = on;
        animate().scaleX(on ? 1.14f : 1).scaleY(on ? 1.14f : 1).setDuration(130);
        invalidate();
    }

    @Override protected void onDraw(Canvas k) {
        RectF q = iconRect();
        Context c = getContext();
        if (item.type == Item.FOLDER || target) {
            paint.setColor(target ? Ui.alpha(Ui.accent(c), .55f) : Ui.alpha(Ui.panel(c), .5f));
            k.save();
            k.translate(q.left, q.top);
            k.drawPath(Ui.squircle(icon), paint);
            k.restore();
            paint.setColor(0xFF000000);
        }
        if (item.type == Item.FOLDER) {
            float pad = icon * .14f, gap = icon * .07f, s = (icon - 2 * pad - gap) / 2;
            for (int n = 0; n < minis.length; n++) {
                if (minis[n] == null) continue;
                float x = q.left + pad + (n % 2) * (s + gap), y = q.top + pad + (n / 2) * (s + gap);
                r.set(x, y, x + s, y + s);
                k.drawBitmap(minis[n], null, r, paint);
            }
        } else if (bitmap != null) k.drawBitmap(bitmap, null, q, paint);
        if (label) {
            CharSequence s = TextUtils.ellipsize(name, text, getWidth() - Ui.dp(c, 4), TextUtils.TruncateAt.END);
            k.drawText(s, 0, s.length(), getWidth() / 2f, q.bottom + Ui.dp(c, 4) + text.getTextSize(), text);
        }
        if (count > 0) {
            String s = count > 99 ? "99" : String.valueOf(count);
            float h = Ui.dp(c, 19), w = Math.max(h, Ui.dp(c, 9) + s.length() * Ui.dp(c, 7));
            float right = q.right + Ui.dp(c, 5), top = q.top - Ui.dp(c, 5);
            r.set(right - w, top, right, top + h);
            paint.setColor(Ui.warm(c));
            k.drawRoundRect(r, h / 2, h / 2, paint);
            paint.setColor(0xFF1A1208);
            paint.setTextSize(Ui.dp(c, 11.5f));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            k.drawText(s, r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setColor(0xFF000000);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) animate().scaleX(.93f).scaleY(.93f).setDuration(80);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) animate().scaleX(1).scaleY(1).setDuration(160);
        return super.onTouchEvent(e);
    }
}
