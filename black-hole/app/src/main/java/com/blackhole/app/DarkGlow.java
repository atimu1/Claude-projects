package com.blackhole.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * The button's "Dark glow" colors: dark red, dark purple, black, gray and silver drifting into each other as a
 * moving, partly see-through gradient, with soft waves running through it and a glow around it. It makes its
 * own colors, so nothing has to look at the screen.
 */
final class DarkGlow {
    private static final int[] COLORS = {0xFF8A0016, 0xFF4B0F80, 0xFF0B0A12, 0xFF454A56, 0xFFB6BDC9, 0xFF0B0A12};
    private static final float[] STOPS = {0f, 0.25f, 0.5f, 0.75f, 1f};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbon = new Path();
    private final Matrix m = new Matrix();
    private final int[] shades = new int[5];
    private final float[] hsv = new float[3];

    private static int alpha(int c, double a) { return (int) Math.max(0, Math.min(255, Math.round(a))) << 24 | (c & 0xFFFFFF); }

    /** How far through the colors it is now. At speed 4 a full round takes about 24 seconds. */
    static double step(long t, int speed) { return t / 1000.0 * speed / 16; }

    /** A color on the loop, its hue swaying a little so the same red or purple never looks quite the same twice. */
    int at(double u) {
        u = ((u % COLORS.length) + COLORS.length) % COLORS.length;
        int i = (int) u;
        float f = (float) (u - i);
        f = f * f * (3 - 2 * f);
        int a = COLORS[i], b = COLORS[(i + 1) % COLORS.length], c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) {
            int x = (a >> s) & 255, y = (b >> s) & 255;
            c |= Math.round(x + (y - x) * f) << s;
        }
        Color.colorToHSV(c, hsv);
        hsv[0] = (float) ((hsv[0] + 12 * Math.sin(u * 2.7) + 360) % 360);
        return Color.HSVToColor(hsv);
    }

    /** The same color, bright enough to glow. */
    private int lit(int c, float least) {
        Color.colorToHSV(c, hsv);
        hsv[2] = Math.max(least, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    /** solid is 0 to 255, glow 0 to 1. halo is the caller's blurred paint. The shape's long side runs along h. */
    void draw(Canvas c, Path body, float w, float h, long t, int speed, int solid, float glow, Paint halo) {
        double u = step(t, speed), s = t / 1000.0 * (0.35 + speed * 0.12);
        if (glow > 0) {
            halo.setColor(alpha(lit(at(u + 0.6), 0.75f), solid * glow * (0.72 + 0.28 * Math.sin(s * 1.3))));
            c.drawPath(body, halo);
        }
        for (int i = 0; i < 5; i++) shades[i] = alpha(at(u + i * 0.55), solid * (0.78 + 0.22 * Math.sin(s * 1.1 - i * 1.4)));
        LinearGradient g = new LinearGradient(w, 0, 0, h, shades, STOPS, Shader.TileMode.CLAMP);
        m.setRotate((float) (28 * Math.sin(s * 0.45)), w / 2, h / 2);
        g.setLocalMatrix(m);
        fill.setColor(0xFFFFFFFF);
        fill.setShader(g);
        c.drawPath(body, fill);

        c.save();
        c.clipPath(body);
        for (int k = 0; k < 3; k++) {
            float mid = w * (0.18f + 0.27f * k), sway = w * 0.13f, thick = w * (0.10f + 0.03f * k);
            double at = s * (1.2 + 0.35 * k) + k * 2.1;
            ribbon.rewind();
            for (int i = 0; i <= 16; i++) {
                float x = (float) (mid + sway * Math.sin(i / 16.0 * 7 + at)), y = h * i / 16;
                if (i == 0) ribbon.moveTo(x, y); else ribbon.lineTo(x, y);
            }
            for (int i = 16; i >= 0; i--) ribbon.lineTo((float) (mid + thick + sway * Math.sin(i / 16.0 * 7 + at + 0.5)), h * i / 16);
            ribbon.close();
            wave.setColor(alpha(lit(at(u + 1.4 + k * 1.3), 0.62f), solid * (0.24 + 0.10 * Math.sin(s * 1.7 + k))));
            c.drawPath(ribbon, wave);
        }
        c.restore();
    }
}
