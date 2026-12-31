package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Environment;
import android.os.StatFs;
import android.provider.AlarmClock;
import android.content.Intent;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.TextView;
import android.view.Gravity;

import java.util.Date;

/** The built-in tiles. Anything else on the home screen is a normal Android widget. */
final class Tiles {
    static View make(HomeActivity a, Item i) {
        if (i.key.equals("clock")) return new Clock(a);
        if (i.key.equals("phone")) return new Phone(a);
        TextView t = Ui.label(a, i.title.isEmpty() ? "Tap to write a note" : i.title, 15, i.title.isEmpty() ? Ui.dim(a) : Ui.text(a));
        t.setGravity(Gravity.TOP | Gravity.START);
        t.setLineSpacing(Ui.dp(a, 3), 1);
        int p = Ui.dp(a, 16), m = Ui.dp(a, 6);
        t.setPadding(p + m, p + m, p + m, p + m);
        t.setBackground(new android.graphics.drawable.InsetDrawable(Ui.round(Ui.alpha(Ui.panel(a), .72f), Ui.dp(a, 24)), m));
        t.setOnClickListener(v -> a.editNote(i));
        return t;
    }

    static abstract class Live extends View {
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                refresh();
                invalidate();
                long now = System.currentTimeMillis();
                postDelayed(this, 60_000 - now % 60_000 + 20);
            }
        };

        Live(Context c) { super(c); }
        abstract void refresh();
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); tick.run(); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }
        @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE && isAttachedToWindow()) { refresh(); invalidate(); } }
    }

    @SuppressLint("ViewConstructor")
    static final class Clock extends Live {
        private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private String time = "", date = "";

        Clock(HomeActivity a) {
            super(a);
            big.setTypeface(Ui.display(a));
            big.setFontFeatureSettings("tnum");
            big.setColor(0xFFFFFFFF);
            big.setShadowLayer(Ui.dp(a, 10), 0, Ui.dp(a, 2), 0x60000000);
            small.setTypeface(Ui.display(a));
            small.setColor(0xFFFFFFFF);
            small.setShadowLayer(Ui.dp(a, 4), 0, Ui.dp(a, 1), 0x90000000);
            setOnClickListener(v -> { try { a.startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS)); } catch (RuntimeException ignored) { } });
        }

        @Override void refresh() {
            Context c = getContext();
            java.util.Locale l = getResources().getConfiguration().getLocales().get(0);
            Date now = new Date();
            time = DateFormat.format(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", now).toString();
            date = DateFormat.format(DateFormat.getBestDateTimePattern(l, "EEEEMMMMd"), now).toString();
            AlarmManager.AlarmClockInfo n = c.getSystemService(AlarmManager.class).getNextAlarmClock();
            if (n != null && n.getTriggerTime() - now.getTime() < 24 * 3600_000L)
                date += ". Alarm at " + DateFormat.getTimeFormat(c).format(new Date(n.getTriggerTime()));
            setContentDescription(time + ", " + date);
        }

        @Override protected void onDraw(Canvas k) {
            float h = getHeight(), x = Ui.dp(getContext(), 14), room = getWidth() - 2 * x;
            small.setTextSize(Ui.dp(getContext(), 19));
            if (small.measureText(date) > room) small.setTextSize(small.getTextSize() * room / small.measureText(date));
            float size = Math.min((h - small.getTextSize() * 1.9f) * 1.12f, Ui.dp(getContext(), 150));
            big.setTextSize(size);
            float w = big.measureText(time);
            if (w > room) big.setTextSize(size * room / w);
            float cap = big.getTextSize() * .72f, block = cap + small.getTextSize() * 1.75f, y = (h - block) / 2 + cap;
            k.drawText(time, x - big.getTextSize() * .03f, y, big);
            k.drawText(date, x, y + small.getTextSize() * 1.6f, small);
        }
    }

    @SuppressLint("ViewConstructor")
    static final class Phone extends Live {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] name = {"Battery", "Storage", "Memory"}, value = {"", "", ""};
        private final float[] full = new float[3];

        Phone(HomeActivity a) {
            super(a);
            setOnClickListener(v -> { try { a.startActivity(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); } catch (RuntimeException ignored) { } });
        }

        private static String gb(double b) { return b >= 1e11 ? Math.round(b / 1e9) + " GB" : String.format(java.util.Locale.getDefault(), "%.1f GB", b / 1e9); }

        @Override void refresh() {
            int b = Math.max(0, Hub.get(getContext()).battery);
            full[0] = b / 100f;
            value[0] = b + "%";
            StatFs s = new StatFs(Environment.getDataDirectory().getPath());
            full[1] = 1 - (float) s.getAvailableBytes() / s.getTotalBytes();
            value[1] = gb(s.getAvailableBytes()) + " free";
            ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
            getContext().getSystemService(ActivityManager.class).getMemoryInfo(m);
            full[2] = 1 - (float) m.availMem / m.totalMem;
            value[2] = gb(m.availMem) + " free";
            setContentDescription("Battery " + value[0] + ", storage " + value[1] + ", memory " + value[2]);
        }

        @Override protected void onDraw(Canvas k) {
            Context c = getContext();
            float m = Ui.dp(c, 6), pad = Ui.dp(c, 16), w = getWidth(), h = getHeight(), r = Ui.dp(c, 24);
            p.setColor(Ui.alpha(Ui.panel(c), .72f));
            k.drawRoundRect(m, m, w - m, h - m, r, r, p);
            float row = (h - 2 * m - pad) / 3, ts = Math.min(Ui.dp(c, 13), row * .4f), bar = Math.max(Ui.dp(c, 3), row * .1f);
            boolean names = w > Ui.dp(c, 130);
            for (int i = 0; i < 3; i++) {
                float used = ts * 1.55f + bar, y = m + pad / 2 + row * i + (row - used) / 2 + ts, x = m + pad, e = w - m - pad;
                p.setTextSize(ts);
                p.setColor(Ui.dim(c));
                p.setTextAlign(Paint.Align.LEFT);
                if (names) k.drawText(name[i], x, y, p);
                String v = names && p.measureText(name[i] + "  " + value[i]) > e - x ? value[i].replace(" free", "") : value[i];
                p.setColor(Ui.text(c));
                p.setTextAlign(names ? Paint.Align.RIGHT : Paint.Align.LEFT);
                k.drawText(v, names ? e : x, y, p);
                float t = y + ts * .55f;
                p.setColor(Ui.alpha(Ui.text(c), .16f));
                k.drawRoundRect(x, t, e, t + bar, bar, bar, p);
                p.setColor(i == 0 && full[0] < .16f ? Ui.warm(c) : Ui.accent(c));
                k.drawRoundRect(x, t, x + Math.max(bar, (e - x) * full[i]), t + bar, bar, bar, p);
            }
        }
    }
}
