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
            // thrown: gusts that neighbours share, plus each one's own path
            float own = 0.25f + 0.95f * z * z;
            float gx = sin(cy * fy + q * 0.62f) + 0.6f * sin(cx * fx * 2.3f - q * 0.93f + 0.3f);
            float gy = sin(cx * fx + q * 0.55f + 0.4f) + 0.6f * sin(cy * fy * 2.1f + q * 0.81f + 0.7f);
            float amp = reach * s;
            px += amp * (0.34f * gx + own * sin(a + q * (0.35f + 0.5f * b)));
            py += amp * (0.34f * gy + own * sin(b + q * (0.35f + 0.5f * a) + 0.25f));
            // swept around the hole, faster the closer they are
            float dx = px - hx, dy = py - hy;
            float rr = (float) Math.sqrt(dx * dx + dy * dy) + 1;
            float turn = s * (0.10f + 0.30f * c) * (1 + 0.5f * sin(q * 0.4f + d)) / (0.35f + rr / (2.2f * R));
            float in = 1 - s * 0.30f * c;
            float tc = cos(turn) * in, ts = sin(turn) * in;
            float bend = 1 + pull * 0.10f * R * R / (rr * rr);
            px = hx + (dx * tc - dy * ts) * bend;
            py = hy + (dx * ts + dy * tc) * bend;
            // tumbling in 3D: turned, tipped and nearer or farther
            float ang = whole[2] * 0.15915f + s1 * (c - 0.5f) * (0.6f + q * 1.6f);
            float tip = s1 * d * (0.4f + q * 1.9f);
            float zoom = whole[3] * (1 + s1 * (1.1f * z * sin(d + q * 0.7f) + 0.25f * z));
            float flat = cos(tip);
            float ca = cos(ang), sa = sin(ang);
            float hw = cw * 0.5f * zoom * flat, hh = ch * 0.5f * zoom;
            float ux = ca * hw, uy = sa * hw, vx = -sa * hh, vy = ca * hh;
            int ba = i / BATCH, k = i - ba * BATCH, o = k * 8;
            float[] f = at[ba];
            f[o] = px - ux - vx; f[o + 1] = py - uy - vy;
            f[o + 2] = px + ux - vx; f[o + 3] = py + uy - vy;
            f[o + 4] = px + ux + vx; f[o + 5] = py + uy + vy;
            f[o + 6] = px - ux + vx; f[o + 7] = py - uy + vy;
            // a tipped piece catches less light, a near one more
            float sh = light * (1 - s1 * 0.45f * (1 - Math.abs(flat)));
            int g = Math.max(0, Math.min(255, Math.round(255 * sh)));
            int col = 0xFF000000 | g << 16 | g << 8 | g;
            int[] tn = tint[ba];
            k *= 4;
            tn[k] = col; tn[k + 1] = col; tn[k + 2] = col; tn[k + 3] = col;
        }
    }
}
