package com.fanswitch.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

/** One thermostat: a fan that spins up and coasts down, air streaming off it, and a switch. */
@SuppressLint("ViewConstructor")
final class FanCard extends FrameLayout {
    private static final int AIR = 26;
    private final float d;
    private final TextView name, note;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path blade = new Path();
    private final RectF box = new RectF();
    private final Random rnd = new Random();
    /** Air: how far along 0..1, lane, speed, wobble. */
    private final float[][] air = new float[AIR][4];
    private final int ink, muted, accent;
    private final float fxSpeed, fxAir, fxGlow;
    private RadialGradient glow;
    private float glowAt = -1;
    private float angle, speed, lit, knob = -1;
    private boolean on, busy;
    private long last;

    FanCard(Context c, Look look, int ink, int muted, int accent) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        this.ink = ink; this.muted = muted; this.accent = accent;
        fxSpeed = look.fx("fx_speed", 60);
        fxAir = look.fx("fx_air", 60);
        fxGlow = look.fx("fx_glow", 60);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
        setMinimumHeight(px(92));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        name = label(17, ink, true);
        note = label(13, muted, false);
        words.addView(name);
        words.addView(note);
        LayoutParams lp = new LayoutParams(-1, -2, android.view.Gravity.CENTER_VERTICAL);
        lp.setMargins(px(88), px(14), px(84), px(14));
        addView(words, lp);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        // One blade reaching out from the middle, size 1; the others are turned copies.
        blade.moveTo(0, 0);
        blade.cubicTo(-0.42f, -0.30f, -0.52f, -0.86f, -0.02f, -0.98f);
        blade.cubicTo(0.44f, -0.98f, 0.52f, -0.52f, 0.22f, -0.10f);
        blade.close();
        for (float[] a : air) fresh(a, rnd.nextFloat());
    }

    private TextView label(int sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private int px(float v) { return Math.round(v * d); }

    private void fresh(float[] a, float at) {
        a[0] = at;
        a[1] = rnd.nextFloat() * 2 - 1;
        a[2] = 0.6f + 0.8f * rnd.nextFloat();
        a[3] = rnd.nextFloat() * 6.28f;
    }

    void show(String title, String text, boolean on, boolean busy, boolean bad) {
        name.setText(title);
        note.setText(text);
        note.setTextColor(bad ? 0xFFFF7B72 : muted);
        this.on = on;
        this.busy = busy;
        if (knob < 0) { knob = on ? 1 : 0; lit = knob; speed = knob; }   // no show when the app opens
        setContentDescription(title + ", " + text + ". Double tap to turn the fan " + (on ? "off" : "on"));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float to = on ? 1 : 0;
        // A heavy fan: quick to get going, slow to coast down.
        speed += (to - speed) * Math.min(1, dt * (on ? 1.6f : 0.9f));
        lit += (to - lit) * Math.min(1, dt * 5);
        knob += (to - knob) * Math.min(1, dt * 12);
        if (!on && speed < 0.004f) speed = 0;
        float turn = speed * (220 + 1500 * fxSpeed);
        angle = (angle + turn * dt) % 360;

        float w = getWidth(), h = getHeight(), r = px(28), cx = px(46), cy = h / 2;
        box.set(0, 0, w, h);
        p.setShader(null);
        p.setColor(Look.alpha(ink, 0.09f));
        c.drawRoundRect(box, px(20), px(20), p);
        p.setColor(Look.alpha(accent, 0.13f * lit));
        c.drawRoundRect(box, px(20), px(20), p);

        // glow behind the fan
        if (fxGlow > 0.01f && lit > 0.01f) {
            if (glow == null || glowAt != h) {
                glow = new RadialGradient(cx, cy, r * 2.3f, Look.alpha(accent, 0.75f), Look.alpha(accent, 0), Shader.TileMode.CLAMP);
                glowAt = h;
            }
            p.setShader(glow);
            float beat = 0.85f + 0.15f * (float) Math.sin(now / 420.0);
            p.setAlpha(Math.round(255 * fxGlow * lit * beat));
            c.save();
            c.clipRect(0, 0, w, h);
            c.drawCircle(cx, cy, r * 2.3f, p);
            c.restore();
            p.setShader(null);
            p.setAlpha(255);
        }

        // air streaming off it
        if (fxAir > 0.01f && speed > 0.02f) {
            float run = w - cx - r;
            int n = Math.round(AIR * Math.min(1, 0.25f + fxAir));
            for (int i = 0; i < n; i++) {
                float[] a = air[i];
                a[0] += dt * a[2] * speed * (0.35f + 0.9f * fxSpeed);
                if (a[0] > 1) fresh(a, 0);
                float u = a[0], x = cx + r + run * u;
                float y = cy + a[1] * h * (0.18f + 0.26f * u) + (float) Math.sin(a[3] + u * 9 + now / 500.0) * px(3);
                float fade = (float) Math.sin(Math.PI * Math.min(1, u * 1.02f));
                line.setColor(Look.alpha(accent, 0.55f * fxAir * speed * fade));
                line.setStrokeWidth(d * (1 + 1.2f * (1 - u)));
                c.drawLine(x, y, Math.min(w - px(6), x + px(10 + 26 * a[2]) * speed), y, line);
            }
        }

        // the fan, with faint ghosts of where the blades just were
        int blades = mix(muted, accent, lit);
        line.setStrokeWidth(d * 1.6f);
        line.setColor(Look.alpha(blades, 0.45f));
        c.drawCircle(cx, cy, r + px(3), line);
        int ghosts = speed > 0.15f ? 4 : 0;
        for (int g = ghosts; g >= 0; g--) {
            p.setColor(Look.alpha(blades, g == 0 ? 0.95f - 0.35f * speed : 0.16f * speed));
            c.save();
            c.translate(cx, cy);
            c.rotate(angle - g * 13 * speed);
            c.scale(r, r);
            for (int i = 0; i < 4; i++) { c.drawPath(blade, p); c.rotate(90); }
            c.restore();
        }
        p.setColor(mix(blades, 0xFFFFFFFF, 0.55f));
        c.drawCircle(cx, cy, r * 0.17f, p);

        // the switch
        float sw = px(56), sh = px(32), sx = w - px(16) - sw, sy = cy - sh / 2;
        box.set(sx, sy, sx + sw, sy + sh);
        p.setColor(mix(Look.alpha(ink, 0.22f), accent, knob));
        c.drawRoundRect(box, sh / 2, sh / 2, p);
        float beat = busy ? 0.82f + 0.18f * (float) Math.sin(now / 90.0) : 1;
        p.setColor(0xFFFFFFFF);
        c.drawCircle(sx + sh / 2 + (sw - sh) * knob, cy, (sh / 2 - px(4)) * beat, p);

        boolean moving = speed > 0 && fxSpeed + fxAir + fxGlow > 0 || busy || Math.abs(to - knob) > 0.002f || Math.abs(to - lit) > 0.002f;
        if (moving) postInvalidateOnAnimation(); else last = 0;
    }

    /** a → b, see-through part included. */
    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int o = 0;
        for (int s = 0; s < 32; s += 8) {
            int x = (a >>> s) & 255, y = (b >>> s) & 255;
            o |= Math.round(x + (y - x) * t) << s;
        }
        return o;
    }

    @Override
    public CharSequence getAccessibilityClassName() { return "android.widget.Switch"; }
}
