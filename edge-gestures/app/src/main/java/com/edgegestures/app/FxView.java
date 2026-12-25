package com.edgegestures.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.Random;

/**
 * Draws the gesture animations. The gesture service puts one of these over the
 * whole screen (it never catches touches); the Animations tab uses one as a
 * preview box.
 */
final class FxView extends View {

    static final String[] IDS = {"flash", "ripple", "shockwave", "knuckle", "comet", "rocket",
            "fireworks", "confetti", "lightning", "neon", "rainbow", "edgeglow", "shake", "quake",
            "colorflash", "bubbles", "laser", "starburst", "drop", "glitch", "sparks", "vortex"};
    static final String[] NAMES = {"Bar flash", "Speed ripple", "Shockwave ring",
            "Sparkle line (knuckle style)", "Comet", "Rocket launch", "Fireworks", "Confetti",
            "Lightning bolt", "Neon streak", "Rainbow sweep", "Edge glow", "Screen shake",
            "Earthquake", "Color flash", "Bubbles", "Laser beam", "Starburst", "Water drop",
            "Glitch", "Spark spray", "Vortex"};
    static final String[] BLURBS = {
            "The bar lights up for a split second, even if it's invisible.",
            "Fast ripples roll out the way you swiped. Faster swipe, bigger ripples.",
            "Rings blast out from where you started.",
            "A glowing, twinkling line follows your finger, like Honor's knuckle gesture.",
            "A bright head with a fading tail shoots along the swipe.",
            "A rocket fires out of the bar with flame and smoke.",
            "A shell shoots out and bursts into colored sparks.",
            "Confetti sprays out and tumbles down.",
            "The screen goes dark and 3 or 4 huge bolts race out the way you swiped, lighting the screen as they go. Has its own color.",
            "A thick neon line streaks out and fades.",
            "Bands of rainbow sweep across the screen.",
            "That whole edge of the screen glows.",
            "The screen shakes for a moment.",
            "A big shake with cracks spreading from your finger.",
            "The whole screen flashes your color.",
            "Bubbles float out along the swipe.",
            "A laser fires straight across the screen.",
            "Rays burst out from where you started.",
            "A drop flies out and splashes into ripples.",
            "The screen glitches with shifted, colored bands.",
            "Sparks spray out like a grinder.",
            "A spinning spiral swirls where the swipe points."};
    private static final int[] BASE_MS = {280, 520, 600, 6000, 650, 1000, 1300, 1400, 1000, 500,
            700, 700, 380, 900, 320, 1400, 420, 550, 900, 420, 700, 900};

    /** Ready-made mixes for the "multiple animations" option. */
    static final String[][] COMBOS = {
            {"Flash + rocket", "flash", "rocket"},
            {"Flash + ripple", "flash", "ripple"},
            {"Knuckle + sparks", "knuckle", "sparks"},
            {"Quake + shockwave", "quake", "shockwave"},
            {"Party", "confetti", "fireworks", "colorflash"},
            {"Storm", "lightning", "shake", "colorflash"},
            {"Laser show", "flash", "laser", "starburst"}};

