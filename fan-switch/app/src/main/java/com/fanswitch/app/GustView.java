package com.fanswitch.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** Wind over the whole screen: a gust bursts out of the fan you turn on; turning one off lets the air settle. */
@SuppressLint("ViewConstructor")
final class GustView extends View {
    private static final int N = 110;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] s = new float[N * 5];
    private final float d, power;
    private final int color;
    private long t0;
    private float ox, oy;
    private boolean up;

    GustView(Context c, int color, float power) {
        super(c);
        this.color = color;
        this.power = power;
        d = getResources().getDisplayMetrics().density;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void blow(float x, float y, boolean up) {
        if (power < 0.01f) return;
        ox = x; oy = y; this.up = up;
        Random r = new Random();
        for (int i = 0; i < s.length; i++) s[i] = r.nextFloat();
        t0 = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (t0 == 0) return;
        float t = (SystemClock.uptimeMillis() - t0) / 1000f, all = up ? 1.5f : 1.1f;
        if (t > all) { t0 = 0; return; }
        float w = getWidth(), h = getHeight();
        if (up && t < 0.55f) {   // the first push of air
            float u = t / 0.55f;
            p.setColor(Look.alpha(color, 0.5f * power * (1 - u) * (1 - u)));
            p.setStrokeWidth(d * (2 + 22 * u * power));
            c.drawCircle(ox, oy, w * 0.95f * (1 - (1 - u) * (1 - u)), p);
        }
        int n = Math.round(N * (0.25f + 0.75f * power));
        for (int i = 0; i < n; i++) {
            float a = s[i * 5], b = s[i * 5 + 1], e = s[i * 5 + 2], f = s[i * 5 + 3], g = s[i * 5 + 4];
            float life = all * (0.45f + 0.35f * b), u = (t - a * (all - life)) / life;
            if (u <= 0 || u >= 1) continue;
            float fade = (float) Math.sin(Math.PI * u);
            if (up) {
                // out of the fan, fanning wide, with a curl at the end
                float dir = (e - 0.5f) * 2.5f, reach = w * (0.7f + 0.8f * f), k = 1 - (1 - u) * (1 - u);
                float x = ox + (float) Math.cos(dir) * reach * k, y = oy + (float) Math.sin(dir) * reach * k + (float) Math.sin(u * 7 + g * 6) * 9 * d;
                float len = d * (24 + 70 * g) * (1 - 0.6f * u) * (0.5f + power);
                float cx = (float) Math.cos(dir), cy = (float) Math.sin(dir);
                path.reset();
                path.moveTo(x - cx * len, y - cy * len);
                path.quadTo(x - cx * len * 0.4f, y - cy * len * 0.4f - 5 * d * (g - 0.5f), x, y);
                p.setStrokeWidth(d * (0.8f + 2.2f * f));
                p.setColor(Look.alpha(i % 4 == 0 ? 0xFFFFFFFF : color, 0.75f * power * fade));
                c.drawPath(path, p);
            } else {
                // motes drifting down
                float x = ox + (e - 0.2f) * w + (float) Math.sin(u * 5 + g * 6) * 14 * d, y = oy + (f - 0.5f) * h * 0.35f + u * u * 90 * d;
                p.setStrokeWidth(d * (1.5f + 2.5f * g));
                p.setColor(Look.alpha(color, 0.45f * power * fade));
                c.drawPoint(x, y, p);
            }
        }
        postInvalidateOnAnimation();
    }
}
