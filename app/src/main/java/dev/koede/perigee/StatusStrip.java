package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.service.notification.StatusBarNotification;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Time and waiting notifications on the left of the island, connection and battery on the right. */
@SuppressLint("ViewConstructor")
final class StatusStrip extends Tiles.Live {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private String time = "";
    private boolean wifi, cell;
    private final List<Drawable> small = new ArrayList<>();
    int left, right, middle, leftOf, rightOf;

    StatusStrip(HomeActivity a) {
        super(a);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setShadowLayer(Ui.dp(a, 3), 0, Ui.dp(a, 1), 0x90000000);
    }

    @Override void refresh() {
        Context c = getContext();
        time = DateFormat.format(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", new Date()).toString();
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = m.getNetworkCapabilities(m.getActiveNetwork());
        wifi = n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        cell = !wifi && n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        small.clear();
        Set<String> seen = new HashSet<>();
        for (StatusBarNotification s : Hub.get(c).notifs) {
            if (small.size() == 4 || !s.isClearable() || s.getNotification().extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION) || !seen.add(s.getPackageName())) continue;
            try {
                Icon i = s.getNotification().getSmallIcon();
                Drawable d = i == null ? null : i.loadDrawable(c);
                if (d != null) { d = d.mutate(); d.setTint(0xFFFFFFFF); small.add(d); }
            } catch (RuntimeException ignored) { }
        }
    }

    @Override protected void onDraw(Canvas k) {
        Context c = getContext();
        float y = middle, x = left + Ui.dp(c, 22), ts = Ui.dp(c, 14.5f);
        p.setTextSize(ts);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        float base = y - (p.ascent() + p.descent()) / 2;
        k.drawText(time, x, base, p);
        x += p.measureText(time) + Ui.dp(c, 8);
        int s = Ui.dp(c, 16);
        float stop = getWidth() / 2f - leftOf - Ui.dp(c, 6), start = getWidth() / 2f + rightOf + Ui.dp(c, 6);
        for (Drawable d : small) {
            if (x + s > stop) break;
            d.setBounds((int) x, (int) (y - s / 2f), (int) x + s, (int) (y + s / 2f));
            d.draw(k);
            x += s + Ui.dp(c, 4);
        }
        Hub h = Hub.get(c);
        float e = getWidth() - right - Ui.dp(c, 22), bw = Ui.dp(c, 23), bh = Ui.dp(c, 12);
        r.set(e - bw, y - bh / 2, e, y + bh / 2);
        p.setColor(0x59FFFFFF);
        k.drawRoundRect(r, bh * .36f, bh * .36f, p);
        int b = Math.max(0, h.battery);
        k.save();
        k.clipRect(r.left, r.top, r.left + bw * b / 100f, r.bottom);
        p.setColor(h.charging ? 0xFF7CE38B : b <= 15 ? Ui.warm(c) : 0xFFFFFFFF);
        k.drawRoundRect(r, bh * .36f, bh * .36f, p);
        k.restore();
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTextSize(Ui.dp(c, 13));
        String t = b + "%";
        float tx = r.left - Ui.dp(c, 5);
        if (tx - p.measureText(t) < start) return;
        k.drawText(t, tx, y - (p.ascent() + p.descent()) / 2, p);
        tx -= p.measureText(t) + Ui.dp(c, 9);
        if (tx - Ui.dp(c, 20) < start) return;
        if (wifi) {
            float cy = y + Ui.dp(c, 5.5f), u = Ui.dp(c, 4);
            float cx = tx - 2.6f * u;
            k.drawCircle(cx, cy, u * .42f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Ui.dp(c, 1.8f));
            for (int i = 1; i <= 2; i++) {
                float q = u * 1.35f * i;
                k.drawArc(cx - q, cy - q, cx + q, cy + q, -135, 90, false, p);
            }
            p.setStyle(Paint.Style.FILL);
        } else if (cell) {
            for (int i = 0; i < 4; i++) {
                float bx = tx - Ui.dp(c, 15) + i * Ui.dp(c, 4), hh = Ui.dp(c, 4 + 2.4f * i);
                k.drawRoundRect(bx, y + Ui.dp(c, 5.5f) - hh, bx + Ui.dp(c, 2.6f), y + Ui.dp(c, 5.5f), 2, 2, p);
            }
        }
    }
}
