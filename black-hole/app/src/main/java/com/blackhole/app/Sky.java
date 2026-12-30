package com.blackhole.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Everything drawn sharp on top of the black hole: lightning, embers, meteors and voice rings. */
@SuppressLint("ViewConstructor")
final class Sky extends View {
    static final int BOLT = 0xFF6FA8FF;
    private final Random rnd = new Random();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Bolt> bolts = new ArrayList<>();
    private final List<float[]> rings = new ArrayList<>();   // {start, strength}
    private final boolean zap, voiceRings;
    private final int every, tiny, bigShare, color, flashPct, hot, third;
    private final float glow, boltSize;
    private final float[] ember;      // {angle, phase, speed, size}
    private final float[] meteor;     // {angle, phase, speed, bend}
    private final float[][] pts = new float[3][];
    private final HoleView hole;
    private float nextZap = -1, lastFlash = -9, flashAt = -9, lastRing = -9;

    Sky(Context c, HoleView hole) {
        super(c);
        this.hole = hole;
        SharedPreferences s = Look.get(c);
        zap = s.getBoolean("zap", true);
        every = Math.max(100, s.getInt("zap_ms", 500));
        tiny = s.getInt("zap_tiny", 4);
        bigShare = s.getInt("zap_big", 45);
        color = s.getInt("zap_col", BOLT);
        flashPct = s.getInt("zap_flash", 22);
        glow = s.getInt("zap_glow", 85) / 100f;
        boltSize = s.getInt("zap_size", 100) / 100f;
        voiceRings = s.getBoolean("rings", true);
        hot = s.getInt("hot", Look.HOT);
        third = s.getInt("third", HoleView.THIRD);
        int n = s.getInt("embers", 40) * 2, m = Math.round(s.getInt("meteors", 30) / 12f);
        ember = new float[n * 4];
        for (int i = 0; i < ember.length; i++) ember[i] = rnd.nextFloat();
        meteor = new float[m * 4];
        for (int i = 0; i < meteor.length; i++) meteor[i] = rnd.nextFloat();
        for (int i = 0; i < 3; i++) pts[i] = new float[(n / 3 + 1) * 2];
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setBlendMode(BlendMode.PLUS);
    }

