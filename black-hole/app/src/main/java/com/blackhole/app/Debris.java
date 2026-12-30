package com.blackhole.app;

import java.util.Random;

/** The screen crumbled into tiny squares, each flying on its own. Plain math, no Android. */
final class Debris {
    /** Squares per batch: four corners each, and a batch can't pass 65,536 corners. */
    static final int BATCH = 16000, MOST = 24000;
    final int cols, rows, count;
    final float cw, ch;
    final float[][] at, from;     // corner positions now, and where in the picture they come from
    final int[][] tint;
    final short[][] order;
    private final float[] seed;

    private static final float[] SIN = new float[4096];
    static { for (int i = 0; i < 4096; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2 / 4096); }
    /** x in turns, not radians. */
    private static float sin(float x) { return SIN[(int) ((x - Math.floor(x)) * 4096) & 4095]; }
    private static float cos(float x) { return sin(x + 0.25f); }

    Debris(int w, int h, float size) {
        float s = Math.max(size, (float) Math.sqrt((double) w * h / MOST));
        cols = Math.max(1, Math.round(w / s));
        rows = Math.max(1, Math.min(MOST / cols, Math.round(h / s)));
        cw = w / (float) cols;
        ch = h / (float) rows;
        count = cols * rows;
        int batches = (count + BATCH - 1) / BATCH;
        at = new float[batches][];
        from = new float[batches][];
        tint = new int[batches][];
        order = new short[batches][];
        Random r = new Random(11);
        seed = new float[count * 5];
        for (int i = 0; i < seed.length; i++) seed[i] = r.nextFloat();
        for (int b = 0; b < batches; b++) {
            int n = Math.min(BATCH, count - b * BATCH);
            at[b] = new float[n * 8];
            from[b] = new float[n * 8];
            tint[b] = new int[n * 4];
            order[b] = new short[n * 6];
            for (int k = 0; k < n; k++) {
                int i = b * BATCH + k;
                float x = (i % cols) * cw, y = (i / cols) * ch;
                float[] f = from[b];
                int o = k * 8;
                f[o] = x; f[o + 1] = y; f[o + 2] = x + cw; f[o + 3] = y;
                f[o + 4] = x + cw; f[o + 5] = y + ch; f[o + 6] = x; f[o + 7] = y + ch;
                int v = k * 4, d = k * 6;
                order[b][d] = (short) v; order[b][d + 1] = (short) (v + 1); order[b][d + 2] = (short) (v + 2);
                order[b][d + 3] = (short) v; order[b][d + 4] = (short) (v + 2); order[b][d + 5] = (short) (v + 3);
            }
        }
    }

    private float[] start;

    /** Remembers where every piece is as the hole is flung: mid-flight, or in its place in the screen. */
    void capture(boolean flying) {
        start = new float[count * 2];
        for (int i = 0; i < count; i++) {
            if (flying) {
                float[] f = at[i / BATCH];
                int o = (i % BATCH) * 8;
                start[i * 2] = (f[o] + f[o + 4]) / 2;
                start[i * 2 + 1] = (f[o + 1] + f[o + 5]) / 2;
            } else {
                start[i * 2] = (i % cols + 0.5f) * cw;
                start[i * 2 + 1] = (i / cols + 0.5f) * ch;
            }
        }
    }

    private static float frac(float x) { return x - (float) Math.floor(x); }

