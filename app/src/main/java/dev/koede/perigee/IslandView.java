package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Chronometer;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The pill round the camera. It widens for something live, drops for a message and opens when tapped. */
@SuppressLint("ViewConstructor")
final class IslandView extends FrameLayout {
    interface Host {
        void openShade();
        /** The island is about to need this much room, or has finished shrinking to it. */
        void room(int w, int h);
    }

    static final int IDLE = 0, COMPACT = 1, PEEK = 2, OPEN = 3;

    private final Host host;
    private final Hub hub;
    private final Pill pill;
    private final ImageView bubble;
    private final GradientDrawable black = Ui.round(0xFF000000, 0);
    private final Spring w, h;
    private int state = IDLE, pillH, screenW;
    private Live shown, peek, second;
    private String shape = "";
    private boolean open;
    private View layer;
    private final Runnable changed = this::update;
    private final Hub.Flasher flasher = this::flash;
    private final Runnable endPeek = () -> { peek = null; update(); };

    IslandView(Context c, Host host) {
        super(c);
        this.host = host;
        hub = Hub.get(c);
        pillH = dp(30);
        screenW = c.getResources().getDisplayMetrics().widthPixels;
        pill = new Pill(c);
        pill.setBackground(black);
        pill.setClipToOutline(true);
        addView(pill, new LayoutParams(idleW(), pillH, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        bubble = new ImageView(c);
        bubble.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bubble.setBackground(Ui.round(0xFF000000, dp(40)));
        bubble.setClipToOutline(true);
        bubble.setVisibility(GONE);
        bubble.setOnClickListener(v -> swap());
        addView(bubble, new LayoutParams(pillH, pillH, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        w = new Spring(idleW(), 340, .74f, .5f, v -> size());
        h = new Spring(pillH, 340, .78f, .5f, v -> size());
        size();
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }
    private int idleW() { return dp(Prefs.islandWidth(getContext())); }

    /** Height of the camera cutout, so the resting pill covers it. */
    void setPill(int height, int screenWidth) {
        height = Math.max(dp(26), height);
        if (height == pillH && screenWidth == screenW) return;
        pillH = height;
        screenW = screenWidth;
        shape = "";
        LayoutParams b = (LayoutParams) bubble.getLayoutParams();
        b.width = b.height = pillH;
        bubble.requestLayout();
        update();
        w.set(w.target);
        h.set(h.target);
    }

    int state() { return state; }
    int pillHeight() { return pillH; }

    /** How far the resting pill stretches from the middle, so the status text can keep clear of it. */
    int reach(boolean right) {
        int half = (state == COMPACT ? idleW() + dp(84) : idleW()) / 2;
        return right && state == COMPACT && second != null ? half + dp(6) + pillH : half;
    }

    boolean hit(float x, float y) {
        int slack = dp(6);
        return x >= pill.getLeft() - slack && x <= pill.getRight() + slack && y <= pill.getBottom() + slack;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        hub.watch(changed, flasher);
        update();
    }

    @Override protected void onDetachedFromWindow() {
        hub.unwatch(changed, flasher);
        removeCallbacks(endPeek);
        super.onDetachedFromWindow();
    }

    void collapse() {
        if (!open) return;
        open = false;
        update();
    }

    private void flash(Live l) {
        if (open || !isShown()) return;
        peek = l;
        removeCallbacks(endPeek);
        postDelayed(endPeek, l.kind == Live.MESSAGE ? 4500 : 2600);
        shape = "";
        update();
    }

    private void swap() {
        if (second == null) return;
        String id = shown == null ? "" : shown.id;
        for (Live l : hub.lives) if (!l.id.equals(id)) { front = l.id; break; }
        Ui.tick(this);
        update();
    }

    private String front = "";

    private void update() {
        List<Live> all = new ArrayList<>(hub.lives);
        for (int i = 1; i < all.size(); i++) if (all.get(i).id.equals(front)) all.add(0, all.remove(i));
        Live top = all.isEmpty() ? null : all.get(0);
        second = all.size() > 1 ? all.get(1) : null;
        if (open && (top == null || shown != null && !top.same(shown))) open = false;
        int next = open ? OPEN : peek != null ? PEEK : top != null ? COMPACT : IDLE;
        Live l = next == PEEK ? peek : top;
        String now = next + ":" + (l == null ? "" : l.shape());
        boolean grew = next != state;
        shown = next == PEEK ? shown : top;
        if (!now.equals(shape)) {
            shape = now;
            state = next;
            View v = l == null ? null : next == OPEN ? openView(l) : next == PEEK ? peekView(l) : compactView(l);
            show(v, l, grew);
        } else if (layer != null) refreshIn(layer, l);
        boolean twin = second != null && state == COMPACT;
        if (twin) {
            bubble.setImageDrawable(second.icon);
            bubble.setImageTintList(second.glyph ? ColorStateList.valueOf(second.color) : null);
            int p = dp(5);
            bubble.setPadding(p, p, p, p);
            bubble.setContentDescription("Show " + second.title);
        }
        if (twin != (bubble.getVisibility() == VISIBLE)) {
            bubble.setVisibility(twin ? VISIBLE : GONE);
            if (layer != null) host.room(layer.getLayoutParams().width + 2 * (pillH + dp(16)), pillH + dp(12));
            if (twin) {
                bubble.setScaleX(.3f);
                bubble.setScaleY(.3f);
                bubble.animate().scaleX(1).scaleY(1).setDuration(220);
            }
        }
        setContentDescription(l == null ? "Island" : l.title + ", " + l.text);
    }

    private void show(View v, Live l, boolean grew) {
        int tw = idleW(), th = pillH;
        if (state == COMPACT) tw = idleW() + dp(84);
        if (state == PEEK && l.kind != Live.MESSAGE) tw = idleW() + dp(176);
        if (state == PEEK && l.kind == Live.MESSAGE || state == OPEN) {
            tw = Math.min(screenW - dp(20), dp(420));
            v.measure(MeasureSpec.makeMeasureSpec(tw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            th = v.getMeasuredHeight();
        }
        View old = layer;
        layer = v;
        if (old != null) old.animate().alpha(0).setDuration(90).withEndAction(() -> pill.removeView(old));
        if (v != null) {
            pill.addView(v, new LayoutParams(tw, state >= PEEK && th > pillH ? LayoutParams.WRAP_CONTENT : th, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            v.setAlpha(0);
            v.animate().alpha(1).setStartDelay(grew ? 70 : 0).setDuration(170);
            if (grew) {
                v.setScaleX(.9f);
                v.setScaleY(.9f);
                v.animate().scaleX(1).scaleY(1);
            }
        }
        int extra = state == COMPACT ? 2 * (pillH + dp(10)) : 0;
        int rw = tw + extra + dp(12), rh = th + dp(12);
        host.room(Math.max(rw, Math.round(w.value) + dp(12)), Math.max(rh, Math.round(h.value) + dp(12)));
        Runnable settled = () -> host.room(rw, rh);
        w.to(tw, w.velocity, settled);
        h.to(th, h.velocity, settled);
    }

    private void size() {
        if (h == null || w == null) return;
        LayoutParams p = (LayoutParams) pill.getLayoutParams();
        p.width = Math.max(pillH, Math.round(w.value));
        p.height = Math.max(dp(20), Math.round(h.value));
        black.setCornerRadius(Math.min(p.height / 2f, dp(34)));
        pill.setLayoutParams(p);
        bubble.setTranslationX(p.width / 2f + pillH / 2f + dp(6));
    }

    // ---- the three layouts ----

    private ImageView face(Live l, int size, float radius) {
        ImageView i = new ImageView(getContext());
        i.setImageDrawable(l.icon);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setTag("face");
        if (l.glyph) i.setImageTintList(ColorStateList.valueOf(l.color));
        else {
            i.setBackground(Ui.round(0xFF1C1C1E, radius));
            i.setClipToOutline(true);
        }
        i.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return i;
    }

    private TextView line(String s, float sp, int color, boolean strong) {
        TextView t = Ui.label(getContext(), s, sp, color);
        if (strong) Ui.medium(t);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private Chronometer clock(Live l, float sp) {
        Chronometer t = new Chronometer(getContext());
        t.setTextSize(sp);
        t.setTextColor(l.color == 0xFFFFFFFF ? 0xFFFFB84D : l.color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setFontFeatureSettings("tnum");
        t.setIncludeFontPadding(false);
        t.setCountDown(l.countDown);
        t.setBase(SystemClock.elapsedRealtime() + l.when - System.currentTimeMillis());
        t.start();
        return t;
    }

    private View compactView(Live l) {
        Context c = getContext();
        FrameLayout f = new FrameLayout(c);
        int s = pillH - dp(8);
        View face = face(l, s, dp(l.kind == Live.MEDIA ? 6 : 40));
        LayoutParams lp = new LayoutParams(s, s, Gravity.START | Gravity.CENTER_VERTICAL);
        lp.leftMargin = dp(7);
        f.addView(face, lp);
        View right;
        if (l.kind == Live.MEDIA) right = new Bars(c, l.color, l.playing);
        else if (l.when != 0) right = clock(l, 13);
        else if (l.max > 0) right = new Ring(c, l);
        else {
            right = Ui.icon(c, l.kind == Live.CALL ? R.drawable.ic_phone : l.kind == Live.NAV ? R.drawable.ic_navigation : R.drawable.ic_timer, l.kind == Live.CALL ? 0xFF7CE38B : l.color);
        }
        boolean words = right instanceof TextView;
        LayoutParams rp = new LayoutParams(words ? LayoutParams.WRAP_CONTENT : dp(20), words ? LayoutParams.WRAP_CONTENT : dp(20), Gravity.END | Gravity.CENTER_VERTICAL);
        rp.rightMargin = dp(words ? 9 : 11);
        f.addView(right, rp);
        return f;
    }

    private View peekView(Live l) {
        Context c = getContext();
        if (l.kind != Live.MESSAGE) {
            FrameLayout f = new FrameLayout(c);
            LinearLayout left = new LinearLayout(c);
            left.setGravity(Gravity.CENTER_VERTICAL);
            left.addView(face(l, dp(18), 0));
            TextView t = line(l.title, 13, 0xFFFFFFFF, true);
            t.setPadding(dp(7), 0, 0, 0);
            left.addView(t);
            LayoutParams a = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START);
            a.leftMargin = dp(13);
            f.addView(left, a);
            TextView v = line(l.text, 13, l.color, true);
            LayoutParams b = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
            b.rightMargin = dp(14);
            f.addView(v, b);
            return f;
        }
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), Math.max(dp(14), pillH - dp(2)), dp(18), dp(15));
        r.addView(face(l, dp(40), dp(20)));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, 0, 0);
        words.addView(line(l.title, 15, 0xFFFFFFFF, true));
        if (!l.text.isEmpty()) {
            TextView t = line(l.text, 14, 0xFFB9B9C0, false);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setPadding(0, dp(3), 0, 0);
            words.addView(t);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    private View openView(Live l) {
        Context c = getContext();
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), Math.max(dp(18), pillH + dp(4)), dp(18), dp(16));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(face(l, dp(54), dp(l.kind == Live.MEDIA ? 12 : 27)));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(14), 0, dp(8), 0);
        words.addView(line(l.title, 16, 0xFFFFFFFF, true));
        TextView sub = line(l.text, 14, 0xFFB9B9C0, false);
        sub.setPadding(0, dp(4), 0, 0);
        if (l.kind == Live.NAV) { sub.setSingleLine(false); sub.setMaxLines(2); }
        words.addView(sub);
        top.addView(words, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        if (l.kind == Live.MEDIA) top.addView(new Bars(c, l.color, l.playing), new LinearLayout.LayoutParams(dp(26), dp(24)));
        else if (l.when != 0) {
            Chronometer t = clock(l, 30);
            t.setTypeface(Ui.display(c));
            top.addView(t);
        }
        col.addView(top);
        if (l.kind == Live.MEDIA) {
            col.addView(mediaBar(c, l), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(28)));
            col.addView(mediaButtons(c, l, 0xFFFFFFFF));
        } else {
            if (l.max > 0) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(6));
                p.topMargin = dp(16);
                col.addView(new Track(c, l), p);
            }
            if (l.actions.length > 0) {
                LinearLayout row = new LinearLayout(c);
                for (int i = 0; i < Math.min(3, l.actions.length); i++) {
                    Notification.Action a = l.actions[i];
                    boolean end = l.kind == Live.CALL && i == 0 && l.actions.length > 1 || l.kind == Live.CALL && l.actions.length == 1;
                    boolean go = l.kind == Live.CALL && i == 1 && l.when == 0;
                    TextView b = Ui.button(c, a.title, end ? 0xFFE5484D : go ? 0xFF2F9E55 : 0xFF2A2A2E, 0xFFFFFFFF, () -> hub.send(a.actionIntent, null));
                    b.setSingleLine();
                    b.setEllipsize(TextUtils.TruncateAt.END);
                    b.setPadding(dp(8), 0, dp(8), 0);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1);
                    if (i > 0) p.leftMargin = dp(8);
                    row.addView(b, p);
                }
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                p.topMargin = dp(16);
                col.addView(row, p);
            }
        }
        return col;
    }

    static View mediaBar(Context c, Live l) { return new Track(c, l); }

    static LinearLayout mediaButtons(Context c, Live l, int color) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        int s = Ui.dp(c, 56);
        row.addView(Ui.iconButton(c, R.drawable.ic_skip_back, color, "Previous", () -> l.media.getTransportControls().skipToPrevious()), new LinearLayout.LayoutParams(s, s));
        ImageView play = Ui.iconButton(c, l.playing ? R.drawable.ic_pause : R.drawable.ic_play, color, l.playing ? "Pause" : "Play", () -> {
            if (l.playing) l.media.getTransportControls().pause(); else l.media.getTransportControls().play();
        });
        play.setScaleX(1.3f);
        play.setScaleY(1.3f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(s, s);
        p.leftMargin = p.rightMargin = Ui.dp(c, 18);
        row.addView(play, p);
        row.addView(Ui.iconButton(c, R.drawable.ic_skip_forward, color, "Next", () -> l.media.getTransportControls().skipToNext()), new LinearLayout.LayoutParams(s, s));
        return row;
    }

    private static void refreshIn(View v, Live l) {
        if (v instanceof Ring) ((Ring) v).set(l);
        if (v instanceof Track) ((Track) v).set(l);
        if (v instanceof ImageView && "face".equals(v.getTag()) && l != null) ((ImageView) v).setImageDrawable(l.icon);
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) refreshIn(((android.view.ViewGroup) v).getChildAt(i), l);
    }

    // ---- touch ----

    private void tapped() {
        Ui.tick(this);
        if (state == IDLE) host.openShade();
        else if (state == COMPACT) { open = true; update(); }
        else if (state == PEEK) {
            Live l = peek;
            removeCallbacks(endPeek);
            endPeek.run();
            if (l.kind == Live.MESSAGE && hub.send(l.open, null)) hub.cancel(l.id);
        } else if (shown != null) {
            Live l = shown;
            collapse();
            if (!hub.send(l.open, null) && l.media != null) {
                android.content.Intent i = getContext().getPackageManager().getLaunchIntentForPackage(l.media.getPackageName());
                if (i != null) getContext().startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }
    }

    private void flung(float dx, float dy) {
        Ui.log("island swipe " + dx + "," + dy + " state=" + state);
        if (Math.abs(dx) > Math.abs(dy)) {
            if (state == PEEK) { removeCallbacks(endPeek); endPeek.run(); }
            else if (second != null) swap();
            else if (shown != null) { open = false; Ui.tick(this); hub.dismissLive(shown); }
        } else if (dy < 0) {
            if (state == OPEN) collapse();
            else if (state == PEEK) { removeCallbacks(endPeek); endPeek.run(); }
        } else if (state != OPEN) host.openShade();
    }

    private final class Pill extends FrameLayout {
        private final int slop;
        private float x0, y0;
        private boolean moved;
        private final GestureDetector taps;

        Pill(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapUp(MotionEvent e) { tapped(); return true; }
                @Override public void onLongPress(MotionEvent e) { Ui.buzz(Pill.this); host.openShade(); }
            });
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); moved = false; }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > slop * 1.5) return true;
            return false;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); moved = false; }
            float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
            if (!moved && e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.hypot(dx, dy) > slop * 2.2) { moved = true; flung(dx, dy); }
            if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) Ui.log("island touch taken away");
            if (!moved) taps.onTouchEvent(e);
            return true;
        }
    }

    // ---- small drawings ----

    /** Four bars that move while music plays. */
    private static final class Bars extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean on;

        Bars(Context c, int color, boolean on) {
            super(c);
            p.setColor(color);
            this.on = on;
        }

        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight(), b = w / 7f;
            double t = SystemClock.uptimeMillis() / 1000.0;
            for (int i = 0; i < 4; i++) {
                double v = on ? .5 + .28 * Math.sin(t * (5.1 + i * 1.3) + i * 1.9) + .2 * Math.sin(t * (8.7 - i * .9) + i) : .2;
                float half = (float) (h * .46 * Math.max(.16, v)), x = i * 2 * b;
                k.drawRoundRect(x, h / 2 - half, x + b, h / 2 + half, b / 2, b / 2, p);
            }
            if (on && isShown()) postInvalidateDelayed(33);
        }

        @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) invalidate(); }
    }

    private static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Live l;

        Ring(Context c, Live l) {
            super(c);
            this.l = l;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Ui.dp(c, 3));
        }

        void set(Live n) { if (n != null) { l = n; invalidate(); } }

        @Override protected void onDraw(Canvas k) {
            float s = p.getStrokeWidth() / 2, w = getWidth() - s, h = getHeight() - s;
            p.setColor(0xFF3A3A3E);
            k.drawArc(s, s, w, h, 0, 360, false, p);
            p.setColor(l.color);
            k.drawArc(s, s, w, h, -90, 360f * l.progress / Math.max(1, l.max), false, p);
        }
    }

    /** A progress line. For media it can be dragged to seek. */
    private static final class Track extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Live l;
        private float seek = -1;

        Track(Context c, Live l) { super(c); this.l = l; }

        void set(Live n) { if (n != null) { l = n; invalidate(); } }

        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), y = getHeight() / 2f, r = Ui.dp(getContext(), seek >= 0 ? 4 : 2.5f), f;
            if (l.media != null) {
                long d = Hub.duration(l.media);
                f = d <= 0 ? 0 : Ui.clamp((float) Hub.position(l.media) / d, 0, 1);
                if (seek >= 0) f = seek;
                PlaybackState s = l.media.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING && isShown()) postInvalidateDelayed(500);
            } else f = (float) l.progress / Math.max(1, l.max);
            p.setColor(0x40FFFFFF);
            k.drawRoundRect(0, y - r, w, y + r, r, r, p);
            p.setColor(l.color);
            k.drawRoundRect(0, y - r, Math.max(2 * r, w * f), y + r, r, r, p);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (l.media == null || Hub.duration(l.media) <= 0) return false;
            PlaybackState s = l.media.getPlaybackState();
            if (s == null || (s.getActions() & PlaybackState.ACTION_SEEK_TO) == 0) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
            seek = Ui.clamp(e.getX() / getWidth(), 0, 1);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                l.media.getTransportControls().seekTo((long) (seek * Hub.duration(l.media)));
                seek = -1;
            } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) seek = -1;
            invalidate();
            return true;
        }
    }
}