    private static int a(int c, float alpha) {
        return Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | (c & 0xFFFFFF);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!hole.armed()) return;
        float t = hole.time(), on = hole.presence();
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        if (hole.flung()) tiny(c, t);
        if (on <= 0.01f) return;
        float R = HoleView.radiusPx(getContext(), w, h), px = HoleView.dpi(getContext());
        // it all shakes with the galaxy
        float[] g = hole.galaxy();
        c.save();
        c.translate(g[0] / hole.scale(), g[1] / hole.scale());
        c.rotate((float) Math.toDegrees(g[2]), w / 2f, h / 2f);
        c.scale(g[3], g[3], w / 2f, h / 2f);
        embers(c, t, on, w, h, R, px);
        meteors(c, t, on, w, h, R, px);
        rings(c, t, on, w, h, R, px);
        c.restore();
        // lightning keeps striking the whole screen, wherever the hole has been dragged
        float[] j = hole.jolt();
        c.save();
        c.translate(j[0] / hole.scale(), j[1] / hole.scale());
        if (zap) lightning(c, t, on, w, h, R * hole.zoom(), px);
        c.restore();
    }

    private final Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean caught, eaten;

    /** The tiny black hole at the edge that swallows everything you flung at it. */
    private void tiny(Canvas c, float t) {
        float x = hole.secs(), r = hole.portal, left = hole.closeSeconds() - x;
        float open = ease((x - hole.straight) / Math.max(0.01f, hole.caught - hole.straight)) * ease(left / 0.28f);
        float f = hole.fizz();
        if (f >= 0) open *= (1 - ease(f / 1.0f)) * (0.72f + 0.28f * (float) Math.sin(f * 47) * (float) Math.sin(f * 29));   // sputtering out
        if (x >= hole.caught && !caught) { caught = true; hole.haptics.slam(); }
        if (x >= hole.eaten && !eaten) { eaten = true; hole.haptics.gulp(); }
        slam(c, x);
        float since = (x - hole.eaten) / 0.24f;   // it gulps and swells as the big one goes in
        float gulp = since > 0 && since < 1 ? (float) Math.sin(since * Math.PI) : 0;
        r *= open * (1 + 0.45f * gulp + 0.06f * (float) Math.sin(t * 31) + 0.10f * (float) Math.sin(t * 7.3f));
        if (r < 0.5f) return;
        float cx = hole.exit()[0], cy = hole.exit()[1];
        int cool = hole.cool;
        g.setStyle(Paint.Style.FILL);
        g.setBlendMode(BlendMode.PLUS);
        g.setShader(new android.graphics.RadialGradient(cx, cy, r * 3.6f,
                new int[]{a(hot, 0.75f), a(hot, 0.5f), a(cool, 0.34f), a(cool, 0)}, new float[]{0, 0.22f, 0.5f, 1}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 3.6f, g);
        c.save();
        c.translate(cx, cy);
        c.rotate(-24);
        c.scale(1, 0.42f);
        c.rotate(t * 620 % 360);
        android.graphics.SweepGradient spin = new android.graphics.SweepGradient(0, 0,
                new int[]{a(third, 0.1f), a(cool, 0.9f), a(hot, 1), 0xFFFFFFFF, a(hot, 0.3f), a(cool, 0.8f), a(third, 1), a(third, 0.1f)}, null);
        g.setStyle(Paint.Style.STROKE);
        g.setShader(spin);
        for (int k = 0; k < 4; k++) {
            g.setStrokeWidth(r * (0.34f - 0.05f * k));
            g.setAlpha(255 - 50 * k);
            c.drawCircle(0, 0, r * (0.86f + 0.27f * k), g);
        }
        g.setAlpha(255);
        c.restore();
        g.setShader(null);
        g.setStyle(Paint.Style.FILL);
        g.setBlendMode(BlendMode.SRC_OVER);
        g.setColor(0xFF000000);
        c.drawCircle(cx, cy, r * 0.62f, g);
        g.setStyle(Paint.Style.STROKE);
        g.setStrokeWidth(Math.max(1.5f, r * 0.09f));
        g.setColor(0xFFFFF1DC);
        c.drawCircle(cx, cy, r * 0.64f, g);
        if (since > 0 && since < 1.6f) {   // a ring bursts out where it went in
            float k = since / 1.6f;
            p.setStrokeWidth(r * 0.9f * (1 - k));
            p.setColor(a(third, 0.35f * (1 - k)));
            c.drawCircle(cx, cy, r * (1 + 7 * k), p);
            p.setStrokeWidth(Math.max(1, r * 0.12f * (1 - k)));
            p.setColor(a(0xFFFFFFFF, 0.9f * (1 - k)));
            c.drawCircle(cx, cy, r * (1 + 7 * k), p);
        }
    }

    /** The jolt of the big hole hitting the edge. */
    private void slam(Canvas c, float x) {
        float k = (x - hole.caught) / 0.2f;
        if (k <= 0 || k >= 1) return;
        float d = HoleView.dpi(getContext()), r = d * (0.35f + 2.2f * (1 - (1 - k) * (1 - k)));
        p.setStrokeWidth(d * 0.22f * (1 - k));
        p.setColor(a(hot, 0.30f * (1 - k)));
        c.drawCircle(hole.exit()[0], hole.exit()[1], r, p);
        p.setStrokeWidth(d * 0.035f * (1 - k) + 1);
        p.setColor(a(0xFFFFFFFF, 0.8f * (1 - k)));
        c.drawCircle(hole.exit()[0], hole.exit()[1], r, p);
    }

    private static float ease(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private void lightning(Canvas c, float t, float on, int w, int h, float R, float px) {
        if (!hole.closing() && on > 0.3f && t >= nextZap) {
            nextZap = t + every / 1000f * (0.75f + 0.5f * rnd.nextFloat());
            boolean big = rnd.nextInt(100) < bigShare;
            if (big) {
                bolts.add(Bolt.make(rnd, true, t, w, h, px, boltSize, R, hole.centerX(), hole.centerY()));
                // whole-screen flashes are kept under three a second, however fast the bolts come
                if (t - lastFlash > 0.36f) { lastFlash = t; flashAt = t; }
            }
            hole.haptics.lightning(big);
            int n = tiny == 0 ? (big ? 0 : 1) : 1 + rnd.nextInt(tiny);
            for (int i = 0; i < n; i++) bolts.add(Bolt.make(rnd, false, t + 0.12f * rnd.nextFloat(), w, h, px, boltSize, R, 0, 0));
        }
        float f = 1 - (t - flashAt) / 0.16f;
        if (f > 0 && f <= 1) c.drawColor(a(color, f * flashPct / 100f), BlendMode.PLUS);
        for (int i = bolts.size() - 1; i >= 0; i--) {
            Bolt b = bolts.get(i);
            if (t > b.t0 + b.life) { bolts.remove(i); continue; }
            float g = b.glow(t) * Math.min(1, on * 1.5f);
            if (g <= 0) continue;
            for (int pass = 0; pass < 4; pass++) {
                float fat = pass == 0 ? 11f : pass == 1 ? 6f : pass == 2 ? 2.8f : 1f;
                for (int l = 0; l < 3; l++) {
                    if (b.seg[l].length == 0) continue;
                    if (b.path[l] == null) b.path[l] = line(b.seg[l]);
                    float thin = l == 0 ? 1 : l == 1 ? 0.55f : 0.3f;
                    p.setStrokeWidth(Math.max(1.2f, b.width * fat * thin));
                    p.setColor(pass == 3 ? a(0xFFF3F8FF, g) : a(color, g * glow * (pass == 0 ? 0.07f : pass == 1 ? 0.13f : 0.36f)));
                    c.drawPath((android.graphics.Path) b.path[l], p);
                }
            }
        }
    }

    /** One unbroken stroke, so the glow doesn't pile up into dots at every bend. */
    private static android.graphics.Path line(float[] s) {
        android.graphics.Path q = new android.graphics.Path();
        for (int i = 0; i + 3 < s.length; i += 4) {
            if (i == 0 || s[i] != s[i - 2] || s[i + 1] != s[i - 1]) q.moveTo(s[i], s[i + 1]);
            q.lineTo(s[i + 2], s[i + 3]);
        }
        return q;
    }

    /** Glowing dust spiralling into the hole. */
    private void embers(Canvas c, float t, float on, int w, int h, float R, float px) {
        int n = ember.length / 4;
        if (n == 0) return;
        int[] at = {0, 0, 0};
        for (int i = 0; i < n; i++) {
            float k = (ember[i * 4 + 1] + t * (0.10f + 0.16f * ember[i * 4 + 2])) % 1f;
            float in = 1 - k;
            double r = R * (0.42 + 2.5 * in * Math.sqrt(in));
            double ang = ember[i * 4] * 6.283 + 5.5 * k * k + t * 0.25;
            double x = Math.cos(ang) * r, y = Math.sin(ang) * r * (0.35 + 0.65 * in);
            int b = i % 3;
            if (at[b] + 2 > pts[b].length) continue;
            pts[b][at[b]++] = (float) (w / 2f + x * 0.913 + y * 0.408);
            pts[b][at[b]++] = (float) (h / 2f - x * 0.408 * 0.6 + y * 0.913);
        }
        for (int b = 0; b < 3; b++) {
            float size = px * (0.012f + 0.008f * b);
            int col = b == 0 ? 0xFFFFF1DC : b == 1 ? hot : third;
            for (int k = 0; k < 4; k++) {   // a soft halo instead of a flat disc
                p.setStrokeWidth(size * (4.4f - k * 0.85f));
                p.setColor(a(col, 0.055f * on));
                c.drawPoints(pts[b], 0, at[b], p);
            }
            p.setStrokeWidth(size);
            p.setColor(a(col, 0.9f * on));
            c.drawPoints(pts[b], 0, at[b], p);
        }
    }

    private void meteors(Canvas c, float t, float on, int w, int h, float R, float px) {
        for (int i = 0; i + 3 < meteor.length; i += 4) {
            float cyc = t * (0.22f + 0.25f * meteor[i + 2]) + meteor[i + 1];
            float k = (cyc % 1f) / 0.4f;
            if (k >= 1) continue;
            double ang = (meteor[i] + Math.floor(cyc) * 0.377) * 6.283;
            float far = (float) Math.hypot(w, h) * 0.56f;
            float prevX = 0, prevY = 0;
            for (int s = 0; s <= 6; s++) {
                float q = Math.max(0, k - s * 0.035f);
                double r = far + (R * 0.4 - far) * q * q, g = ang + (meteor[i + 3] - 0.5) * 2.2 * q * q;
                float x = w / 2f + (float) (Math.cos(g) * r), y = h / 2f + (float) (Math.sin(g) * r);
                if (s > 0) {
                    float al = on * (1 - (s - 1) / 6f);
                    p.setStrokeWidth(px * 0.05f * (1 - s / 9f));
                    p.setColor(a(hot, 0.22f * al));
                    c.drawLine(prevX, prevY, x, y, p);
                    p.setStrokeWidth(px * 0.016f * (1 - s / 9f));
                    p.setColor(a(0xFFFFF6E8, al));
                    c.drawLine(prevX, prevY, x, y, p);
                }
                prevX = x;
                prevY = y;
            }
        }
    }

    /** A ring of light bursts out when you speak up. */
    private void rings(Canvas c, float t, float on, int w, int h, float R, float px) {
        if (!voiceRings) return;
        float amp = hole.loud();
        if (amp > 0.42f && t - lastRing > 0.38f && on > 0.6f && !hole.closing()) {
            lastRing = t;
            rings.add(new float[]{t, amp});
        }
        for (int i = rings.size() - 1; i >= 0; i--) {
            float k = (t - rings.get(i)[0]) / 0.9f;
            if (k >= 1) { rings.remove(i); continue; }
            float r = R * (0.5f + 2.6f * (1 - (1 - k) * (1 - k))), al = (1 - k) * (1 - k) * rings.get(i)[1] * on;
            p.setStrokeWidth(px * 0.14f * (1 - k));
            p.setColor(a(third, 0.16f * al));
            c.drawCircle(w / 2f, h / 2f, r, p);
            p.setStrokeWidth(px * 0.022f);
            p.setColor(a(0xFFE8FBFF, 0.75f * al));
            c.drawCircle(w / 2f, h / 2f, r, p);
        }
    }
}
