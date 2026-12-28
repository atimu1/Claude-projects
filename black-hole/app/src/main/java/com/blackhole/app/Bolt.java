package com.blackhole.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** One lightning strike as line segments {x1, y1, x2, y2, …} per thickness level. Plain math, no Android. */
final class Bolt {
    final boolean huge;
    final float t0, life;
    /** Segments by level: 0 = trunk, 1 = branches, 2 = twigs. */
    final float[][] seg = new float[3][];
    final float width;
    /** The drawable lines, made by whoever draws them. */
    final Object[] path = new Object[3];

    private Bolt(boolean huge, float t0, float life, float width) {
        this.huge = huge; this.t0 = t0; this.life = life; this.width = width;
    }

    /** px = pixels per inch, w and h = the screen, size = 1 normally. */
    static Bolt make(Random r, boolean huge, float t0, float w, float h, float px, float size, float holeR, float hx, float hy) {
        Bolt b = new Bolt(huge, t0, huge ? 0.34f + 0.2f * r.nextFloat() : 0.12f + 0.16f * r.nextFloat(),
                (huge ? 0.030f : 0.009f + 0.007f * r.nextFloat()) * px * (0.6f + 0.4f * size));
        List<List<float[]>> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) out.add(new ArrayList<>());
        double a = r.nextDouble() * Math.PI * 2;
        float x1, y1, x2, y2;
        if (huge) {
            float far = (float) Math.hypot(w, h) * 0.55f;
            float cx = w * (0.2f + 0.6f * r.nextFloat()), cy = h * (0.2f + 0.6f * r.nextFloat());
            if (r.nextFloat() < 0.35f) {   // out of the hole itself
                x1 = hx + (float) Math.cos(a) * holeR * 0.45f;
                y1 = hy + (float) Math.sin(a) * holeR * 0.45f;
                cx = hx; cy = hy;
            } else {
                x1 = cx - (float) Math.cos(a) * far;
                y1 = cy - (float) Math.sin(a) * far;
            }
            x2 = cx + (float) Math.cos(a) * far;
            y2 = cy + (float) Math.sin(a) * far;
        } else {
            float len = (0.35f + 1.1f * r.nextFloat()) * px * size;
            x1 = r.nextFloat() * w;
            y1 = r.nextFloat() * h;
            x2 = x1 + (float) Math.cos(a) * len;
            y2 = y1 + (float) Math.sin(a) * len;
        }
        path(r, out, 0, x1, y1, x2, y2, huge ? 0.22f : 0.42f, huge ? 6 : 4, huge ? 0.30f : 0.12f);
        for (int i = 0; i < 3; i++) {
            List<float[]> l = out.get(i);
            float[] f = new float[l.size() * 4];
            for (int k = 0; k < l.size(); k++) System.arraycopy(l.get(k), 0, f, k * 4, 4);
            b.seg[i] = f;
        }
        return b;
    }

    /** Splits a line in half again and again, pushing each middle sideways: that's the zigzag. */
    private static void path(Random r, List<List<float[]>> out, int lvl, float x1, float y1, float x2, float y2,
                             float rough, int depth, float fork) {
        if (depth == 0) { out.get(lvl).add(new float[]{x1, y1, x2, y2}); return; }
        float dx = x2 - x1, dy = y2 - y1;
        float k = 0.35f + 0.3f * r.nextFloat(), off = (r.nextFloat() * 2 - 1) * rough;
        if (Math.abs(off) < rough * 0.25f) off = Math.copySign(rough * 0.25f, off);
        float mx = x1 + dx * k - dy * off, my = y1 + dy * k + dx * off;
        path(r, out, lvl, x1, y1, mx, my, rough, depth - 1, fork);
        path(r, out, lvl, mx, my, x2, y2, rough, depth - 1, fork);
        if (lvl < 2 && depth > 1 && r.nextFloat() < fork) {
            double t = (r.nextBoolean() ? 1 : -1) * (0.35 + 0.6 * r.nextDouble());
            float c = (float) Math.cos(t), s = (float) Math.sin(t), l = 0.5f + 0.8f * r.nextFloat();
            float bx = (dx * c - dy * s) * l, by = (dx * s + dy * c) * l;
            path(r, out, lvl + 1, mx, my, mx + bx, my + by, rough, Math.max(1, depth - 1), fork * 0.6f);
        }
    }

    /** Brightness at time t: a hard strike, a flicker or two, then gone. */
    float glow(float t) {
        float x = (t - t0) / life;
        if (x < 0 || x >= 1) return 0;
        float flick = x < 0.18f ? 1 : x < 0.3f ? 0.25f : x < 0.5f ? 0.9f : x < 0.6f ? 0.35f : 0.7f * (1 - x) / 0.4f;
        return Math.min(1, flick);
    }
}
