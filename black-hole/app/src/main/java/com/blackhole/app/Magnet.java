package com.blackhole.app;

/** The hole on an invisible leash: drawn to your finger, trailing a little behind it. Plain math, no Android. */
final class Magnet {
    /** The hole's distance from the middle of the screen, and its speed (px, px a second). */
    float x, y, vx, vy;
    /** 0 = left alone, 1 = fully in your finger's grip. */
    float grip;
    boolean on;
    /** When you pause, it settles below your finger. */
    boolean below = true;
    /** How far from the middle it may be (px). */
    float maxX = Float.MAX_VALUE, maxY = Float.MAX_VALUE;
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
        float speed = (float) Math.hypot(fvx, fvy), calm = 1 - Math.min(1, speed / Math.max(1, behind * 1.4f));
        for (int i = 0; i < n; i++) {
            float dx = x - fx, dy = y - fy, far = (float) Math.hypot(dx, dy);
            if (far < 1) { dx = 0; dy = 1; far = 1; }
            // trailing behind while you move; swinging down like a pendulum as you pause
            float ux = dx / far, uy = dy / far + (below ? calm * 1.3f : 0);
            if (below && calm > 0.5f && uy < 0 && Math.abs(ux) < 0.2f) ux = ux < 0 ? -0.2f : 0.2f;   // around you, not through you
            float ul = Math.max(0.01f, (float) Math.hypot(ux, uy));
            float tx = Math.max(-maxX, Math.min(maxX, fx + ux / ul * behind)), ty = Math.max(-maxY, Math.min(maxY, fy + uy / ul * behind));
            float k2 = pull * pull * (far > behind ? 1 : 0.6f * (1 - calm) + (below ? 0.9f * calm : 0));
            float ax = k2 * (tx - x), ay = k2 * (ty - y);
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

    /**
     * How much a throw curved: {total turn in radians (+ = clockwise on screen), length of the path}.
     * Wobbles shorter than step are ignored.
     */
    static float[] turn(float[] xs, float[] ys, int n, float step) {
        float total = 0, len = 0, px = 0, py = 0, was = 0;
        boolean have = false, first = true;
        for (int i = 0; i < n; i++) {
            if (first) { px = xs[i]; py = ys[i]; first = false; continue; }
            float dx = xs[i] - px, dy = ys[i] - py, d = (float) Math.hypot(dx, dy);
            if (d < step) continue;
            float a = (float) Math.atan2(dy, dx);
            if (have) {
                float da = a - was;
                while (da > Math.PI) da -= 2 * (float) Math.PI;
                while (da < -Math.PI) da += 2 * (float) Math.PI;
                total += da;
            }
            was = a;
            have = true;
            len += d;
            px = xs[i];
            py = ys[i];
        }
        return new float[]{total, len};
    }

    /** A point u = 0..1 along part of a circle (sweep = how much, radians) from (px, py), setting off toward (dx, dy); r + = clockwise. */
    static float[] arc(float px, float py, float dx, float dy, float r, float sweep, float u) {
        float l = Math.max(1e-6f, (float) Math.hypot(dx, dy));
        dx /= l;
        dy /= l;
        double a = sweep * u * Math.signum(r);
        float cx = px - dy * r, cy = py + dx * r, ox = px - cx, oy = py - cy;
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[]{cx + ox * c - oy * s, cy + ox * s + oy * c, dx * c - dy * s, dx * s + dy * c};
    }

    /** Share of the way to the tiny hole at u = 0..1: keeps the speed of your fling, then speeds up. */
    static float flight(float u, float keep) {
        u = Math.max(0, Math.min(1, u));
        keep = Math.max(0.15f, Math.min(1, keep));
        return keep * u + (1 - keep) * u * u;
    }
}
