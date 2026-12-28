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

    Grip(HoleView hole) {
        this.hole = hole;
        android.content.SharedPreferences p = Look.get(hole.getContext());
        float dpi = HoleView.dpi(hole.getContext());
        on = p.getBoolean("magnet", true);
        start = 0.16f * dpi;
        hard = Math.max(1, p.getInt("fling_hard", 3)) * dpi;
    }

    /** From here on, sliding moves the hole. */
    void begin(float x, float y) {
        sx = x;
        sy = y;
        sliding = false;
        if (vt != null) vt.clear();
    }

    private void track(MotionEvent e) {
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

    /** The finger left. The fling's speed (px a second), or null when it was just let go. */
    float[] end(MotionEvent e) {
        float[] v = null;
        if (on && vt != null) {
            // no point added for a cancelled touch: its position can't be trusted
            if (e.getActionMasked() == MotionEvent.ACTION_UP) track(e);
            vt.computeCurrentVelocity(1000);
            float vx = vt.getXVelocity(), vy = vt.getYVelocity();
            if (sliding && Math.hypot(vx, vy) >= hard) v = new float[]{vx, vy};
        }
        if (vt != null) vt.recycle();
        vt = null;
        return v;
    }

    boolean slid() { return sliding; }
}
