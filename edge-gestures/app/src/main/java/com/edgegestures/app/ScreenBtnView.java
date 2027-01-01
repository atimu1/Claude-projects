package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Draws one screen button. Every shape is drawn as if stuck to a right-hand edge, then the
 * canvas is turned for the bottom, top or left edge, the way the voice bubble lies at the bottom.
 */
@SuppressLint("ViewConstructor")
final class ScreenBtnView extends View {
    ScreenBtn b;
    boolean attached;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final Path tmp = new Path();
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();
    private final float d;

    private float lastW = -1, lastH = -1;
    private int builtShape = -1;
    private float gx, gy, gs, ax, ay;

    // colors picked up from the screen
    private boolean auto, haveCur, fading;
    private int autoTop, autoBottom, curTop, curBottom;

    private long pressAt = -10000;

    ScreenBtnView(Context c, ScreenBtn b) {
        super(c);
        this.b = b;
        d = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // for the soft glow
        rim.setStyle(Paint.Style.STROKE);
        ring.setStyle(Paint.Style.STROKE);
        glow.setMaskFilter(new BlurMaskFilter(5 * d, BlurMaskFilter.Blur.NORMAL));
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTypeface(Typeface.DEFAULT_BOLD);
    }

    private final Awake awake = new Awake(this);

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); awake.start(); }
    @Override protected void onDetachedFromWindow() { awake.stop(); super.onDetachedFromWindow(); }

    void set(ScreenBtn nb) {
        if (nb.shape != b.shape || nb.edge != b.edge) lastW = -1;
        b = nb;
        if (b.colorSrc == 0) { auto = false; haveCur = false; }
        invalidate();
    }

    void setAutoColors(int top, int bottom) {
        auto = true;
        autoTop = top;
        autoBottom = bottom;
        if (!haveCur) { curTop = top; curBottom = bottom; haveCur = true; }
        invalidate();
    }

    void pressed() {
        pressAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private boolean onBottom() { return b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP; }

    /** The drawn shape's size in dp: {along the edge, out from the edge}. */
    float[] visibleDp() {
        float w = b.depth * d, h = b.len * d;
        build(w, h);
        RectF box = new RectF();
        body.computeBounds(box, true);
        float along = Math.min(h, box.bottom) - Math.max(0, box.top);
        float out = w - Math.max(0, box.left);
        lastW = -1;   // rebuild for the real view size on the next draw
        return new float[]{Math.max(6, along / d), Math.max(4, out / d)};
    }

    // ---- shapes (right-edge frame: the edge is at x = w)

    private void build(float w, float h) {
        body.reset();
        float amp = w - 7 * d;
        ax = w; ay = h / 2f; gy = h / 2f;
        switch (b.shape) {
            case 1: bell(w, h, amp); break;
            case 2: pill(w, h, amp); break;
            case 3: orb(w, h, amp); break;
            case 4: drop(w, h, amp); break;
            case 5: slim(w, h); break;
            case 6: square(w, h, amp); break;
            case 7: diamond(w, h, amp); break;
            default: cCurve(w, h, amp);
        }
        lastW = w; lastH = h; builtShape = b.shape;
    }

    private void cCurve(float w, float h, float amp) {
        float cy = h / 2f;
        float rad = Math.max(4 * d, Math.min(amp * 0.46f, h * 0.22f));
        float cx = (w - amp) + rad;
        float ex = w, eTop = h * 0.03f;
        double dTop = Math.hypot(ex - cx, eTop - cy);
        double base = Math.atan2(eTop - cy, ex - cx);
        double off = Math.acos(Math.min(1, rad / dTop));
        double aTop = base - off, aBot = -aTop;
        float tx = (float) (cx + rad * Math.cos(aTop)), ty = (float) (cy + rad * Math.sin(aTop));
        RectF oval = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
        float start = (float) Math.toDegrees(aTop);
        float sweep = -(360f - (float) Math.toDegrees(aBot - aTop));
        float jx = ex - (ex - tx) * 0.08f, jy = eTop + (ty - eTop) * 0.08f;
        body.moveTo(w + 1, 0);
        body.quadTo(ex, eTop * 0.3f, jx, jy);
        body.lineTo(tx, ty);
        body.arcTo(oval, start, sweep, false);
        body.lineTo(jx, h - jy);
        body.quadTo(ex, h - eTop * 0.3f, w + 1, h);
        body.close();
        gx = cx + rad * 0.12f;
        gs = rad * 1.5f;
    }

    private void bell(float w, float h, float amp) {
        float cy = h / 2f, sigma = h * 0.255f;
        double g0 = Math.exp(-0.5 * Math.pow(cy / sigma, 4));
        body.moveTo(w + 1, 0);
        for (int i = 0; i <= 64; i++) {
            float y = h * i / 64;
            double g = (Math.exp(-0.5 * Math.pow(Math.abs(y - cy) / sigma, 4)) - g0) / (1 - g0);
            body.lineTo((float) (w - amp * g), y);
        }
        body.lineTo(w + 1, h);
        body.close();
        gx = w - amp * 0.46f;
        gs = amp * 0.62f;
    }

    private void pill(float w, float h, float amp) {
        float top = h * 0.16f, bottom = h * 0.84f;
        float rad = Math.min(amp, (bottom - top) / 2f);
        r.set(w - amp, top, w + rad, bottom);
        body.addRoundRect(r, rad, rad, Path.Direction.CW);
        gx = w - amp * 0.5f;
        gs = amp * 0.6f;
    }

    private void orb(float w, float h, float amp) {
        float rad = Math.min(amp - 3 * d, h * 0.9f) / 2f;
        float cx = w - 3 * d - rad;
        body.addCircle(cx, h / 2f, rad, Path.Direction.CW);
        gx = cx; gs = rad * 1.25f;
        ax = cx;
    }

    private void drop(float w, float h, float amp) {
        float cy = h / 2f, rad = amp * 0.4f, cx = w - amp + rad;
        Path circle = new Path();
        circle.addCircle(cx, cy, rad, Path.Direction.CW);
        Path tail = new Path();
        tail.moveTo(cx, cy - rad);
        tail.cubicTo(cx + rad * 0.9f, cy - rad, w - rad * 0.2f, cy - rad * 1.9f, w + 1, cy - rad * 2.1f);
        tail.lineTo(w + 1, cy + rad * 2.1f);
        tail.cubicTo(w - rad * 0.2f, cy + rad * 1.9f, cx + rad * 0.9f, cy + rad, cx, cy + rad);
        tail.close();
        body.op(circle, tail, Path.Op.UNION);
        gx = cx; gs = rad * 1.25f;
    }

    private void slim(float w, float h) {
        float bw = 10 * d;
        r.set(w - bw, h * 0.1f, w + bw, h * 0.9f);
        body.addRoundRect(r, bw, bw, Path.Direction.CW);
        gx = w - bw / 2f; gs = bw * 0.8f;
    }

    private void square(float w, float h, float amp) {
        float side = Math.min(amp - 3 * d, h * 0.9f);
        float cx = w - 3 * d - side / 2f, cy = h / 2f;
        r.set(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
        body.addRoundRect(r, side * 0.28f, side * 0.28f, Path.Direction.CW);
        gx = cx; gs = side * 0.62f; ax = cx;
    }

    private void diamond(float w, float h, float amp) {
        float rad = Math.min(amp - 3 * d, h * 0.9f) / 2f;
        float cx = w - 3 * d - rad, cy = h / 2f;
        body.moveTo(cx, cy - rad);
        body.lineTo(cx + rad, cy);
        body.lineTo(cx, cy + rad);
        body.lineTo(cx - rad, cy);
        body.close();
        gx = cx; gs = rad * 0.9f; ax = cx;
    }

    // ---- drawing

    private static int withAlpha(int c, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF); }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    @Override
    protected void onDraw(Canvas c) {
        float fullW = onBottom() ? getHeight() : getWidth(), fullH = onBottom() ? getWidth() : getHeight();
        float w = fullW, h = fullH;
        if (w <= 0 || h <= 0) return;
        if (w != lastW || h != lastH || b.shape != builtShape) build(w, h);
        long t = SystemClock.uptimeMillis();
        double ph = t / 1000.0 * (b.idleSpeed / 5.0);

        int top, bottom;
        boolean glass = b.colorSrc == 3;
        boolean cycling = b.colorSrc == ScreenBtn.CYCLE;
        boolean useAuto = auto && (b.colorSrc == 1 || b.colorSrc == 2);
        if (useAuto) {
            int nt = mix(curTop, autoTop, 0.12f), nb = mix(curBottom, autoBottom, 0.12f);
            fading = nt != curTop || nb != curBottom;
            curTop = fading ? nt : autoTop;
            curBottom = fading ? nb : autoBottom;
            top = curTop; bottom = curBottom;
        } else {
            fading = false;
            top = b.c1; bottom = b.c2;
        }

        if (cycling) {
            // each button drifts through the colors at its own pace, from its own starting point
            int seed = b.id.hashCode();
            double sp = 7 + Math.abs(seed % 9);                         // degrees a second
            float hue = (float) (((seed & 0xFFFF) % 360 + t / 1000.0 * sp + 25 * Math.sin(t / 5300.0 + seed)) % 360);
            if (hue < 0) hue += 360;
            float sat = b.scheme == 0 ? 0.9f : 0.8f, val = b.scheme == 0 ? 0.42f : 1f;
            top = Color.HSVToColor(new float[]{hue, sat, val});
            bottom = Color.HSVToColor(new float[]{(hue + 45) % 360, sat, b.scheme == 0 ? 0.18f : 0.7f});
        }
        // bright yellow while the flashlight is on
        boolean lit = b.flashY && Torch.on;
        if (lit) {
            top = 0xFFFFE04A;
            bottom = 0xFFFFA000;
            glass = false;
        }

        float scale = 1f, dx = 0f, alphaMul = 1f, glowAmt = 0f, rot = 0f, flash = 0f, sx = 1f, sy = 1f, spin = 0f;
        boolean shimmer = false;
        double wave = 0.5 + 0.5 * Math.sin(ph * Math.PI);
        switch (b.idle) {
            case 1: alphaMul = 0.55f + 0.45f * (float) wave; scale = 0.96f + 0.04f * (float) wave; break;
            case 2: glowAmt = 0.25f + 0.75f * (float) wave; break;
            case 3: rot = (float) (ph * 45 % 360); break;
            case 4: shimmer = true; break;
            case 5: dx = -3 * d * (float) wave; break;
            case 6: {
                float hue = (float) (ph * 60 % 360);
                top = Color.HSVToColor(new float[]{hue, 0.85f, 1f});
                bottom = Color.HSVToColor(new float[]{(hue + 70) % 360, 0.85f, 1f});
                break;
            }
            case 7: {   // two quick beats then a rest
                double k = (ph * 0.8) % 1.0;
                float beat = (float) (Math.exp(-Math.pow((k - 0.1) / 0.05, 2)) + 0.7 * Math.exp(-Math.pow((k - 0.28) / 0.05, 2)));
                scale = 1f + 0.08f * beat;
                break;
            }
            default: break;
        }

        // press animation, about 0.45 s
        float pt = (t - pressAt) / 450f;
        boolean pressing = pt >= 0 && pt < 1;
        boolean rippling = false;
        if (pressing) {
            float e = 1 - pt;
            switch (b.press) {
                case 1: scale *= 1f + 0.18f * (float) Math.sin(pt * Math.PI); break;
                case 2: rippling = true; break;
                case 3: flash = e; break;
                case 4: spin = 360f * (1 - e * e); break;
                case 5: sx = 1f - 0.22f * (float) Math.sin(pt * Math.PI); sy = 1f + 0.12f * (float) Math.sin(pt * Math.PI); break;
                case 6: rippling = true; glowAmt = Math.max(glowAmt, e); scale *= 1f + 0.1f * e; break;
                default: break;
            }
        }
        int alpha = Math.round((lit ? Math.max(b.opacity, 95) : b.opacity) * 2.55f * alphaMul);
        if (cycling && b.scheme == 0) glowAmt = Math.max(glowAmt, 0.55f);   // dark: a soft glow of its color
        if (lit) glowAmt = Math.max(glowAmt, 0.8f);

        c.save();
        switch (b.edge) {
            case ScreenBtn.BOTTOM: c.translate(getWidth(), 0); c.rotate(90); break;
            case ScreenBtn.TOP: c.translate(0, getHeight()); c.rotate(-90); break;
            case ScreenBtn.LEFT: c.scale(-1, 1, fullW / 2f, fullH / 2f); break;
            default: break;
        }
        c.translate(dx, 0);
        c.scale(scale * sx, scale * sy, ax, ay);
        if (spin != 0) c.rotate(spin, gx, gy);

        if (rippling) {
            ring.setStrokeWidth(2f * d);
            for (int k = 0; k < 2; k++) {
                float p = Math.min(1f, pt * 1.3f - k * 0.3f);
                if (p <= 0) continue;
                m.setScale(1 + 0.6f * p, 1 + 0.6f * p, ax, ay);
                body.transform(m, tmp);
                ring.setColor(withAlpha(top, Math.round(alpha * (1 - p))));
                c.drawPath(tmp, ring);
            }
        }
        if (glowAmt > 0) {
            glow.setColor(withAlpha(top, Math.round(Math.min(255, alpha * 1.1f) * glowAmt)));
            c.drawPath(body, glow);
        }
        LinearGradient grad = glass
                // frosted glass: pale and see-through, lighter at the outer side, with a faint tint of color 1
                ? new LinearGradient(0, 0, w, 0,
                        new int[]{withAlpha(mix(0xFFFFFFFF, b.c1, 0.15f), Math.round(alpha * 0.42f)),
                                withAlpha(mix(0xFFB0B8C0, b.c1, 0.1f), Math.round(alpha * 0.26f)),
                                withAlpha(0xFF6E7781, Math.round(alpha * 0.34f))},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP)
                // curves keep the voice bubble's diagonal blend; thin and boxy shapes blend end to end
                // so both colors always show (a slim bar used to show only the first one)
                : new LinearGradient(b.shape <= 1 ? w : 0, 0, 0, h,
                new int[]{withAlpha(top, alpha), withAlpha(mix(top, bottom, 0.5f), alpha), withAlpha(bottom, alpha)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        if (rot != 0) {
            m.setRotate(rot, w / 2f, h / 2f);
            grad.setLocalMatrix(m);
        }
        // The press "Flash" leaves this paint's color nearly see-through, and a paint's alpha also
        // dims its gradient, so the button turned clear glass after one press. Reset it every frame.
        fill.setColor(0xFFFFFFFF);
        fill.setShader(grad);
        c.drawPath(body, fill);
        if (flash > 0) {
            fill.setShader(null);
            fill.setColor(withAlpha(0xFFFFFFFF, Math.round(200 * flash)));
            c.drawPath(body, fill);
        }
        if (shimmer) {
            float p = (float) ((ph * 0.45) % 1.0);
            float y0 = -h * 0.6f + p * h * 2.2f;
            shine.setShader(new LinearGradient(0, y0 - h * 0.25f, w * 0.4f, y0 + h * 0.25f,
                    new int[]{0x00FFFFFF, withAlpha(0xFFFFFFFF, Math.round(alpha * 0.45f)), 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            c.save();
            c.clipPath(body);
            c.drawRect(0, 0, w, h, shine);
            c.restore();
        }
        if (cycling && b.scheme == 2) {
            // glossy: a bright reflection across the outer half
            shine.setShader(new LinearGradient(w, 0, w * 0.35f, 0,
                    new int[]{withAlpha(0xFFFFFFFF, Math.round(alpha * 0.55f)), withAlpha(0xFFFFFFFF, Math.round(alpha * 0.12f)), 0x00FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.clipPath(body);
            c.drawRect(0, 0, w, h, shine);
            c.restore();
        }
        if (b.rim || glass) {
            rim.setStrokeWidth((glass ? 1.4f : 1.2f) * d);
            rim.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x00FFFFFF, withAlpha(0xFFFFFFFF, Math.round(alpha * 0.55f)), 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            c.drawPath(body, rim);
        }

        // the symbol, kept upright whatever edge the button is on
        if (b.symbol != null && !b.symbol.isEmpty()) {
            c.save();
            if (b.edge == ScreenBtn.BOTTOM) c.rotate(-90, gx, gy);
            else if (b.edge == ScreenBtn.TOP) c.rotate(90, gx, gy);
            else if (b.edge == ScreenBtn.LEFT) c.scale(-1, 1, gx, gy);
            ink.setColor(withAlpha(b.symColor, Math.round(b.symOpacity * 2.55f * (0.6f + 0.4f * alphaMul))));
            float size = gs * 0.95f * b.symSize / 100f;
            ink.setTextSize(Math.max(6 * d, size));
            Paint.FontMetrics fm = ink.getFontMetrics();
            c.drawText(b.symbol, gx, gy - (fm.ascent + fm.descent) / 2, ink);
            c.restore();
        }
        c.restore();

        // battery: idle effects at ~15 frames a second are plenty, and nothing at all while the screen is off
        if (!awake.on) return;
        if (pressing) postInvalidateOnAnimation();
        else if (fading) postInvalidateDelayed(40);
        else if (b.idle != 0) postInvalidateDelayed(66);
        else if (cycling) postInvalidateDelayed(120);
    }
}
