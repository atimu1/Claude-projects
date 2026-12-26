package com.voicetype.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** A sideways bell curve on the screen edge with a color gradient and the mic bars in it. */
final class BubbleView extends View {
    static final int IDLE = 0, LISTENING = 1, WORKING = 2;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF r = new RectF();
    private final float density;
    private final float[] levels = new float[5];
    private int state = IDLE;
    private float level; // 0..1, loudness of the mic
    private final Look look;
    private boolean demo;
    private boolean leftSide; // stuck to the left edge: flat side on the left

    BubbleView(Context c) {
        super(c);
        look = new Look(c);
        density = c.getResources().getDisplayMetrics().density;
        bar.setStyle(Paint.Style.FILL);
    }

    void setState(int s) {
        state = s;
        if (s != LISTENING) level = 0;
        invalidate();
    }

    int state() { return state; }

    void setDemo(boolean d) { demo = d; invalidate(); }

    void setLeftSide(boolean l) { leftSide = l; invalidate(); }

    /** Called often while listening with the loudest sound since the last call (0..1). */
    void setLevel(float l) {
        level = Math.max(l, level * 0.6f);
        invalidate();
    }

    /** Size at 100%: a narrow, tall window so the bell curve can taper into the screen edge. */
    static final int W_DP = 44, H_DP = 96;

    private final android.graphics.Paint rim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path();
    private float lastW = -1, lastH = -1;

    private int builtShape = -1;

    /** Builds the bubble's outline for the chosen shape. */
    private void buildCurve(float w, float h) {
        shape.reset();
        curve.reset();
        int kind = look.shape();
        if (kind == 1) buildBell(w, h);
        else if (kind == 2) buildPill(w, h);
        else buildC(w, h);
        lastW = w;
        lastH = h;
        builtShape = kind;
    }

    /**
     * Wide where it meets the screen edge, then a smooth round "C" bulging out: soft shoulders
     * flare out of the edge and flow into a half circle, with no corners anywhere.
     */
    private void buildC(float w, float h) {
        float amp = w - 1.5f * density;            // how far it sticks out
        float cy = h / 2f;
        float r = Math.min(amp * 0.62f, h * 0.30f); // radius of the round tip
        float cx = (w - amp) + r;                  // centre of the tip's circle
        float top = cy - r, bottom = cy + r;
        RectF oval = new RectF(cx - r, top, cx + r, bottom);
        for (Path pth : new Path[]{shape, curve}) {
            pth.moveTo(w, 0);
            // shoulder: leaves the edge straight down, arrives level with the tip's top
            pth.cubicTo(w, top * 0.55f, cx + (w - cx) * 0.35f, top, cx, top);
            pth.arcTo(oval, 270, -180, false);     // the C itself
            pth.cubicTo(cx + (w - cx) * 0.35f, bottom, w, h - (h - bottom) * 0.55f, w, h);
        }
        shape.close();
    }

    /** A flat-topped bell curve (the previous look). */
    private void buildBell(float w, float h) {
        float amp = w - 1.5f * density;
        float cy = h / 2f;
        float sigma = h * 0.255f;
        double g0 = Math.exp(-0.5 * Math.pow(cy / sigma, 4));
        int steps = 64;
        shape.moveTo(w, 0);
        for (int i = 0; i <= steps; i++) {
            float y = h * i / steps;
            double g = Math.exp(-0.5 * Math.pow(Math.abs(y - cy) / sigma, 4));
            g = (g - g0) / (1 - g0);
            float x = (float) (w - amp * g);
            shape.lineTo(x, y);
            if (i == 0) curve.moveTo(x, y); else curve.lineTo(x, y);
        }
        shape.lineTo(w, h);
        shape.close();
    }

    /** A rounded tab: straight sides, fully round end. */
    private void buildPill(float w, float h) {
        float amp = w - 1.5f * density;
        float top = h * 0.14f, bottom = h * 0.86f;
        float r = Math.min(amp, (bottom - top) / 2f);
        RectF rr = new RectF(w - amp, top, w + r, bottom);
        shape.addRoundRect(rr, r, r, Path.Direction.CCW);
        curve.moveTo(w, top);
        curve.lineTo(w - amp + r, top);
        curve.arcTo(new RectF(w - amp, top, w - amp + 2 * r, top + 2 * r), 270, -90, false);
        curve.lineTo(w - amp, bottom - r);
        curve.arcTo(new RectF(w - amp, bottom - 2 * r, w - amp + 2 * r, bottom), 180, -90, false);
        curve.lineTo(w, bottom);
    }

