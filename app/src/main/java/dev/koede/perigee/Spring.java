package dev.koede.perigee;

import android.animation.ValueAnimator;
import android.view.Choreographer;

/** A damped spring that keeps its velocity when its target changes mid-flight. */
final class Spring implements Choreographer.FrameCallback {
    interface Tick { void at(float value); }

    float value, target, velocity;
    private final Tick tick;
    private final float stiffness, friction, rest;
    private Runnable onRest;
    private boolean running;
    private long last;

    /** damping 1 settles without overshoot; lower values bounce. rest is the distance that counts as arrived. */
    Spring(float start, float stiffness, float damping, float rest, Tick tick) {
        value = target = start;
        this.stiffness = stiffness;
        this.friction = (float) (2 * damping * Math.sqrt(stiffness));
        this.rest = rest;
        this.tick = tick;
    }

    void to(float t) { to(t, velocity, null); }

    void to(float t, float v, Runnable done) {
        target = t;
        velocity = v;
        onRest = done;
        if (!ValueAnimator.areAnimatorsEnabled()) { finish(); return; }
        if (!running) {
            running = true;
            last = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    void set(float v) {
        stop();
        value = target = v;
        velocity = 0;
        tick.at(v);
    }

    void stop() {
        running = false;
        onRest = null;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    boolean running() { return running; }

    private void finish() {
        running = false;
        value = target;
        velocity = 0;
        tick.at(value);
        Runnable r = onRest;
        onRest = null;
        if (r != null) r.run();
    }

    @Override public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0 ? 1 / 120f : Math.min((now - last) / 1e9f, .3f);
        last = now;
        // small fixed steps keep real time even when frames arrive late
        int steps = Math.max(1, (int) Math.ceil(dt * 480));
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            velocity += (stiffness * (target - value) - friction * velocity) * h;
            value += velocity * h;
        }
        if (Math.abs(target - value) < rest && Math.abs(velocity) < rest * 12) { finish(); return; }
        tick.at(value);
        if (running) Choreographer.getInstance().postFrameCallback(this);
    }
}
