package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.Random;

/**
 * The effect played when you tap an app in a panel. It sits over the open panel: a sharp copy
 * of the tapped icon stays in focus while ripples, light or particles play around it.
 */
@SuppressLint("ViewConstructor")
final class TapFx extends FrameLayout {

    static final String[] NAMES = {"None", "Water drop", "Spotlight", "Zoom pop", "Bounce", "Spin",
            "Shockwave", "Sparkle burst", "Glow pulse", "Float up", "Ink spread"};

    private final int type;
    private final RectF icon;      // where the tapped icon is, in this view
    private final int color;
    private final long dur;
    private final float dp;
    private final long start = SystemClock.uptimeMillis();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] sparks;
    private final ImageView copy;

    TapFx(Context c, int type, Drawable d, RectF icon, int color, long dur) {
        super(c);
        this.type = type;
        this.icon = icon;
        this.color = color | 0xFF000000;
        this.dur = Math.max(120, dur);
        dp = c.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClickable(true);   // nothing else gets tapped while it plays
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        Random r = new Random();
        sparks = new float[36][3];
        for (float[] s : sparks) { s[0] = r.nextFloat(); s[1] = r.nextFloat(); s[2] = r.nextFloat(); }

        copy = new ImageView(c);
        copy.setImageDrawable(d);
        LayoutParams lp = new LayoutParams(Math.round(icon.width()), Math.round(icon.height()));
        copy.setLayoutParams(lp);
        copy.setX(icon.left);
        copy.setY(icon.top);
        addView(copy);
        animateIcon();
        postInvalidateOnAnimation();
    }

    private void animateIcon() {
        switch (type) {
            case 1: // water drop: a little dip as it "hits the water"
                copy.animate().scaleX(0.85f).scaleY(0.85f).setDuration(dur / 5)
                        .withEndAction(() -> copy.animate().scaleX(1.1f).scaleY(1.1f)
                                .setInterpolator(new OvershootInterpolator(2f)).setDuration(dur / 2).start()).start();
                break;
            case 3: // zoom pop
                copy.animate().scaleX(2.4f).scaleY(2.4f).alpha(0f).setInterpolator(new AccelerateInterpolator())
                        .setDuration(dur).start();
                break;
            case 4: // bounce
                copy.animate().scaleX(1.25f).scaleY(0.75f).setDuration(dur / 5).withEndAction(() ->
                        copy.animate().scaleX(0.9f).scaleY(1.2f).translationYBy(-12 * dp).setDuration(dur / 4).withEndAction(() ->
                                copy.animate().scaleX(1f).scaleY(1f).translationYBy(12 * dp)
                                        .setInterpolator(new OvershootInterpolator(3f)).setDuration(dur / 3).start()).start()).start();
                break;
            case 5: // spin
                copy.animate().rotation(360).scaleX(1.2f).scaleY(1.2f).setInterpolator(new DecelerateInterpolator())
                        .setDuration(dur).start();
                break;
            case 9: // float up
                copy.animate().translationYBy(-60 * dp).scaleX(1.25f).scaleY(1.25f).alpha(0.2f)
                        .setInterpolator(new DecelerateInterpolator()).setDuration(dur).start();
                break;
            default:
                copy.animate().scaleX(1.12f).scaleY(1.12f).setInterpolator(new OvershootInterpolator(2f))
                        .setDuration(dur / 2).start();
        }
    }

    private static int a(int c, float alpha) {
        int al = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return (al << 24) | (c & 0x00FFFFFF);
    }

    @Override
    protected void onDraw(Canvas c) {
        float t = Math.min(1f, (SystemClock.uptimeMillis() - start) / (float) dur);
        float cx = icon.centerX(), cy = icon.centerY();
        float size = Math.max(icon.width(), icon.height());
        float far = (float) Math.hypot(getWidth(), getHeight());
        switch (type) {
            case 1: { // water drop: a splash, then rings spreading like on a pond
                if (t < 0.2f) {
                    float s = t / 0.2f;
                    paint.setColor(a(0xFFFFFFFF, 0.8f * (1 - s)));
                    c.drawCircle(cx, cy, size * 0.3f * (1 - s) + 2, paint);
                }
                for (int i = 0; i < 5; i++) {
                    float ti = (t - 0.08f - i * 0.11f) / 0.75f;
                    if (ti <= 0 || ti >= 1) continue;
                    float rad = size * 0.5f + (1 - (1 - ti) * (1 - ti)) * size * 3.2f;
                    line.setStrokeWidth((1 - ti) * 5 * dp + 1);
                    line.setColor(a(0xFFFFFFFF, 0.75f * (1 - ti)));
                    c.drawCircle(cx, cy, rad, line);
                    line.setStrokeWidth((1 - ti) * 2 * dp + 0.5f);
                    line.setColor(a(color, 0.6f * (1 - ti)));
                    c.drawCircle(cx, cy, rad + 4 * dp, line);
                }
                break;
            }
            case 2: { // spotlight: everything darkens except a soft circle of light on the app
                float in = Math.min(1f, t * 3);
                Path p = new Path();
                p.setFillType(Path.FillType.EVEN_ODD);
                p.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
                p.addCircle(cx, cy, size * 0.85f, Path.Direction.CW);
                paint.setColor(a(0xFF000000, 0.6f * in));
                c.drawPath(p, paint);
                paint.setShader(new RadialGradient(cx, cy, size * 1.3f, a(0xFFFFFFFF, 0.35f * in), 0, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, size * 1.3f, paint);
                paint.setShader(null);
                break;
            }
            case 6: { // shockwave
                float rad = (1 - (1 - t) * (1 - t)) * far * 0.6f;
                line.setStrokeWidth((1 - t) * 10 * dp + 1);
                line.setColor(a(color, 1 - t));
                c.drawCircle(cx, cy, rad, line);
                break;
            }
            case 7: { // sparkle burst
                for (float[] s : sparks) {
                    double an = s[0] * Math.PI * 2;
                    float d = (0.5f + s[1]) * size * 2.2f * (1 - (1 - t) * (1 - t));
                    float x = cx + (float) Math.cos(an) * d, y = cy + (float) Math.sin(an) * d;
                    float st = (2 + s[2] * 4) * dp * (1 - t);
                    line.setStrokeWidth(Math.max(1, st * 0.35f));
                    line.setColor(a(s[2] > 0.5f ? 0xFFFFFFFF : Color.HSVToColor(new float[]{s[0] * 360, 0.7f, 1f}), 1 - t));
                    c.drawLine(x - st, y, x + st, y, line);
                    c.drawLine(x, y - st, x, y + st, line);
                }
                break;
            }
            case 8: { // glow pulse
                float pulse = (float) Math.sin(Math.PI * t);
                paint.setShader(new RadialGradient(cx, cy, size * (1 + pulse * 1.2f), a(color, 0.8f * pulse), 0, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, size * (1 + pulse * 1.2f), paint);
                paint.setShader(null);
                break;
            }
            case 10: { // ink spread: the app's color floods out across the panel
                float rad = (1 - (1 - t) * (1 - t)) * far;
                paint.setColor(a(color, 0.55f * (1 - t * 0.5f)));
                c.drawCircle(cx, cy, rad, paint);
                break;
            }
            default:
                break;
        }
        if (t < 1f) postInvalidateOnAnimation();
    }
}
