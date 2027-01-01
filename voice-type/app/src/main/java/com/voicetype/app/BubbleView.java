package com.voicetype.app;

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
import android.os.SystemClock;
import android.view.View;

/**
 * The floating button. Several designs (shapes), several icons inside, a color gradient,
 * and animations both while it waits on screen and while you talk.
 */
final class BubbleView extends View {
    static final int IDLE = 0, LISTENING = 1, WORKING = 2;

    static final String[] SHAPES = {"C curve", "Bell curve", "Pill", "Orb", "Drop", "Slim bar"};
    static final String[] ICONS = {"Bars", "Mic", "Dots", "Wave line", "Ring", "None"};
    static final String[] IDLE_ANIMS = {"None", "Breathe", "Glow", "Color shift", "Shimmer", "Float"};
    static final String[] TALK_ANIMS = {"None", "Pulse with voice", "Ripples", "Color swirl",
            "Glow with voice", "Rainbow"};

    /** Size at 100%. The few dp of spare room on the outer side are for glows and ripples. */
    static final int W_DP = 50, H_DP = 96;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zone = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final Path edge = new Path();     // the outline, for the glassy rim
    private final Path tmp = new Path();
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();
    private final float d;
    private final float[] levels = new float[5];
    private final Look look;
    private final android.graphics.PathEffect dash;
    private int state = IDLE;
    private float level;
    private boolean demo, leftSide, atBottom;

    // geometry of the built shape
    private float lastW = -1, lastH = -1;
    private int builtShape = -1;
    private float gx, gy, gs;          // icon centre and size
    private float ax, ay;              // the point it grows from