    static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return -1;
    }

    static boolean needsBackdrop(String id) {
        return id.equals("shake") || id.equals("quake") || id.equals("glitch");
    }

    /** One gesture, in this view's coordinates. Shared by every effect it plays. */
    static final class Gest {
        float x0, y0, x, y, dx, dy, k = 1;
        int side;
        RectF bar;
        int color;
        boolean rainbow;
        /** Lightning has its own color (bright purple unless changed). */
        int boltColor = 0xFFB44CFF;
        final ArrayList<float[]> trail = new ArrayList<>();
        long releasedAt;

        static Gest make(float x0, float y0, float x, float y, float strength, int side, RectF bar) {
            Gest g = new Gest();
            g.x0 = x0; g.y0 = y0; g.x = x; g.y = y; g.k = strength; g.side = side; g.bar = bar;
            float len = (float) Math.hypot(x - x0, y - y0);
            if (len < 1) { g.dx = side == Zone.LEFT ? 1 : -1; g.dy = 0; }
            else { g.dx = (x - x0) / len; g.dy = (y - y0) / len; }
            return g;
        }
    }

    private static final class Fx {
        int type;
        Gest g;
        long start, dur;
        long seed;
        float[][] p;
        ArrayList<Bolt> bolts;
    }

    /** Lightning glow layers: widths (times the bolt's width) and strength, outermost first. */
    private static final float[] GLOW = {3.5f, 3.1f, 2.7f, 2.3f, 1.95f, 1.6f, 1.3f};
    private static final float[] GLOW_A = {0.04f, 0.05f, 0.06f, 0.075f, 0.09f, 0.11f, 0.14f};

    /** One jagged line of a lightning strike (x,y pairs) and how thick it is. */
    private static final class Bolt {
        final float[] xy;
        final float w;
        Bolt(float[] xy, float w) { this.xy = xy; this.w = w; }
    }

    /** Midpoint displacement: a jagged line from (x0,y0) to (x1,y1). */
    private static float[] jagged(float x0, float y0, float x1, float y1, float rough, int levels, Random r) {
        ArrayList<float[]> pts = new ArrayList<>();
        pts.add(new float[]{x0, y0});
        pts.add(new float[]{x1, y1});
        for (int lv = 0; lv < levels; lv++) {
            ArrayList<float[]> next = new ArrayList<>();
            for (int i = 0; i < pts.size() - 1; i++) {
                float[] p0 = pts.get(i), p1 = pts.get(i + 1);
                float mx = (p0[0] + p1[0]) / 2, my = (p0[1] + p1[1]) / 2;
                float sx = p1[0] - p0[0], sy = p1[1] - p0[1];
                float len = (float) Math.hypot(sx, sy);
                float off = (r.nextFloat() * 2 - 1) * len * rough;
                if (len > 0) { mx += -sy / len * off; my += sx / len * off; }
                next.add(p0);
                next.add(new float[]{mx, my});
            }
            next.add(pts.get(pts.size() - 1));
            pts = next;
        }
        float[] out = new float[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) { out[2 * i] = pts.get(i)[0]; out[2 * i + 1] = pts.get(i)[1]; }
        return out;
    }

    /**
     * A full-screen strike: 3 or 4 big, thick bolts that fan out from the swipe in the direction
     * it went (up for up, down for down, across for out), each running to the edge of the screen.
     */
    private ArrayList<Bolt> makeLightning(Gest g, long seed) {
        Random r = new Random(seed);
        ArrayList<Bolt> out = new ArrayList<>();
        float W = getWidth(), H = getHeight();
        float k = Math.max(0.8f, Math.min(1.6f, g.k));
        double base = Math.atan2(g.dy, g.dx);
        int n = 3 + r.nextInt(2);
        float spread = 40f;   // degrees either side of the swipe
        for (int i = 0; i < n; i++) {
            double off = Math.toRadians(-spread + 2 * spread * i / (n - 1f) + (r.nextFloat() - 0.5f) * 10);
            float cx = (float) Math.cos(base + off), cy = (float) Math.sin(base + off);
            // never aim back into the bar's own edge
            if (g.side == Zone.LEFT) cx = Math.max(cx, 0.12f);
            else cx = Math.min(cx, -0.12f);
            float len = (float) Math.hypot(cx, cy);
            cx /= len;
            cy /= len;
            float tEdge = rayToEdge(g.x0, g.y0, cx, cy, W, H, 20 * dp);
            float ex = g.x0 + cx * tEdge, ey = g.y0 + cy * tEdge;
            float[] main = jagged(g.x0, g.y0, ex, ey, 0.12f, 5, r);
            float w = (i % 2 == 0 ? 7.5f : 6f) * dp * k;
            out.add(new Bolt(main, w));
            int pts = main.length / 2;
            int idx = (int) ((0.3f + r.nextFloat() * 0.4f) * (pts - 2)) + 1;
            float bx = main[2 * idx], by = main[2 * idx + 1];
            double an = Math.atan2(main[2 * idx + 3] - main[2 * idx - 1], main[2 * idx + 2] - main[2 * idx - 2])
                    + (0.5 + r.nextFloat() * 0.4) * (r.nextBoolean() ? 1 : -1);
            float fl = (0.1f + r.nextFloat() * 0.1f) * Math.max(W, H);
            out.add(new Bolt(jagged(bx, by, bx + (float) Math.cos(an) * fl, by + (float) Math.sin(an) * fl, 0.15f, 3, r), w * 0.45f));
        }
        return out;
    }

    /** Distance from (x,y) along (cx,cy) to just past the screen edge. */
    private static float rayToEdge(float x, float y, float cx, float cy, float W, float H, float m) {
        float t = Float.MAX_VALUE;
        if (cx > 1e-3f) t = Math.min(t, (W + m - x) / cx);
        if (cx < -1e-3f) t = Math.min(t, (-m - x) / cx);
        if (cy > 1e-3f) t = Math.min(t, (H + m - y) / cy);
        if (cy < -1e-3f) t = Math.min(t, (-m - y) / cy);
        return t == Float.MAX_VALUE ? Math.max(W, H) : t;
    }

    /** Draws a bolt from its start up to `reveal` (0..1) of its length; returns the tip. */
    private float[] partialPath(Bolt bo, float reveal) {
        path.reset();
        path.moveTo(bo.xy[0], bo.xy[1]);
        int n = bo.xy.length / 2;
        float upto = reveal * (n - 1);
        int whole = (int) upto;
        for (int i = 1; i <= whole && i < n; i++) path.lineTo(bo.xy[2 * i], bo.xy[2 * i + 1]);
        float tx = bo.xy[2 * Math.min(whole, n - 1)], ty = bo.xy[2 * Math.min(whole, n - 1) + 1];
        if (whole < n - 1) {
            float f = upto - whole;
            tx = tx + (bo.xy[2 * whole + 2] - tx) * f;
            ty = ty + (bo.xy[2 * whole + 3] - ty) * f;
            path.lineTo(tx, ty);
        }
        return new float[]{tx, ty};
    }

    private void branch(ArrayList<Bolt> out, float[] parent, int depth, float w, int count, float H, float k, Random r) {
        int n = parent.length / 2;
        if (n < 4) return;
        for (int i = 0; i < count; i++) {
            int idx = 1 + (int) ((0.08f + r.nextFloat() * 0.8f) * (n - 3));
            float bx = parent[2 * idx], by = parent[2 * idx + 1];
            float pdx = parent[2 * idx + 2] - parent[2 * idx - 2], pdy = parent[2 * idx + 3] - parent[2 * idx - 1];
            double base = Math.atan2(pdy, pdx);
            // alternate up and down so the strike fills the screen top to bottom
            double turn = (0.45 + r.nextFloat() * 0.85) * (i % 2 == 0 ? 1 : -1);
            double an = base + turn;
            float len = (0.22f + r.nextFloat() * 0.38f) * H * Math.min(1.3f, k) * (depth == 2 ? 1f : 0.55f);
            float ex = bx + (float) Math.cos(an) * len, ey = by + (float) Math.sin(an) * len;
            float[] kid = jagged(bx, by, ex, ey, 0.24f, depth == 2 ? 6 : 5, r);
            out.add(new Bolt(kid, w));
            if (depth > 1) branch(out, kid, depth - 1, w * 0.5f, 3, H, k, r);
        }
    }

    private final ArrayList<Fx> live = new ArrayList<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Random rnd = new Random();
    private final float dp;
    private Gest current;

    /** A picture of the screen, shown shaking/glitching (a screenshot, or the preview's fake screen). */
    Bitmap backdrop;
    /** Preview mode: the backdrop is always drawn. */
    boolean keepBackdrop;
    Runnable onIdle;

    FxView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    boolean busy() { return !live.isEmpty() || shards != null; }

    // ---- shatter: a panel breaking into hundreds of pieces that fly outward

    private Bitmap shardPic;
    private RectF shardRect;
    private int shardColor;
    private float[][] shards;   // per piece: srcX, srcY, size, vx, vy, spin, startRot
    private float shardCols, shardRows;
    private long shardStart, shardDur;
    private float boomX, boomY;

    /** Explosion kinds: 0 classic, 1 fine dust, 2 swirl, 3 black hole (sucked into (holeX, holeY)). */
    static final int SHATTER_CLASSIC = 0, SHATTER_DUST = 1, SHATTER_SWIRL = 2, SHATTER_HOLE = 3;

    private int shardMode;
    private float holeX, holeY, swirlSign = 1;

    void shatter(Bitmap pic, RectF where, int color, float fromX, float fromY, float speed) {
        shatter(pic, where, color, fromX, fromY, speed, SHATTER_CLASSIC, 0, 0);
    }

    void shatter(Bitmap pic, RectF where, int color, float fromX, float fromY, float speed, int mode, float hx, float hy) {
        shardPic = pic;
        shardRect = new RectF(where);
        shardColor = color;
        shardMode = mode;
        holeX = hx;
        holeY = hy;
        Random r = new Random();
        swirlSign = r.nextBoolean() ? 1 : -1;
        int cols = mode == SHATTER_DUST ? 34 : mode == SHATTER_HOLE ? 22 : 18;
        float cell = where.width() / cols;
        int rows = Math.max(1, Math.round(where.height() / cell));
        shardCols = cols;
        shardRows = rows;
        shards = new float[cols * rows][7];
        int i = 0;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                float cx = where.left + (x + 0.5f) * cell, cy = where.top + (y + 0.5f) * cell;
                float ddx = cx - fromX, ddy = cy - fromY;
                float[] q = shards[i++];
                q[0] = x * cell; q[1] = y * cell; q[2] = cell;
                q[5] = (r.nextFloat() - 0.5f) * 2880;
                q[6] = (r.nextFloat() - 0.5f) * 30;
                if (mode == SHATTER_SWIRL) {
                    // how far out it must go (from the blast point) to be off screen
                    float rad = (float) Math.hypot(ddx, ddy);
                    float far = (float) Math.hypot(getWidth(), getHeight());
                    q[3] = far * (0.9f + r.nextFloat() * 0.5f) - rad * 0.2f;
                    q[4] = 1.8f + r.nextFloat() * 1.4f;   // how much it swirls (radians)
                } else if (mode == SHATTER_HOLE) {
                    q[3] = r.nextFloat() * 0.25f;          // a slight delay, so they stream in
                    q[4] = 2.5f + r.nextFloat() * 2.5f;    // spiral turns on the way in
                } else {
                    // explode: every piece shoots outward and all the way off the edge of the screen
                    double an = Math.atan2(ddy, ddx) + (r.nextFloat() - 0.5f) * 1.0f;
                    float ux = (float) Math.cos(an), uy = (float) Math.sin(an);
                    float toEdge = rayToEdge(cx, cy, ux, uy, getWidth(), getHeight(), cell * 2);
                    float sp = toEdge * (1.05f + r.nextFloat() * 0.3f);
                    q[3] = ux * sp;
                    q[4] = uy * sp;
                }
            }
        }
        float base = mode == SHATTER_HOLE ? 780 : mode == SHATTER_SWIRL ? 640 : mode == SHATTER_DUST ? 520 : 480;
        shardStart = SystemClock.uptimeMillis();
        shardDur = Math.max(160, Math.round(base / Math.max(0.1f, speed)));
        boomX = fromX;
        boomY = fromY;
        postInvalidateOnAnimation();
    }

    private void drawShards(Canvas c, long now) {
        float t = (now - shardStart) / (float) shardDur;
        if (t >= 1) {
            shards = null;
            shardPic = null;
            return;
        }
        boolean hole = shardMode == SHATTER_HOLE;
        float e = 1 - (float) Math.pow(1 - t, 1.6);    // fast from the first frame, all the way out
        if (!hole && t < 0.15f) {   // a quick flash of the blast
            float ft = t / 0.15f;
            float rad = (0.1f + ft * 0.5f) * Math.max(getWidth(), getHeight());
            fill.setShader(new android.graphics.RadialGradient(boomX, boomY, rad,
                    a(0xFFFFFFFF, 0.85f * (1 - ft)), 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(boomX, boomY, rad, fill);
            fill.setShader(null);
        }
        if (hole) drawHole(c, t);
        float alpha = t < 0.85f ? 1f : (1 - t) / 0.15f;
        Rect src = new Rect();
        for (float[] q : shards) {
            float bx = shardRect.left + q[0] + q[2] / 2, by = shardRect.top + q[1] + q[2] / 2;
            float size = q[2] * (1 - t * 0.3f);
            float cx, cy, a = alpha;
            if (shardMode == SHATTER_SWIRL) {
                float vx = bx - boomX, vy = by - boomY;
                double r0 = Math.hypot(vx, vy), a0 = Math.atan2(vy, vx);
                double rr = r0 + q[3] * e;
                double an = a0 + swirlSign * q[4] * e;
                cx = boomX + (float) (Math.cos(an) * rr);
                cy = boomY + (float) (Math.sin(an) * rr);
            } else if (hole) {
                // pulled in slowly, then faster and faster, spiralling into the hole
                float tt = Math.max(0, Math.min(1, (t - q[3]) / (1 - q[3])));
                float ee = (float) Math.pow(tt, 1.7);
                float vx = bx - holeX, vy = by - holeY;
                double r0 = Math.hypot(vx, vy), a0 = Math.atan2(vy, vx);
                double rr = r0 * (1 - ee);
                double an = a0 + swirlSign * q[4] * ee;
                cx = holeX + (float) (Math.cos(an) * rr);
                cy = holeY + (float) (Math.sin(an) * rr);
                size = q[2] * (1 - ee * 0.9f);
                a = ee > 0.92f ? (1 - ee) / 0.08f : 1f;
            } else {
                cx = bx + q[3] * e;
                cy = by + q[4] * e;
            }
            if (size < 0.5f || a <= 0.01f) continue;
            c.save();
            c.translate(cx, cy);
            c.rotate(q[6] + q[5] * t);
            rf.set(-size / 2, -size / 2, size / 2, size / 2);
            if (shardPic != null) {
                src.set(Math.round(q[0]), Math.round(q[1]), Math.round(q[0] + q[2]), Math.round(q[1] + q[2]));
                fill.setAlpha(Math.round(255 * a));
                c.drawBitmap(shardPic, src, rf, fill);
                fill.setAlpha(255);
            } else {
                fill.setColor(a(shardColor | 0xFF000000, a * Color.alpha(shardColor) / 255f));
                c.drawRect(rf, fill);
            }
            c.restore();
        }
    }

    /** The black hole: a dark core with a glowing, spinning ring, opening up then closing. */
    private void drawHole(Canvas c, float t) {
        float open = t < 0.15f ? t / 0.15f : t > 0.85f ? (1 - t) / 0.15f : 1f;
        float R = 46 * dp * open;
        if (R < 1) return;
        fill.setShader(new android.graphics.RadialGradient(holeX, holeY, R * 3.2f,
                new int[]{0xFF000000, 0xFF000000, 0xAA7B2FF7, 0x44B44CFF, 0x00000000},
                new float[]{0f, 0.28f, 0.42f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(holeX, holeY, R * 3.2f, fill);
        fill.setShader(null);
        // spinning accretion ring
        line.setStrokeWidth(3 * dp);
        for (int k = 0; k < 3; k++) {
            float rr = R * (1.25f + k * 0.35f);
            float start = (t * 900 * swirlSign + k * 120) % 360;
            rf.set(holeX - rr, holeY - rr, holeX + rr, holeY + rr);
            line.setColor(a(k == 0 ? 0xFFFFFFFF : 0xFFB44CFF, 0.7f * open));
            c.drawArc(rf, start, 110, false, line);
        }
        fill.setColor(0xFF000000);
        c.drawCircle(holeX, holeY, R, fill);
    }

    void play(String id, Gest g, float lenMul) {
        int type = index(id);
        if (type < 0) return;
        Fx f = new Fx();
        f.type = type;
        f.g = g;
        f.start = SystemClock.uptimeMillis();
        float speedUp = id.equals("ripple") ? (float) Math.sqrt(Math.max(1, g.k)) : 1f;
        f.dur = type == 3 ? BASE_MS[type] : Math.max(40, Math.round(BASE_MS[type] * lenMul / speedUp));
        f.seed = rnd.nextLong();
        Random r = new Random(f.seed);
        int n = id.equals("fireworks") ? 48 : id.equals("confetti") ? 60 : id.equals("bubbles") ? 22
                : id.equals("sparks") ? 50 : id.equals("rocket") ? 24 : id.equals("quake") ? 5 : 0;
        f.p = new float[n][6];
        for (float[] q : f.p) for (int j = 0; j < 6; j++) q[j] = r.nextFloat();
        current = g;
        live.add(f);
        postInvalidateOnAnimation();
    }

    /** The finger moved (for the sparkle line). */
    void track(float x, float y) {
        if (current != null && current.releasedAt == 0) current.trail.add(new float[]{x, y});
        if (busy()) postInvalidateOnAnimation();
    }

    /** The finger lifted. */
    void release() {
        if (current != null && current.releasedAt == 0) current.releasedAt = SystemClock.uptimeMillis();
    }

    void clear() {
        live.clear();
        invalidate();
    }

    // ---------------------------------------------------------------- drawing

    private int col(Gest g, int i, float t) {
        if (g.rainbow) return Color.HSVToColor(new float[]{(i * 37 + t * 360) % 360, 1f, 1f});
        return vivid(g.color);
    }

    /** Animations always use a bright version of the color, so a dark bar color doesn't leave dark trails. */
    static int vivid(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        if (hsv[1] < 0.12f) return 0xFFFFFFFF;            // greys and black become white
        hsv[1] = Math.max(hsv[1], 0.6f);
        hsv[2] = 1f;
        return Color.HSVToColor(hsv);
    }

    /** Fades out faster at the end so nothing lingers as a dim outline. */
    private static float clean(float alpha) {
        return alpha <= 0.3f ? 0f : (alpha - 0.3f) / 0.7f;
    }

    private static int a(int c, float alpha) {
        int al = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return (al << 24) | (c & 0x00FFFFFF);
    }

    private static float easeOut(float t) { return 1 - (1 - t) * (1 - t); }

    private float unit() { return Math.min(getWidth(), getHeight()); }

    private float diag() { return (float) Math.hypot(getWidth(), getHeight()); }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        // Shake: how far to push the backdrop this frame.
        float sx = 0, sy = 0;
        boolean shaking = false;
        for (Fx f : live) {
            if (f.type != 12 && f.type != 13) continue;
            float t = (now - f.start) / (float) f.dur;
            if (t > 1) continue;
            float amp = (f.type == 13 ? 26 : 10) * dp * f.g.k * (1 - t);
            sx += (rnd.nextFloat() * 2 - 1) * amp;
            sy += (rnd.nextFloat() * 2 - 1) * amp * (f.type == 13 ? 1f : 0.5f);
            shaking = true;
        }
        if (backdrop != null && (keepBackdrop || shaking)) {
            c.drawColor(0xFF000000);
            c.drawBitmap(backdrop, sx, sy, null);
        }

        for (int i = live.size() - 1; i >= 0; i--) {
            Fx f = live.get(i);
            float t = (now - f.start) / (float) f.dur;
            boolean alive;
            try {
                alive = draw(c, f, Math.min(1f, t), now, sx, sy);
            } catch (RuntimeException e) {
                alive = false;
            }
            if (!alive || (t >= 1 && f.type != 3)) live.remove(i);
        }
        fill.setShader(null);
        if (shards != null) drawShards(c, now);
        if (busy()) postInvalidateOnAnimation();
        else {
            if (!keepBackdrop) backdrop = null;
            if (onIdle != null) onIdle.run();
        }
    }

    private void glowLine(Canvas c, Path p, int color, float alpha, float width) {
        alpha = clean(alpha);
        if (alpha <= 0) return;
        line.setColor(a(color, alpha * 0.14f)); line.setStrokeWidth(width * 4); c.drawPath(p, line);
        line.setColor(a(color, alpha * 0.30f)); line.setStrokeWidth(width * 2.2f); c.drawPath(p, line);
        line.setColor(a(color, alpha * 0.95f)); line.setStrokeWidth(width); c.drawPath(p, line);
        line.setColor(a(0xFFFFFFFF, alpha)); line.setStrokeWidth(Math.max(1, width * 0.35f)); c.drawPath(p, line);
    }

    private void star(Canvas c, float x, float y, float s, int color) {
        line.setColor(color);
        line.setStrokeWidth(Math.max(1, s * 0.22f));
        c.drawLine(x - s, y, x + s, y, line);
        c.drawLine(x, y - s, x, y + s, line);
        line.setStrokeWidth(Math.max(1, s * 0.14f));
        float d = s * 0.5f;
        c.drawLine(x - d, y - d, x + d, y + d, line);
        c.drawLine(x - d, y + d, x + d, y - d, line);
    }

    /** Draws one effect. Returns false when it has finished. */
    private boolean draw(Canvas c, Fx f, float t, long now, float sx, float sy) {
        Gest g = f.g;
        float k = g.k, U = unit();
        float ox = g.x0, oy = g.y0, dx = g.dx, dy = g.dy, px = -dy, py = dx;
        double ang = Math.toDegrees(Math.atan2(dy, dx));
        Random r = new Random(f.seed);
        switch (IDS[f.type]) {
            case "flash": {
                if (g.bar == null) return false;
                float grow = (1 - t) * 6 * dp;
                rf.set(g.bar.left - grow, g.bar.top - grow, g.bar.right + grow, g.bar.bottom + grow);
                fill.setColor(a(col(g, 0, t), 0.95f * (1 - t)));
                c.drawRoundRect(rf, 6 * dp, 6 * dp, fill);
                rf.inset(rf.width() * 0.3f, 0);
                fill.setColor(a(0xFFFFFFFF, 0.6f * (1 - t)));
                c.drawRoundRect(rf, 4 * dp, 4 * dp, fill);
                return true;
            }
            case "ripple": {
                int n = 3 + Math.round(k * 1.5f);
                for (int i = 0; i < n; i++) {
                    float ti = t * 1.4f - i * 0.1f;
                    if (ti <= 0 || ti >= 1) continue;
                    float rad = easeOut(ti) * U * 0.6f * k;
                    float sweep = 110 - ti * 40;
                    line.setColor(a(col(g, i, t), (1 - ti) * 0.9f));
                    line.setStrokeWidth((1 - ti) * 9 * dp * Math.min(1.6f, k) + 1);
                    rf.set(ox - rad, oy - rad, ox + rad, oy + rad);
                    c.drawArc(rf, (float) ang - sweep / 2, sweep, false, line);
                }
                return true;
            }
            case "shockwave": {
                for (int i = 0; i < 2; i++) {
                    float ti = t * 1.2f - i * 0.2f;
                    if (ti <= 0 || ti >= 1) continue;
                    line.setColor(a(col(g, i * 3, t), 1 - ti));
                    line.setStrokeWidth((1 - ti) * 10 * dp + 1);
                    c.drawCircle(ox, oy, easeOut(ti) * U * 0.7f * k, line);
                }
                return true;
            }
            case "knuckle": {
                float alpha = 1;
                if (g.releasedAt > 0) alpha = 1 - (now - g.releasedAt) / 550f;
                if (alpha <= 0 || now - f.start > 8000) return false;
                ArrayList<float[]> tr = g.trail;
                if (tr.size() < 2) return true;
                path.reset();
                path.moveTo(tr.get(0)[0], tr.get(0)[1]);
                for (int i = 1; i < tr.size(); i++) path.lineTo(tr.get(i)[0], tr.get(i)[1]);
                glowLine(c, path, col(g, 0, t), alpha, 4 * dp);
                Random tw = new Random(f.seed + now / 60);
                for (int i = 0; i < 16; i++) {
                    float[] q = tr.get(tw.nextInt(tr.size()));
                    float s = (3 + tw.nextFloat() * 6) * dp;
                    star(c, q[0] + (tw.nextFloat() - 0.5f) * 14 * dp, q[1] + (tw.nextFloat() - 0.5f) * 14 * dp,
                            s, a(tw.nextBoolean() ? 0xFFFFFFFF : col(g, i, t), alpha));
                }
                return true;
            }
            case "comet": {
                float head = easeOut(t) * U * 1.1f * k;
                for (int j = 14; j >= 0; j--) {
                    float d = Math.max(0, head - j * 9 * dp * k);
                    fill.setColor(a(col(g, j, t), (1 - j / 15f) * (1 - t * 0.6f)));
                    c.drawCircle(ox + dx * d, oy + dy * d, (1 - j / 15f) * 8 * dp * k + 1, fill);
                }
                fill.setColor(a(0xFFFFFFFF, 1 - t * 0.5f));
                c.drawCircle(ox + dx * head, oy + dy * head, 4 * dp * k, fill);
                return true;
            }
            case "rocket": {
                float dist = t * t * U * 1.7f;
                // smoke left behind
                for (int i = 0; i < f.p.length; i++) {
                    float ti = i / (float) f.p.length * 0.9f;
                    if (t < ti) continue;
                    float age = t - ti;
                    float d = ti * ti * U * 1.7f;
                    float drift = (f.p[i][0] - 0.5f) * 30 * dp * age;
                    fill.setColor(a(0xFFB0B4BA, Math.max(0, 0.5f - age * 0.8f)));
                    c.drawCircle(ox + dx * d + px * drift, oy + dy * d + py * drift, (4 + age * 40) * dp, fill);
                }
                if (t < 0.18f) {
                    fill.setColor(a(0xFFFFE08A, 1 - t / 0.18f));
                    c.drawCircle(ox, oy, (1 - t / 0.18f) * 26 * dp, fill);
                }
                float L = 30 * dp * Math.min(1.5f, k), W = 11 * dp * Math.min(1.5f, k);
                c.save();
                c.translate(ox + dx * dist, oy + dy * dist);
                c.rotate((float) ang);
                // flame
                float fl = L * (0.5f + rnd.nextFloat() * 0.5f);
                path.reset();
                path.moveTo(-L / 2, -W * 0.35f); path.lineTo(-L / 2 - fl, 0); path.lineTo(-L / 2, W * 0.35f); path.close();
                fill.setColor(0xFFFF7A00); c.drawPath(path, fill);
                path.reset();
                path.moveTo(-L / 2, -W * 0.2f); path.lineTo(-L / 2 - fl * 0.55f, 0); path.lineTo(-L / 2, W * 0.2f); path.close();
                fill.setColor(0xFFFFE45C); c.drawPath(path, fill);
                // fins
                path.reset();
                path.moveTo(-L / 2, -W / 2); path.lineTo(-L / 2 - W * 0.4f, -W); path.lineTo(-L / 6, -W / 2); path.close();
                path.moveTo(-L / 2, W / 2); path.lineTo(-L / 2 - W * 0.4f, W); path.lineTo(-L / 6, W / 2); path.close();
                fill.setColor(col(g, 0, t)); c.drawPath(path, fill);
                // body + nose
                rf.set(-L / 2, -W / 2, L / 4, W / 2);
                fill.setColor(0xFFF2F4F7); c.drawRect(rf, fill);
                path.reset();
                path.moveTo(L / 4, -W / 2); path.lineTo(L / 2 + W * 0.3f, 0); path.lineTo(L / 4, W / 2); path.close();
                fill.setColor(col(g, 0, t)); c.drawPath(path, fill);
                fill.setColor(0xFF4FC3F7); c.drawCircle(0, 0, W * 0.22f, fill);
                c.restore();
                return true;
            }
            case "fireworks": {
                float bx = ox + dx * U * 0.55f * k, by = oy + dy * U * 0.55f * k;
                if (t < 0.28f) {
                    float e = easeOut(t / 0.28f);
                    float x = ox + (bx - ox) * e, y = oy + (by - oy) * e;
                    fill.setColor(0xFFFFFFFF);
                    c.drawCircle(x, y, 3.5f * dp, fill);
                    fill.setColor(a(col(g, 0, t), 0.6f));
                    c.drawCircle(x - dx * 8 * dp, y - dy * 8 * dp, 2.5f * dp, fill);
                    return true;
                }
                float tb = (t - 0.28f) / 0.72f;
                for (int i = 0; i < f.p.length; i++) {
                    double an = i * Math.PI * 2 / f.p.length + f.p[i][0] * 0.2;
                    float sp = (0.6f + f.p[i][1] * 0.5f) * U * 0.35f * k * easeOut(tb);
                    float x = bx + (float) Math.cos(an) * sp;
                    float y = by + (float) Math.sin(an) * sp + tb * tb * 60 * dp;
                    int cc = g.rainbow || f.p[i][2] > 0.5f ? Color.HSVToColor(new float[]{f.p[i][3] * 360, 0.9f, 1f}) : col(g, i, t);
                    fill.setColor(a(cc, 1 - tb));
                    c.drawCircle(x, y, 3 * dp * (1 - tb * 0.6f), fill);
                    if (f.p[i][4] > 0.7f) star(c, x, y, 5 * dp, a(0xFFFFFFFF, (1 - tb) * (rnd.nextBoolean() ? 1 : 0.3f)));
                }
                return true;
            }
            case "confetti": {
                for (int i = 0; i < f.p.length; i++) {
                    float[] q = f.p[i];
                    double an = Math.atan2(dy, dx) + (q[0] - 0.5) * Math.toRadians(80);
                    float sp = (0.4f + q[1] * 0.8f) * U * 0.9f * k;
                    float x = ox + (float) Math.cos(an) * sp * easeOut(t);
                    float y = oy + (float) Math.sin(an) * sp * easeOut(t) + t * t * U * 0.5f;
                    int cc = q[2] > 0.4f || g.rainbow ? Color.HSVToColor(new float[]{q[3] * 360, 0.85f, 1f}) : col(g, i, t);
                    fill.setColor(a(cc, t > 0.7f ? (1 - t) / 0.3f : 1));
                    c.save();
                    c.translate(x, y);
                    c.rotate(q[4] * 360 + t * 720 * (q[5] - 0.5f) * 2);
                    rf.set(-3 * dp, -5 * dp, 3 * dp, 5 * dp);
                    c.drawRect(rf, fill);
                    c.restore();
                }
                return true;
            }
            case "lightning": {
                if (f.bolts == null) f.bolts = makeLightning(g, f.seed);
                int bc = g.boltColor | 0xFF000000;
                // 1. The screen goes dark, then lightens again at the end.
                float dark = t < 0.06f ? t / 0.06f : t < 0.5f ? 1f : Math.max(0f, 1f - (t - 0.5f) / 0.5f);
                c.drawColor(a(0xFF000000, 0.75f * dark));
                // 2. Bolts race outward from the finger very fast.
                float rev = Math.min(1f, Math.max(0f, (t - 0.02f) / 0.14f));
                rev = 1 - (1 - rev) * (1 - rev);
                // 3. Strobe: bright while striking, a dip, a second strike, then fade.
                float bright;
                if (t < 0.2f) bright = 1f;
                else if (t < 0.27f) bright = 0.3f;
                else if (t < 0.36f) bright = 1f;
                else bright = Math.max(0f, 1f - (t - 0.36f) / 0.64f);
                Random fr = new Random(f.seed + (now - f.start) / 45);
                if (t > 0.36f && fr.nextFloat() < 0.18f) bright *= 0.55f;
                if (rev >= 1f && t < 0.24f) c.drawColor(a(bc, 0.22f * (1 - (t - 0.16f) / 0.08f)));   // flash as they land
                if (bright <= 0.02f) return true;
                for (Bolt bo : f.bolts) {
                    float[] tip = partialPath(bo, rev);
                    float bolt = bo.w * 1.6f;
                    // light follows the bolt: a glow travelling with its tip
                    if (rev < 1f && bo.w > 3 * dp) {
                        float rad = U * 0.35f;
                        fill.setShader(new android.graphics.RadialGradient(tip[0], tip[1], rad,
                                a(bc, 0.55f * bright), 0x00000000, Shader.TileMode.CLAMP));
                        c.drawCircle(tip[0], tip[1], rad, fill);
                        fill.setShader(null);
                    }
                    for (int L = 0; L < GLOW.length; L++) {
                        line.setColor(a(bc, GLOW_A[L] * bright));
                        line.setStrokeWidth(bolt * GLOW[L]);
                        c.drawPath(path, line);
                    }
                    line.setColor(a(bc, 0.92f * bright)); line.setStrokeWidth(bolt); c.drawPath(path, line);
                    line.setColor(a(0xFFFFFFFF, bright)); line.setStrokeWidth(Math.max(1f, bo.w * 0.7f)); c.drawPath(path, line);
                }
                // a bright burst where the strike starts
                if (t < 0.3f) {
                    float rad = U * 0.18f * (1 - t / 0.3f) + 1;
                    fill.setShader(new android.graphics.RadialGradient(ox, oy, rad, a(0xFFFFFFFF, 0.9f * (1 - t / 0.3f)), 0x00000000, Shader.TileMode.CLAMP));
                    c.drawCircle(ox, oy, rad, fill);
                    fill.setShader(null);
                }
                return true;
            }
            case "neon": {
                float e = Math.min(1, t * 3);
                float alpha = t < 0.33f ? 1 : 1 - (t - 0.33f) / 0.67f;
                float L = U * 1.2f * k * e;
                path.reset();
                path.moveTo(ox, oy);
                path.lineTo(ox + dx * L, oy + dy * L);
                glowLine(c, path, col(g, 0, t), alpha, 6 * dp);
                return true;
            }
            case "rainbow": {
                float D = diag();
                float center = t * D * 1.3f;
                for (int i = 0; i < 7; i++) {
                    float d = center - i * 11 * dp * k;
                    float cx = ox + dx * d, cy = oy + dy * d;
                    line.setColor(a(Color.HSVToColor(new float[]{i * 51, 1f, 1f}), 0.55f * (1 - t * 0.7f)));
                    line.setStrokeWidth(11 * dp * k);
                    c.drawLine(cx - px * D, cy - py * D, cx + px * D, cy + py * D, line);
                }
                return true;
            }
            case "edgeglow": {
                float alpha = (float) Math.sin(Math.PI * t);
                float w = 46 * dp * k;
                float x0 = g.side == Zone.LEFT ? 0 : getWidth(), x1 = g.side == Zone.LEFT ? w : getWidth() - w;
                fill.setShader(new LinearGradient(x0, 0, x1, 0, a(col(g, 0, t), 0.9f * alpha), 0x00000000, Shader.TileMode.CLAMP));
                c.drawRect(Math.min(x0, x1), 0, Math.max(x0, x1), getHeight(), fill);
                fill.setShader(null);
                return true;
            }
            case "shake": {
                if (backdrop == null) {
                    line.setColor(a(col(g, 0, t), 0.6f * (1 - t)));
                    line.setStrokeWidth(4 * dp);
                    c.drawRect(sx + 2 * dp, sy + 2 * dp, getWidth() + sx - 2 * dp, getHeight() + sy - 2 * dp, line);
                }
                return true;
            }
            case "quake": {
                float reveal = Math.min(1, t * 2.5f);
                float alpha = t > 0.7f ? (1 - t) / 0.3f : 1;
                for (int i = 0; i < f.p.length; i++) {
                    Random cr = new Random(f.seed + i * 31L);
                    double an = Math.atan2(dy, dx) + (cr.nextFloat() - 0.5) * 2.2;
                    float x = ox + sx, y = oy + sy;
                    path.reset();
                    path.moveTo(x, y);
                    int segs = 7;
                    for (int s = 0; s < segs * reveal; s++) {
                        an += (cr.nextFloat() - 0.5) * 1.1;
                        float len = (14 + cr.nextFloat() * 26) * dp * k;
                        x += (float) Math.cos(an) * len;
                        y += (float) Math.sin(an) * len;
                        path.lineTo(x, y);
                    }
                    line.setColor(a(0xFF000000, 0.85f * alpha));
                    line.setStrokeWidth(3 * dp);
                    c.drawPath(path, line);
                    line.setColor(a(0xFFFFFFFF, 0.35f * alpha));
                    line.setStrokeWidth(1 * dp);
                    c.drawPath(path, line);
                }
                if (backdrop == null) {
                    line.setColor(a(col(g, 0, t), 0.7f * (1 - t)));
                    line.setStrokeWidth(6 * dp);
                    c.drawRect(sx + 3 * dp, sy + 3 * dp, getWidth() + sx - 3 * dp, getHeight() + sy - 3 * dp, line);
                }
                return true;
            }
            case "colorflash": {
                c.drawColor(a(col(g, 0, t), 0.5f * (1 - t) * (1 - t)));
                return true;
            }
            case "bubbles": {
                for (int i = 0; i < f.p.length; i++) {
                    float[] q = f.p[i];
                    float ti = q[0] * 0.4f;
                    if (t < ti) continue;
                    float life = (t - ti) / (1 - ti);
                    float d = life * U * 0.9f * k * (0.5f + q[1]);
                    float wob = (float) Math.sin(life * 9 + q[2] * 6) * 12 * dp;
                    float spread = (q[3] - 0.5f) * 60 * dp;
                    float x = ox + dx * d + px * (wob + spread), y = oy + dy * d + py * (wob + spread);
                    float rad = (6 + q[4] * 12) * dp * Math.min(1.5f, k);
                    float alpha = life > 0.75f ? (1 - life) / 0.25f : 1;
                    line.setColor(a(col(g, i, t), 0.85f * alpha));
                    line.setStrokeWidth(2 * dp);
                    c.drawCircle(x, y, rad, line);
                    fill.setColor(a(0xFFFFFFFF, 0.7f * alpha));
                    c.drawCircle(x - rad * 0.35f, y - rad * 0.35f, rad * 0.22f, fill);
                }
                return true;
            }
            case "laser": {
                float alpha = t < 0.15f ? t / 0.15f : 1 - (t - 0.15f) / 0.85f;
                float D = diag();
                path.reset();
                path.moveTo(ox, oy);
                path.lineTo(ox + dx * D, oy + dy * D);
                float w = 5 * dp * k * (1 + 0.3f * (float) Math.sin(now / 18.0));
                glowLine(c, path, col(g, 0, t), alpha, w);
                fill.setColor(a(0xFFFFFFFF, alpha));
                c.drawCircle(ox, oy, w * 1.6f, fill);
                return true;
            }
            case "starburst": {
                for (int i = 0; i < 18; i++) {
                    double an = Math.toRadians(i * 20 + r.nextFloat() * 10);
                    float len = easeOut(t) * U * 0.5f * k * (0.6f + r.nextFloat() * 0.6f);
                    float in = len * 0.3f;
                    line.setColor(a(col(g, i, t), 1 - t));
                    line.setStrokeWidth(3.5f * dp * (1 - t) + 1);
                    float cs = (float) Math.cos(an), sn = (float) Math.sin(an);
                    c.drawLine(ox + cs * in, oy + sn * in, ox + cs * len, oy + sn * len, line);
                }
                return true;
            }
            case "drop": {
                float bx = ox + dx * U * 0.45f * k, by = oy + dy * U * 0.45f * k;
                if (t < 0.35f) {
                    float e = (t / 0.35f) * (t / 0.35f);
                    fill.setColor(col(g, 0, t));
                    c.drawCircle(ox + (bx - ox) * e, oy + (by - oy) * e, 7 * dp * Math.min(1.5f, k), fill);
                    return true;
                }
                float tb = (t - 0.35f) / 0.65f;
                for (int i = 0; i < 3; i++) {
                    float ti = tb * 1.3f - i * 0.15f;
                    if (ti <= 0 || ti >= 1) continue;
                    line.setColor(a(col(g, i, t), 1 - ti));
                    line.setStrokeWidth((1 - ti) * 5 * dp + 1);
                    float rad = easeOut(ti) * U * 0.3f * k;
                    rf.set(bx - rad, by - rad * 0.55f, bx + rad, by + rad * 0.55f);
                    c.drawOval(rf, line);
                }
                return true;
            }
            case "glitch": {
                Random fr = new Random(f.seed + (now - f.start) / 50);
                for (int i = 0; i < 9; i++) {
                    int y = fr.nextInt(Math.max(1, getHeight()));
                    int h = Math.round((4 + fr.nextFloat() * 40) * dp);
                    int off = Math.round((fr.nextFloat() - 0.5f) * 60 * dp * k);
                    if (backdrop != null) {
                        Rect src = new Rect(0, y, backdrop.getWidth(), Math.min(backdrop.getHeight(), y + h));
                        Rect dst = new Rect(off, y, backdrop.getWidth() + off, Math.min(backdrop.getHeight(), y + h));
                        c.drawBitmap(backdrop, src, dst, null);
                    }
                    fill.setColor(a(i % 3 == 0 ? 0xFF00FFFF : i % 3 == 1 ? 0xFFFF00FF : col(g, i, t), 0.35f * (1 - t)));
                    c.drawRect(off, y, getWidth() + off, y + h, fill);
                }
                return true;
            }
            case "sparks": {
                for (int i = 0; i < f.p.length; i++) {
                    float[] q = f.p[i];
                    double an = Math.atan2(dy, dx) + (q[0] - 0.5) * Math.toRadians(80);
                    float sp = (0.3f + q[1] * 0.9f) * U * 0.7f * k;
                    float vx = (float) Math.cos(an), vy = (float) Math.sin(an);
                    float x = ox + vx * sp * easeOut(t), y = oy + vy * sp * easeOut(t) + t * t * 50 * dp;
                    float tail = 12 * dp * (1 - t) + 2;
                    int cc = g.rainbow ? col(g, i, t) : (q[2] > 0.5f ? 0xFFFFD54F : (q[2] > 0.25f ? 0xFFFFFFFF : col(g, i, t)));
                    line.setColor(a(cc, 1 - t));
                    line.setStrokeWidth(2 * dp);
                    c.drawLine(x, y, x - vx * tail, y - vy * tail, line);
                }
                return true;
            }
            case "vortex": {
                float cx = ox + dx * U * 0.35f * k, cy = oy + dy * U * 0.35f * k;
                for (int arm = 0; arm < 3; arm++) {
                    for (int j = 0; j < 16; j++) {
                        double an = Math.toRadians(arm * 120 + j * 22 + t * 720);
                        float rad = j * 5 * dp * k * (1 - t * 0.6f);
                        fill.setColor(a(col(g, j + arm * 5, t), (1 - t) * (1 - j / 20f)));
                        c.drawCircle(cx + (float) Math.cos(an) * rad, cy + (float) Math.sin(an) * rad, 3 * dp, fill);
                    }
                }
                return true;
            }
            default:
                return false;
        }
    }
}