    /**
     * Everything is dragged into the tiny hole at (ex, ey), slowly at first, then faster, spiralling and
     * stretching; what's near goes first. Pieces already swallowed keep coming back as a stream from the
     * opposite edge until the end. t = seconds since the fling, all = how many seconds it lasts,
     * (hx, hy) = where the big hole set off, span = share of the far edge the stream comes from,
     * thick = 0..1 how dense the stream is.
     */
    void suck(float t, float all, float ex, float ey, float hx, float hy, float w, float h, float light, float sign, float span, float thick) {
        if (start == null) capture(false);
        float most = (float) Math.hypot(w, h) * 0.75f;
        float trip = Math.max(0.12f, Math.min(0.75f, all * 0.27f));
        float room = Math.max(0, Math.min(Math.min(2.4f, all * 0.38f), all - trip * 1.3f));   // the last piece sets off by then
        float l = ex, r = w - ex, u = ey, d0 = h - ey, side = Math.min(Math.min(l, r), Math.min(u, d0));
        for (int i = 0; i < count; i++) {
            int e = i * 5;
            float a = seed[e], b = seed[e + 1], c = seed[e + 2], d = seed[e + 3];
            float sx = start[i * 2], sy = start[i * 2 + 1];
            float near = Math.min(1, Math.min((float) Math.hypot(sx - ex, sy - ey), (float) Math.hypot(sx - hx, sy - hy)) / most);
            float mine = trip * (0.75f + 0.5f * b), wait = room * (0.85f * near + 0.15f * a);
            float tt = (t - wait) / mine, in;
            if (tt < 1) {
                tt = Math.max(0, tt);
                in = tt * tt * (0.35f + 0.65f * tt);
            } else {
                float again = t - wait - mine, cycle = mine * 1.04f;
                int n = (int) (again / cycle);
                float left = wait + mine + n * cycle;
                tt = (again - n * cycle) / mine;
                if (d > thick || tt >= 1 || left + mine > all) { put(i, ex, ey, 0, 0, 0, 0, 0); continue; }
                // a fresh start somewhere along the middle of the opposite edge, just out of sight
                float at = 0.5f + (frac(a * 13.7f + n * 0.618f) - 0.5f) * span, off = 2 * Math.max(cw, ch) + 0.10f * Math.min(w, h) * frac(c * 7.3f + n * 0.37f);
                if (side == r) { sx = -off; sy = at * h; }
                else if (side == l) { sx = w + off; sy = at * h; }
                else if (side == u) { sx = at * w; sy = h + off; }
                else { sx = at * w; sy = -off; }
                in = (float) Math.pow(tt, 1.45);
            }
            float dx = sx - ex, dy = sy - ey;
            float turn = sign * (0.16f + 0.34f * b) * in;
            float tc = cos(turn) * (1 - in), ts = sin(turn) * (1 - in);
            float rx = dx * tc - dy * ts, ry = dx * ts + dy * tc;
            float px = ex + rx, py = ey + ry;
            // long and thin toward the hole, turning by the shortest way so it never jumps
            float quarter = (float) (Math.atan2(ry, rx) / (Math.PI / 2));
            int q = Math.round(quarter);
            float lean = (quarter - q) * 0.25f, hold = Math.min(1, in * 7);
            float ang = lean * hold + (1 - hold) * hold * (c - 0.5f);
            float small = 1 - 0.88f * in, stretch = 1 + 2.4f * hold * (1 - in);
            boolean wide = (q & 1) == 0;
            float hw = cw * 0.5f * small * (wide ? stretch : 1 / (1 + 0.5f * hold));
            float hh = ch * 0.5f * small * (wide ? 1 / (1 + 0.5f * hold) : stretch);
            float ca = cos(ang), sa = sin(ang);
            put(i, px, py, ca * hw, sa * hw, -sa * hh, ca * hh, light);
        }
    }

    private float[] pose;     // where each piece was as the pull died: center x, y, then its two half sides
    private boolean[] lost;   // already swallowed by then

    /** The pull has died: remembers every piece just as it is. */
    void release() {
        pose = new float[count * 6];
        lost = new boolean[count];
        for (int i = 0; i < count; i++) {
            float[] f = at[i / BATCH];
            int o = (i % BATCH) * 8, e = i * 6;
            pose[e] = (f[o] + f[o + 4]) / 2;
            pose[e + 1] = (f[o + 1] + f[o + 5]) / 2;
            pose[e + 2] = (f[o + 2] - f[o]) / 2;
            pose[e + 3] = (f[o + 3] - f[o + 1]) / 2;
            pose[e + 4] = (f[o + 6] - f[o]) / 2;
            pose[e + 5] = (f[o + 7] - f[o + 1]) / 2;
            lost[i] = Math.abs(pose[e + 2]) + Math.abs(pose[e + 3]) < 1e-3f;
        }
    }