    BubbleView(Context c) {
        super(c);
        look = new Look(c);
        d = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // needed for the soft glow
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeCap(Paint.Cap.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        glow.setMaskFilter(new BlurMaskFilter(5 * d, BlurMaskFilter.Blur.NORMAL));
        dash = new android.graphics.DashPathEffect(new float[]{6 * d, 4 * d}, 0);
        zone.setPathEffect(dash);
    }

    private final Awake awake = new Awake(this);

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); awake.start(); }
    @Override protected void onDetachedFromWindow() { awake.stop(); super.onDetachedFromWindow(); }

    void setState(int s) {
        state = s;
        if (s != LISTENING) level = 0;
        invalidate();
    }

    int state() { return state; }

    void setDemo(boolean on) { demo = on; invalidate(); }

    // Colors picked up from the screen or keyboard; null-ish when using your own colors.
    private boolean auto;
    private int autoTop, autoBottom, curTop, curBottom;
    private boolean haveCur;

    /** Use these colors instead of your saved ones (they fade in smoothly). */
    void setAutoColors(int top, int bottom) {
        auto = true;
        autoTop = top;
        autoBottom = bottom;
        if (!haveCur) { curTop = top; curBottom = bottom; haveCur = true; }
        invalidate();
    }

    void clearAutoColors() {
        auto = false;
        haveCur = false;
        invalidate();
    }

    private boolean fading;

    /** Steps the shown colors toward the picked-up ones. */
    private void stepAuto() {
        int nt = mix(curTop, autoTop, 0.12f), nb = mix(curBottom, autoBottom, 0.12f);
        fading = nt != curTop || nb != curBottom;
        curTop = fading ? nt : autoTop;
        curBottom = fading ? nb : autoBottom;
    }

    void setLeftSide(boolean l) { leftSide = l; invalidate(); }

    /** Lying on its side at the bottom of the screen, its flat side on the bottom edge. */
    void setBottom(boolean b) {
        if (atBottom != b) { atBottom = b; lastW = -1; }
        invalidate();
    }

    /** Called often while listening with the loudest sound since the last call (0..1). */
    void setLevel(float l) {
        level = Math.max(l, level * 0.6f);
        invalidate();
    }

    // ---- shapes

    /** The drawn shape's outline box for a bubble of w × h px, lying on a right edge (edge at x = w). */
    android.graphics.RectF shapeBounds(float w, float h) {
        build(w, h);
        android.graphics.RectF r = new android.graphics.RectF();
        body.computeBounds(r, true);
        r.left = Math.max(0, r.left);
        r.right = Math.min(w, r.right);
        r.top = Math.max(0, r.top);
        r.bottom = Math.min(h, r.bottom);
        return r;
    }

    private void build(float w, float h) {
        body.reset();
        edge.reset();
        int kind = look.shape();
        float amp = w - 7 * d;                    // how far it sticks out (spare room for effects)
        float cy = h / 2f;
        ax = w; ay = cy; gy = cy;
        switch (kind) {
            case 1: bell(w, h, amp); break;
            case 2: pill(w, h, amp); break;
            case 3: orb(w, h, amp); break;
            case 4: drop(w, h, amp); break;
            case 5: slim(w, h); break;
            default: cCurve(w, h, amp);
        }
        lastW = w; lastH = h; builtShape = kind;
    }

    /**
     * Wide on the screen edge with a round tip. The sides run straight from the edge to the
     * tip and meet it where they touch the circle, so there's no dip at the top and bottom.
     */
    private void cCurve(float w, float h, float amp) {
        float cy = h / 2f;
        float rad = Math.min(amp * 0.46f, h * 0.22f);
        float cx = (w - amp) + rad;
        float ex = w, eTop = h * 0.03f, eBot = h * 0.97f;
        // where a straight line from the edge touches the circle
        double dTop = Math.hypot(ex - cx, eTop - cy);
        double base = Math.atan2(eTop - cy, ex - cx);
        double off = Math.acos(Math.min(1, rad / dTop));
        double aTop = base - off;                       // upper-left touching point
        double aBot = -aTop;                            // mirror below
        float tx = (float) (cx + rad * Math.cos(aTop)), ty = (float) (cy + rad * Math.sin(aTop));
        RectF oval = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
        float start = (float) Math.toDegrees(aTop);
        float sweep = -(360f - (float) Math.toDegrees(aBot - aTop));
        float jx = ex - (ex - tx) * 0.08f, jy = eTop + (ty - eTop) * 0.08f;   // just off the edge
        for (Path p : new Path[]{body, edge}) {
            p.moveTo(w + 1, 0);
            p.quadTo(ex, eTop * 0.3f, jx, jy);          // soft join at the edge
            p.lineTo(tx, ty);
            p.arcTo(oval, start, sweep, false);
            p.lineTo(jx, h - jy);
            p.quadTo(ex, h - eTop * 0.3f, w + 1, h);
        }
        body.close();
        gx = cx + rad * 0.12f;
        gs = rad * 1.5f;
    }

    /** A flat-topped bell curve. */
    private void bell(float w, float h, float amp) {
        float cy = h / 2f;
        float sigma = h * 0.255f;
        double g0 = Math.exp(-0.5 * Math.pow(cy / sigma, 4));
        body.moveTo(w + 1, 0);
        for (int i = 0; i <= 64; i++) {
            float y = h * i / 64;
            double g = (Math.exp(-0.5 * Math.pow(Math.abs(y - cy) / sigma, 4)) - g0) / (1 - g0);
            float x = (float) (w - amp * g);
            body.lineTo(x, y);
            if (i == 0) edge.moveTo(x, y); else edge.lineTo(x, y);
        }
        body.lineTo(w + 1, h);
        body.close();
        gx = w - amp * 0.46f;
        gs = amp * 0.62f;
    }

    /** A rounded tab: straight sides, fully round end. */
    private void pill(float w, float h, float amp) {
        float top = h * 0.16f, bottom = h * 0.84f;
        float rad = Math.min(amp, (bottom - top) / 2f);
        r.set(w - amp, top, w + rad, bottom);
        body.addRoundRect(r, rad, rad, Path.Direction.CW);
        edge.addRoundRect(r, rad, rad, Path.Direction.CW);
        gx = w - amp * 0.5f;
        gs = amp * 0.6f;
    }

    /** A floating circle just off the edge. */
    private void orb(float w, float h, float amp) {
        float rad = Math.min(amp - 3 * d, h * 0.6f) / 2f;
        float cx = w - 3 * d - rad;
        body.addCircle(cx, h / 2f, rad, Path.Direction.CW);
        edge.addCircle(cx, h / 2f, rad, Path.Direction.CW);
        gx = cx; gs = rad * 1.25f;
        ax = cx;
    }

    /** A circle with a smooth tail joining the edge, like a drop of water. */
    private void drop(float w, float h, float amp) {
        float cy = h / 2f;
        float rad = amp * 0.4f;
        float cx = w - amp + rad;
        Path circle = new Path();
        circle.addCircle(cx, cy, rad, Path.Direction.CW);
        Path tail = new Path();
        tail.moveTo(cx, cy - rad);
        tail.cubicTo(cx + rad * 0.9f, cy - rad, w - rad * 0.2f, cy - rad * 1.9f, w + 1, cy - rad * 2.1f);
        tail.lineTo(w + 1, cy + rad * 2.1f);
        tail.cubicTo(w - rad * 0.2f, cy + rad * 1.9f, cx + rad * 0.9f, cy + rad, cx, cy + rad);
        tail.close();
        body.op(circle, tail, Path.Op.UNION);
        edge.set(body);
        gx = cx; gs = rad * 1.25f;
    }

    /** A thin handle on the edge. */
    private void slim(float w, float h) {
        float bw = 10 * d;
        r.set(w - bw, h * 0.1f, w + bw, h * 0.9f);
        body.addRoundRect(r, bw, bw, Path.Direction.CW);
        edge.addRoundRect(r, bw, bw, Path.Direction.CW);
        gx = w - bw / 2f; gs = bw * 0.8f;
    }

    // ---- drawing

    @Override
    protected void onDraw(Canvas c) {
        // The design is drawn as if stuck to a right-hand edge. At the bottom, the canvas is turned
        // a quarter so that "edge" is the bottom of the screen.
        float fullW = atBottom ? getHeight() : getWidth(), fullH = atBottom ? getWidth() : getHeight();
        // Extra touch area around the design (Main → Activation area); not in the FX previews.
        float pad = 0;   // the press area is its own window now (see DictateService.placeTouch)
        float w = fullW - pad, h = fullH - 2 * pad;
        if (w <= 0 || h <= 0) return;
        if (w != lastW || h != lastH || look.shape() != builtShape) build(w, h);
        long t = SystemClock.uptimeMillis();
        boolean busy = state != IDLE;
        int anim = busy ? look.talkAnim() : look.idleAnim();
        double sp = (busy ? look.talkSpeed() : look.idleSpeed()) / 5.0;   // 0.2× … 2×
        double ph = t / 1000.0 * sp;                                      // seconds, at that speed
        if (state == LISTENING && demo) level = 0.35f + 0.4f * (float) Math.abs(Math.sin(ph * 2.3));
        float voice = state == LISTENING ? Math.min(1f, level * 1.5f)
                : state == WORKING ? 0.5f + 0.5f * (float) Math.sin(ph * 4) : 0f;

        // colors
        int top, bottom;
        boolean useAuto = auto && !demo && look.colorSource() != 0;
        if (useAuto) stepAuto(); else fading = false;
        int c1 = useAuto ? curTop : look.curve1(), c2 = useAuto ? curBottom : look.curve2();
        if (state == LISTENING) { top = look.listen(); bottom = mix(look.listen(), c2, 0.45f); }
        else if (state == WORKING) { top = look.work(); bottom = mix(look.work(), c2, 0.45f); }
        else { top = c1; bottom = c2; }

        float scale = 1f, dx = 0f, alphaMul = 1f, glowAmt = 0f, rot = 0f;
        boolean ripples = false, shimmer = false;
        double wave = 0.5 + 0.5 * Math.sin(ph * Math.PI);   // 0..1, one cycle per 2 s at 1×
        if (!busy) {
            switch (anim) {
                case 1: alphaMul = 0.5f + 0.5f * (float) wave; scale = 0.96f + 0.04f * (float) wave; break;
                case 2: glowAmt = 0.25f + 0.75f * (float) wave; break;
                case 3: rot = (float) (ph * 45 % 360); break;
                case 4: shimmer = true; break;
                case 5: dx = -3 * d * (float) wave; break;
                default: break;
            }
        } else {
            switch (anim) {
                case 1: scale = 0.9f + 0.1f * voice; break;
                case 2: ripples = true; break;
                case 3: rot = (float) (ph * 70 % 360); break;
                case 4: glowAmt = 0.2f + 0.8f * voice; break;
                case 5: {
                    float hue = (float) (ph * 90 % 360);
                    top = Color.HSVToColor(new float[]{hue, 0.85f, 1f});
                    bottom = Color.HSVToColor(new float[]{(hue + 70) % 360, 0.85f, 1f});
                    rot = (float) (ph * 40 % 360);
                    break;
                }
                default: break;
            }
        }
        int alpha = Math.round(look.bubbleOpacity() * alphaMul);

        c.save();
        if (atBottom) {
            c.translate(getWidth(), 0);
            c.rotate(90);
        } else if (leftSide) {
            c.scale(-1, 1, fullW / 2f, fullH / 2f);   // mirrored when docked on the left
        }
        if (false) {   // the press area draws its own outline now
            zone.setStyle(Paint.Style.FILL);
            zone.setPathEffect(null);
            zone.setColor(0x3300E5FF);
            r.set(0, 0, fullW + 20 * d, fullH);
            c.drawRoundRect(r, 14 * d, 14 * d, zone);
            zone.setStyle(Paint.Style.STROKE);
            zone.setPathEffect(dash);             // dashed outline
            zone.setStrokeWidth(1.5f * d);
            zone.setColor(0xCC00E5FF);
            r.set(d, d, fullW + 20 * d, fullH - d);
            c.drawRoundRect(r, 14 * d, 14 * d, zone);
        }
        c.translate(pad, pad);
        c.translate(dx, 0);
        c.scale(scale, scale, ax, ay);

        if (ripples) {                                   // rings spreading out from the bubble
            ring.setStrokeWidth(1.6f * d);
            for (int k = 0; k < 3; k++) {
                float p = (float) ((ph * 0.7 + k / 3.0) % 1.0);
                m.setScale(1 + 0.45f * p, 1 + 0.45f * p, ax, ay);
                body.transform(m, tmp);
                ring.setColor(Look.withAlpha(top, Math.round(alpha * (1 - p) * 0.7f)));
                c.drawPath(tmp, ring);
            }
        }
        if (glowAmt > 0) {                               // soft halo in the top color
            glow.setColor(Look.withAlpha(top, Math.round(Math.min(100, alpha * 1.1f) * glowAmt)));
            c.drawPath(body, glow);
        }

        LinearGradient grad = new LinearGradient(w, 0, 0, h,
                new int[]{Look.withAlpha(top, alpha), Look.withAlpha(mix(top, bottom, 0.5f), alpha),
                        Look.withAlpha(bottom, alpha)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        if (rot != 0) {
            m.setRotate(rot, w / 2f, h / 2f);
            grad.setLocalMatrix(m);
        }
        fill.setShader(grad);
        c.drawPath(body, fill);

        if (shimmer) {                                   // a band of light sweeping down
            float p = (float) ((ph * 0.45) % 1.0);
            float y0 = -h * 0.6f + p * h * 2.2f;
            shine.setShader(new LinearGradient(0, y0 - h * 0.25f, w * 0.4f, y0 + h * 0.25f,
                    new int[]{0x00FFFFFF, Look.withAlpha(0xFFFFFFFF, Math.round(alpha * 0.45f)), 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            c.save();
            c.clipPath(body);
            c.drawRect(0, 0, w, h, shine);
            c.restore();
        }

        // glassy highlight along the outline
        rim.setStrokeWidth(1.2f * d);
        rim.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x00FFFFFF, Look.withAlpha(0xFFFFFFFF, Math.round(alpha * 0.55f)), 0x00FFFFFF},
                null, Shader.TileMode.CLAMP));
        c.drawPath(edge, rim);

        drawIcon(c, t, voice, alphaMul);
        c.restore();

        // battery: 60 frames a second while you talk, ~15 while waiting, none with the screen off
        if (!awake.on) return;
        if (busy) postInvalidateDelayed(16);
        else if (fading) postInvalidateDelayed(40);
        else if (anim != 0) postInvalidateDelayed(66);
    }

    // ---- icons

    private void drawIcon(Canvas c, long t, float voice, float alphaMul) {
        int kind = look.icon();
        if (kind == 5) return;
        int a = Math.round(look.barsOpacity() * (0.6f + 0.4f * alphaMul));
        ink.setColor(Look.withAlpha(look.bars(), a));
        ink.setStyle(Paint.Style.FILL);
        ink.setStrokeCap(Paint.Cap.ROUND);
        float s = gs;
        c.save();
        if (atBottom) c.rotate(-90, gx, gy);   // keep the icon upright when lying on its side
        switch (kind) {
            case 1: mic(c, s, voice); break;
            case 2: dots(c, s, t, voice); break;
            case 3: waveLine(c, s, t, voice); break;
            case 4: ringIcon(c, s, voice); break;
            default: bars(c, s, t);
        }
        c.restore();
    }

    private void bars(Canvas c, float s, long t) {
        float bw = s / 11f, gap = s / 11f;
        float total = 5 * bw + 4 * gap;
        float x0 = gx - total / 2f;
        float maxH = s * 0.9f, minH = bw * 1.4f;
        float[] idle = {0.25f, 0.6f, 1f, 0.6f, 0.25f};
        for (int i = 0; i < 5; i++) {
            float target;
            if (state == LISTENING) {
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
            r.set(x, gy - bh / 2f, x + bw, gy + bh / 2f);
            c.drawRoundRect(r, bw / 2f, bw / 2f, ink);
        }
    }

    private void mic(Canvas c, float s, float voice) {
        float cw = s * 0.34f, ch = s * 0.5f;
        float top = gy - s * 0.45f;
        r.set(gx - cw / 2, top, gx + cw / 2, top + ch);
        c.drawRoundRect(r, cw / 2, cw / 2, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(s * 0.08f);
        float uw = s * 0.56f;
        r.set(gx - uw / 2, top + ch * 0.35f, gx + uw / 2, top + ch * 1.15f);
        c.drawArc(r, 0, 180, false, ink);
        c.drawLine(gx, top + ch * 1.15f, gx, gy + s * 0.45f, ink);
        if (voice > 0.05f) {                            // a halo that grows with your voice
            ink.setAlpha(Math.round(ink.getAlpha() * 0.5f * voice));
            c.drawCircle(gx, gy, s * (0.55f + 0.2f * voice), ink);
        }
        ink.setStyle(Paint.Style.FILL);
    }

    private void dots(Canvas c, float s, long t, float voice) {
        float rad = s * 0.1f, gap = s * 0.32f;
        for (int i = 0; i < 3; i++) {
            float bounce = 0;
            if (state != IDLE) bounce = (float) Math.sin(t / 120.0 - i * 0.9) * s * 0.22f * (0.4f + 0.6f * voice);
            c.drawCircle(gx + (i - 1) * gap, gy - bounce, rad, ink);
        }
    }

    private void waveLine(Canvas c, float s, long t, float voice) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(s * 0.09f);
        tmp.reset();
        float amp = s * (state == IDLE ? 0.12f : 0.12f + 0.3f * voice);
        for (int i = 0; i <= 24; i++) {
            float x = gx - s / 2 + s * i / 24f;
            float env = (float) Math.sin(Math.PI * i / 24.0);       // fades at both ends
            float y = gy + (float) Math.sin(i / 24.0 * Math.PI * 3 + t / 160.0) * amp * env;
            if (i == 0) tmp.moveTo(x, y); else tmp.lineTo(x, y);
        }
        c.drawPath(tmp, ink);
        ink.setStyle(Paint.Style.FILL);
    }

    private void ringIcon(Canvas c, float s, float voice) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(s * 0.09f);
        c.drawCircle(gx, gy, s * (0.32f + 0.12f * voice), ink);
        ink.setStyle(Paint.Style.FILL);
        c.drawCircle(gx, gy, s * 0.11f, ink);
    }

    private static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * f) << 16)
                | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
    }
}
