package com.voicetype.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** The tab that sticks out from the right edge: grey when idle, red while listening, pulsing while typing. */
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

    BubbleView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        bar.setStyle(Paint.Style.FILL);
        setElevation(6 * density);
    }

    void setState(int s) {
        state = s;
        if (s != LISTENING) level = 0;
        invalidate();
    }

    int state() { return state; }

    /** Called often while listening with the loudest sound since the last call (0..1). */
    void setLevel(float l) {
        level = Math.max(l, level * 0.6f);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float rad = 16 * density;

        // Rounded on the left, flat against the screen edge on the right.
        shape.reset();
        r.set(0, 0, w + rad, h);
        shape.addRoundRect(r, rad, rad, Path.Direction.CW);
        int fill;
        if (state == LISTENING) fill = 0xF2E53935;
        else if (state == WORKING) fill = 0xF2F59E0B;
        else fill = 0xE63A3A3F;
        bg.setColor(fill);
        c.save();
        c.clipRect(0, 0, w, h);
        c.drawPath(shape, bg);
        c.restore();

        bar.setColor(state == IDLE ? 0xFFDDDDE2 : 0xFFFFFFFF);
        float bw = 3.2f * density, gap = 3.2f * density;
        float total = 5 * bw + 4 * gap;
        float x0 = (w - total) / 2f;
        float cy = h / 2f;
        float maxH = h * 0.56f, minH = 4 * density;
        float[] idle = {0.25f, 0.6f, 1f, 0.6f, 0.25f};
        long t = SystemClock.uptimeMillis();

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
            r.set(x, cy - bh / 2f, x + bw, cy + bh / 2f);
            c.drawRoundRect(r, bw / 2f, bw / 2f, bar);
        }
        if (state != IDLE) postInvalidateOnAnimation();
    }
}
