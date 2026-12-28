package com.blackhole.app;

/** The hole on an invisible leash: drawn to your finger, trailing a little behind it. Plain math, no Android. */
final class Magnet {
    /** The hole's distance from the middle of the screen, and its speed (px, px a second). */
    float x, y, vx, vy;
    /** 0 = left alone, 1 = fully in your finger's grip. */
    float grip;
    boolean on;
    private final float behind, pull;
    private float fx, fy, lastX, lastY, fvx, fvy;

    /** behind = how far it trails (px), pull = how eagerly it follows (1 normally). */
    Magnet(float behind, float pull) {
        this.behind = behind;
        this.pull = 9f * (float) Math.sqrt(Math.max(0.05f, pull));
    }

    /** Where the finger is, measured from the middle of the screen. */
    void finger(float x, float y) {
        fx = x;
        fy = y;
        if (!on) { on = true; lastX = x; lastY = y; }
    }

    void step(float dt) {
        if (!on || dt <= 0) return;
        grip += (1 - grip) * Math.min(1, dt * 5);
        float k = Math.min(1, dt * 18);
        fvx += ((fx - lastX) / dt - fvx) * k;
        fvy += ((fy - lastY) / dt - fvy) * k;
        lastX = fx;
        lastY = fy;
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float d = dt / n;
        for (int i = 0; i < n; i++) {
            float dx = x - fx, dy = y - fy, far = (float) Math.hypot(dx, dy);
            float ax = 0, ay = 0;
            if (far > behind) {   // the leash is taut: pulled to the spot just behind the finger
                ax = pull * pull * (fx + dx / far * behind - x);
                ay = pull * pull * (fy + dy / far * behind - y);
            }
            else if (far > 1) {   // too close while you're moving: it falls back to its place behind you
                float go = Math.min(1, (float) Math.hypot(fvx, fvy) / Math.max(1, behind * 1.2f)) * pull * pull * 0.6f;
                ax = go * (fx + dx / far * behind - x);
                ay = go * (fy + dy / far * behind - y);
            }
            ax += 2 * pull * (fvx * 0.85f - vx);
            ay += 2 * pull * (fvy * 0.85f - vy);
            vx += ax * d;
            vy += ay * d;
            x += vx * d;
            y += vy * d;
        }
    }

    /** Where a fling from (px, py) in direction (dx, dy) meets the edge of the screen, m short of it. */
    static float[] exit(float px, float py, float dx, float dy, float w, float h, float m) {
        px = Math.max(m, Math.min(w - m, px));
        py = Math.max(m, Math.min(h - m, py));
        float len = Math.max(1e-6f, (float) Math.hypot(dx, dy));
        dx /= len;
        dy /= len;
        float tx = dx > 1e-4f ? (w - m - px) / dx : dx < -1e-4f ? (m - px) / dx : Float.MAX_VALUE;
        float ty = dy > 1e-4f ? (h - m - py) / dy : dy < -1e-4f ? (m - py) / dy : Float.MAX_VALUE;
        float t = Math.max(0, Math.min(tx, ty));
        return new float[]{px + dx * t, py + dy * t};
    }

    /** Share of the way to the tiny hole at u = 0..1: keeps the speed of your fling, then speeds up. */
    static float flight(float u, float keep) {
        u = Math.max(0, Math.min(1, u));
        keep = Math.max(0.15f, Math.min(1, keep));
        return keep * u + (1 - keep) * u * u;
    }
}
