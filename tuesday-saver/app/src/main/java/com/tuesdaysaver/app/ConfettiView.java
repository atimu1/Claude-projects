package com.tuesdaysaver.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** Little coupons thrown over the screen when perks come in. */
@SuppressLint("ViewConstructor")
final class ConfettiView extends View {
    private static final int N = 130;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] s = new float[N * 6];
    private final float d, power;
    private final int[] colors;
    private long t0;

    ConfettiView(Context c, int accent, float power) {
        super(c);
        this.power = power;
        d = getResources().getDisplayMetrics().density;
        colors = new int[]{accent, 0xFFFFFFFF, 0xFFFFD166, 0xFF5BE7C4};
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void pop() {
        if (power < 0.01f) return;
        Random r = new Random();
        for (int i = 0; i < s.length; i++) s[i] = r.nextFloat();
        t0 = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (t0 == 0) return;
        float t = (SystemClock.uptimeMillis() - t0) / 1000f, w = getWidth(), h = getHeight();
        if (t > 2.6f) { t0 = 0; return; }
        int n = Math.round(N * (0.2f + 0.8f * power));
        for (int i = 0; i < n; i++) {
            float a = s[i * 6], b = s[i * 6 + 1], e = s[i * 6 + 2], f = s[i * 6 + 3], g = s[i * 6 + 4], k = s[i * 6 + 5];
            boolean left = i % 2 == 0;
            float vx = (left ? 1 : -1) * w * (0.15f + 0.8f * a), vy = -h * (0.55f + 0.65f * b);
            float drag = (1 - (float) Math.exp(-1.6f * t)) / 1.6f;
            float x = (left ? 0 : w) + vx * drag * 1.5f + (float) Math.sin(t * 4 + g * 6) * 10 * d, y = h * 0.72f + vy * drag * 1.5f + 0.32f * h * t * t;
            float fade = Math.min(1, (2.6f - t) / 0.6f);
            p.setColor(Look.alpha(colors[i % colors.length], 0.95f * fade));
            c.save();
            c.translate(x, y);
            c.rotate(360 * (e + t * (k - 0.5f) * 3));
            c.scale(1, (float) Math.cos(t * (5 + 6 * f) + g * 6));
            float sw = d * (5 + 6 * f), sh = sw * 0.55f;
            c.drawRoundRect(-sw, -sh, sw, sh, d * 2, d * 2, p);
            c.restore();
        }
        postInvalidateOnAnimation();
    }
}