    /** How long after the floating ends the last piece is gone (seconds). */
    static final float GUST = 1.5f;

    /**
     * Weightless: every piece drifts up toward the top, then a wind takes them all. t = seconds since the
     * pull died, hang = how long they float, (ex, ey) = the dying hole, which coughs some of them back up.
     */
    void drift(float t, float hang, float ex, float ey, float w, float h, float light, float sign) {
        if (pose == null) release();
        for (int i = 0; i < count; i++) {
            int e = i * 5, k = i * 6;
            float a = seed[e], b = seed[e + 1], c = seed[e + 2], d = seed[e + 3], z = seed[e + 4];
            float late = 0.35f * a, x = pose[k], y = pose[k + 1];
            if (lost[i]) {
                if (d > 0.4f) { put(i, ex, ey, 0, 0, 0, 0, 0); continue; }
                late = 0.9f * a;
            }
            float tl = Math.max(0, t - late), soft = 1 - (float) Math.exp(-tl * 1.8f);
            if (lost[i]) {
                float far = (0.10f + 0.75f * c) * Math.min(w, h) * soft;
                // out into the screen, never straight off its edge
                float to = (float) Math.atan2(h / 2 - ey, w / 2 - ex) + (b - 0.5f) * 2.6f;
                x = ex + (float) Math.cos(to) * far;
                y = ey + (float) Math.sin(to) * far;
            }
            // up, slowly gathering pace, swaying like bubbles
            float up = (0.07f + 0.11f * b) * h * (tl - 0.6f * (1 - (float) Math.exp(-tl / 0.6f)));
            float sway = Math.min(1, tl) * (0.010f + 0.020f * z) * w;
            y -= up;
            x += sway * sin(c + tl * (0.22f + 0.2f * d)) + 0.5f * sway * sin(y / h * 1.7f + tl * 0.3f);
            // the wind arrives from one side and sweeps across
            float from = sign > 0 ? x / w : 1 - x / w;
            float tb = Math.max(0, t - hang - 0.45f * Math.max(0, Math.min(1, from)) - 0.15f * a);
            if (tb >= 0.9f) { put(i, x, y, 0, 0, 0, 0, 0); continue; }
            float gust = tb * tb * (1 + 0.7f * z);
            x += sign * w * 1.9f * gust;
            y -= h * (0.42f * gust + 0.05f * tb * sin(a + tb * 1.4f + y / h));
            // back to its own size, turning lazily, then spinning in the wind
            float k2 = Math.min(1, tl / 0.9f);
            k2 = k2 * k2 * (3 - 2 * k2);
            float ang = (c - 0.5f) * (0.35f * tl + 2.2f * tb), flat = 0.35f + 0.65f * Math.abs(cos(d + 0.16f * tl + 1.6f * tb));
            float hw = cw * 0.46f * (0.75f + 0.6f * z) * flat, hh = ch * 0.46f * (0.75f + 0.6f * z), ca = cos(ang), sa = sin(ang);
            float gone = tb / 0.9f;
            fade = 1 - gone * gone;
            put(i, x, y, pose[k + 2] + (ca * hw - pose[k + 2]) * k2, pose[k + 3] + (sa * hw - pose[k + 3]) * k2,
                    pose[k + 4] + (-sa * hh - pose[k + 4]) * k2, pose[k + 5] + (ca * hh - pose[k + 5]) * k2, light * (0.7f + 0.3f * flat));
        }
        fade = 1;
    }

    private float fade = 1;

    private void put(int i, float px, float py, float ux, float uy, float vx, float vy, float light) {
        int ba = i / BATCH, k = i - ba * BATCH, o = k * 8;
        float[] f = at[ba];
        f[o] = px - ux - vx; f[o + 1] = py - uy - vy;
        f[o + 2] = px + ux - vx; f[o + 3] = py + uy - vy;
        f[o + 4] = px + ux + vx; f[o + 5] = py + uy + vy;
        f[o + 6] = px - ux + vx; f[o + 7] = py - uy + vy;
        int g = Math.max(0, Math.min(255, Math.round(255 * light)));
        int col = Math.round(255 * Math.max(0, Math.min(1, fade))) << 24 | g << 16 | g << 8 | g;
        int[] tn = tint[ba];
        k *= 4;
        tn[k] = col; tn[k + 1] = col; tn[k + 2] = col; tn[k + 3] = col;
    }