    /** Idle breathing: a brightness factor between ~0.45 and 1. */
    private float pulse(long t) {
        int speed = look.idlePulse();
        if (speed == 0 || state != IDLE) return 1f;
        float period = 7000f - speed * 550f;       // ~6.5 s per breath at the slowest
        double ph = (t % (long) period) / period * Math.PI * 2;
        return 0.45f + 0.55f * (float) (0.5 + 0.5 * Math.cos(ph));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w != lastW || h != lastH || look.shape() != builtShape) buildCurve(w, h);
        long t = SystemClock.uptimeMillis();

        c.save();
        if (leftSide) c.scale(-1, 1, w / 2f, h / 2f);   // mirrored when docked on the left

        // Gradient fill: your two curve colors when idle, the state color blended in otherwise.
        int top, bottom;
        if (state == LISTENING) { top = look.listen(); bottom = mix(look.listen(), look.curve2(), 0.45f); }
        else if (state == WORKING) { top = look.work(); bottom = mix(look.work(), look.curve2(), 0.45f); }
        else { top = look.curve1(); bottom = look.curve2(); }
        float breath = pulse(t);
        int alpha = Math.round(look.bubbleOpacity() * breath);
        android.graphics.LinearGradient grad = new android.graphics.LinearGradient(w, 0, 0, h,
                new int[]{Look.withAlpha(top, alpha), Look.withAlpha(mix(top, bottom, 0.5f), alpha),
                        Look.withAlpha(bottom, alpha)},
                new float[]{0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP);
        if (state != IDLE) {   // the colors slowly swirl while it's busy
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRotate((t / 12f) % 360f, w / 2f, h / 2f);
            grad.setLocalMatrix(m);
        }
        bg.setShader(grad);
        c.drawPath(shape, bg);

        // A thin, soft highlight along the curve for a glassy edge.
        rim.setStyle(android.graphics.Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * density);
        rim.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        rim.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                new int[]{0x00FFFFFF, Look.withAlpha(0xFFFFFFFF, Math.round(alpha * 0.55f)), 0x00FFFFFF},
                null, android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(curve, rim);

        // The mic bars sit in the fattest part of the curve.
        bar.setColor(Look.withAlpha(look.bars(), Math.round(look.barsOpacity() * (0.55f + 0.45f * breath))));
        float bw = 2.4f * density, gap = 2.4f * density;
        float total = 5 * bw + 4 * gap;
        float cx = w - (w - 1.5f * density) * 0.46f;
        float x0 = cx - total / 2f;
        float cy = h / 2f;
        float maxH = h * 0.24f, minH = 3.5f * density;
        float[] idle = {0.25f, 0.6f, 1f, 0.6f, 0.25f};

        for (int i = 0; i < 5; i++) {
            float target;
            if (state == LISTENING) {
                if (demo) level = 0.75f;
                float wobble = 0.55f + 0.45f * (float) Math.sin(t / 90.0 + i * 1.7);
                target = Math.max(0.12f, Math.min(1f, level * 1.4f * wobble * (0.6f + idle[i] * 0.4f)));
            } else if (state == WORKING) {
                target = 0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(t / 140.0 - i * 0.9));
            } else {
                target = idle[i];
            }
            if (state == IDLE) levels[i] = target;
            else levels[i] += (target - levels[i]) * 0.35f;
            float bh = minH + (maxH - minH) * levels[i];
            float x = x0 + i * (bw + gap);
            r.set(x, cy - bh / 2f, x + bw, cy + bh / 2f);
            c.drawRoundRect(r, bw / 2f, bw / 2f, bar);
        }
        c.restore();
        if (state != IDLE) postInvalidateOnAnimation();
        else if (look.idlePulse() > 0) postInvalidateDelayed(66); // gentle: ~15 frames a second
    }

    private static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * f) << 16)
                | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
    }
}
