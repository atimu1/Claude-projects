package com.blackhole.app;

import android.view.MotionEvent;
import android.view.VelocityTracker;

/** Reads a finger that slides and maybe flings the hole. */
final class Grip {
    private final HoleView hole;
    private final boolean on;
    private final float start, hard;
    private VelocityTracker vt;
    private float sx, sy;
    private boolean sliding;
    private final boolean curves;
    private final float dpi;
    private final float[] xs = new float[64], ys = new float[64];
    private final long[] ts = new long[64];
    private int count;

    Grip(HoleView hole) {
        this.hole = hole;
        android.content.SharedPreferences p = Look.get(hole.getContext());
        dpi = HoleView.dpi(hole.getContext());
        curves = p.getBoolean("curve", true);
        on = p.getBoolean("magnet", true);
        start = 0.16f * dpi;
        hard = Math.max(1, p.getInt("fling_hard", 3)) * dpi;
    }

    /** From here on, sliding moves the hole. */
    void begin(float x, float y) {
        sx = x;
        sy = y;
        sliding = false;
        count = 0;
        if (vt != null) vt.clear();
    }

    private void note(float x, float y, long t) {
        if (count == xs.length) {
            System.arraycopy(xs, 1, xs, 0, count - 1);
            System.arraycopy(ys, 1, ys, 0, count - 1);
            System.arraycopy(ts, 1, ts, 0, count - 1);
            count--;
        }
        xs[count] = x;
        ys[count] = y;
        ts[count++] = t;
    }

    /** The radius of the curve the finger was drawing as it let go (+ = clockwise), or 0 when it went straight. */
    private float curve(long now) {
        if (!curves) return 0;
        int from = 0;
        while (from < count && now - ts[from] > 200) from++;
        int n = count - from;
        if (n < 4) return 0;
        float[] a = new float[n], b = new float[n];
        System.arraycopy(xs, from, a, 0, n);
        System.arraycopy(ys, from, b, 0, n);
        float[] t = Magnet.turn(a, b, n, 0.07f * dpi);
        if (Math.abs(t[0]) < 0.45f) return 0;   // under about 25 degrees it was meant to be straight
        float r = Math.max(0.5f * dpi, Math.min(1.5f * dpi, t[1] / Math.abs(t[0])));
        return Math.signum(t[0]) * r;
    }

    private void track(MotionEvent e) {
        float ox = e.getRawX() - e.getX(), oy = e.getRawY() - e.getY();
        for (int i = 0; i < e.getHistorySize(); i++) note(e.getHistoricalX(i) + ox, e.getHistoricalY(i) + oy, e.getHistoricalEventTime(i));
        note(e.getRawX(), e.getRawY(), e.getEventTime());
        if (vt == null) vt = VelocityTracker.obtain();
        MotionEvent c = MotionEvent.obtain(e);
        c.setLocation(e.getRawX(), e.getRawY());
        vt.addMovement(c);
        c.recycle();
    }

    void move(MotionEvent e) {
        if (!on) return;
        track(e);
        float x = e.getRawX(), y = e.getRawY();
        if (!sliding && Math.hypot(x - sx, y - sy) > start) sliding = true;
        if (sliding) hole.finger(x, y);
    }

    /** The finger left. {speed x, speed y (px a second), curve radius or 0}, or null when it was just let go. */
    float[] end(MotionEvent e) {
        float[] v = null;
        if (on && vt != null) {
            // no point added for a cancelled touch: its position can't be trusted
            if (e.getActionMasked() == MotionEvent.ACTION_UP) track(e);
            vt.computeCurrentVelocity(1000);
            float vx = vt.getXVelocity(), vy = vt.getYVelocity();
            if (sliding && Math.hypot(vx, vy) >= hard) v = new float[]{vx, vy, curve(e.getEventTime())};
        }
        if (vt != null) vt.recycle();
        vt = null;
        return v;
    }

    boolean slid() { return sliding; }
}