    /**
     * s = 0 (all in place) .. 1 (blown apart), reach = how far they fly (px), whole = the quake moving
     * everything, hx, hy, R = the hole, pull = 0..1 how much the hole bends what's near, light = brightness.
     */
    void fly(float t, float s, float reach, float[] whole, float w, float h, float hx, float hy, float R, float pull, float light, float speed) {
        float q = t * speed, mx = w / 2, my = h / 2, s1 = (float) Math.sqrt(Math.min(1, s));
        float wc = (float) Math.cos(whole[2]) * whole[3], wsn = (float) Math.sin(whole[2]) * whole[3];
        float fx = 1.3f / w, fy = 1.3f / w;
        for (int i = 0; i < count; i++) {
            int e = i * 5;
            float a = seed[e], b = seed[e + 1], c = seed[e + 2], d = seed[e + 3], z = seed[e + 4];
            float cx = (i % cols + 0.5f) * cw, cy = (i / cols + 0.5f) * ch;
            // carried by the quake
            float x = cx - mx, y = cy - my;
            float px = mx + whole[0] + x * wc - y * wsn, py = my + whole[1] + x * wsn + y * wc;
            // gusts that neighbours share, big ones and small eddies, so it streams instead of turning to static
            float gx = sin(cy * fy + q * 0.42f) + 0.55f * sin(cx * fx * 2.3f - cy * fy * 1.1f - q * 0.63f + 0.3f)
                    + 0.22f * sin(cy * fy * 6.1f + cx * fx * 3.7f + q * 0.9f);
            float gy = sin(cx * fx + q * 0.37f + 0.4f) + 0.55f * sin(cy * fy * 2.1f + cx * fx * 0.9f + q * 0.57f + 0.7f)
                    + 0.22f * sin(cx * fx * 5.7f - cy * fy * 4.3f - q * 0.8f + 0.2f);
            // and each one's own path: most drift a little off the stream, a few fly wild
            float own = s * (0.10f + 0.22f * z) + (c > 0.82f ? 0.75f * s1 : 0);
            float amp = reach * s;
            px += amp * (0.40f * gx + own * sin(a + q * (0.25f + 0.4f * b)));
            py += amp * (0.40f * gy + own * sin(b + q * (0.25f + 0.4f * a) + 0.25f));
            // blown out and sucked back in, and swept around the hole, faster the closer they are
            float dx = px - hx, dy = py - hy;
            float rr = (float) Math.sqrt(dx * dx + dy * dy) + 1;
            float turn = s * (0.16f + 0.05f * c) * (1 + 0.6f * sin(q * 0.4f + 0.12f * d)) / (0.35f + rr / (2.2f * R));
            float in = 1 + s * 0.55f * sin(q * 0.62f - rr / (3.5f * R) + 0.08f * z);
            float tc = cos(turn) * in, ts = sin(turn) * in;
            float bend = 1 + pull * 0.10f * R * R / (rr * rr);
            px = hx + (dx * tc - dy * ts) * bend;
            py = hy + (dx * ts + dy * tc) * bend;
            // tumbling in 3D: turned, tipped and nearer or farther
            float ang = whole[2] * 0.15915f + turn + s * (c - 0.5f) * (0.6f + q * 1.6f);
            float tip = s * d * (0.4f + q * 1.9f);
            float zoom = whole[3] * in * (1 + s * (1.2f * z * sin(d + q * 0.7f) + 0.35f * z));
            float flat = cos(tip);
            float ca = cos(ang), sa = sin(ang);
            float hw = cw * 0.5f * zoom * flat, hh = ch * 0.5f * zoom;
            float ux = ca * hw, uy = sa * hw, vx = -sa * hh, vy = ca * hh;
            // a tipped piece catches less light
            put(i, px, py, ux, uy, vx, vy, light * (1 - s1 * 0.45f * (1 - Math.abs(flat))));
        }
    }
}
