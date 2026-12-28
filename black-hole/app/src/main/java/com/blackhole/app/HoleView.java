package com.blackhole.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Runs the black hole: the vortex as it forms, the slow spin while you talk, the collapse at the end. */
@SuppressLint("ViewConstructor")
final class HoleView extends View {
    interface Level { float now(); }

    private static final float CLOSE = 0.6f;
    private static String source;

    private final Paint paint = new Paint();
    private final RuntimeShader sh;
    private final float form, speed, dim;
    private final long born = SystemClock.uptimeMillis();
    private Level level = () -> 0f;
    private long last = born, closeAt;
    private float spin, amp, size, vort, size0, vort0, scr;
    private boolean hasPic;
    private Runnable gone;
    float radius;

    HoleView(Context c) {
        super(c);
        SharedPreferences p = Look.get(c);
        form = 1.5f * 100f / Math.max(40, p.getInt("form_speed", 100));
        speed = p.getInt("spin_speed", 35) / 50f;
        dim = p.getInt("dim", 65) / 100f;
        RuntimeShader s = null;
        try { s = new RuntimeShader(source(c)); } catch (Exception ignored) { }
        sh = s;
        if (sh == null) return;
        rgb("hot", p.getInt("hot", Look.HOT));
        rgb("cool", p.getInt("cool", Look.COOL));
        Bitmap none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        sh.setInputShader("scr", new BitmapShader(none, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
    }

    private static String source(Context c) throws java.io.IOException {
        if (source == null) {
            try (InputStream in = c.getAssets().open("hole.agsl")) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                source = o.toString("UTF-8");
            }
        }
        return source;
    }

    private void rgb(String name, int c) {
        sh.setFloatUniform(name, ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f);
    }

    /** The radius in pixels for the size picked in the app, using the screen's real dots per inch. */
    static float radiusPx(Context c, int w, int h) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        float dpi = (m.xdpi + m.ydpi) / 2f;
        if (dpi < m.densityDpi * 0.6f || dpi > m.densityDpi * 1.7f) dpi = m.densityDpi;   // some phones report nonsense
        return Math.min(Look.get(c).getInt("hole_in", 30) / 10f * dpi / 2f, Math.min(w, h) * 0.49f);
    }

    void setLevel(Level l) { level = l; }

    void setScreen(Bitmap b) {
        if (sh == null || b == null || closeAt != 0) return;
        sh.setInputShader("scr", new BitmapShader(b, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR));
        hasPic = true;
        if (SystemClock.uptimeMillis() - born < 80) scr = 1f;
    }

    void collapse(Runnable then) {
        if (closeAt != 0) return;
        closeAt = SystemClock.uptimeMillis();
        size0 = size;
        vort0 = vort;
        gone = then;
        invalidate();
        postDelayed(this::end, (long) (CLOSE * 1000) + 250);   // even if drawing stopped
    }

    private void end() {
        Runnable r = gone;
        gone = null;
        if (r != null) r.run();
    }

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, (now - last) / 1000f), t = (now - born) / 1000f;
        last = now;
        amp += (Math.max(0, Math.min(1, level.now())) - amp) * 0.22f;
        float fade = 1f, x = 0;
        if (closeAt == 0) {
            float f = t / form;
            vort = smooth(f / 0.4f) * (1 - smooth((f - 0.45f) / 0.55f));
            size = smooth((f - 0.3f) / 0.7f) * (1 + 0.04f * amp);
        } else {
            x = Math.min(1, (now - closeAt) / 1000f / CLOSE);
            size = size0 * (1 - x * x);
            vort = vort0 * (1 - x) + 0.6f * (float) Math.sin(Math.PI * x);
            fade = 1 - smooth((x - 0.6f) / 0.4f);
        }
        spin += dt * speed * (1 + 5 * vort + 6 * x);
        if (hasPic) scr = Math.min(1f, scr + dt * 7);
        radius = radiusPx(getContext(), w, h);

        if (sh != null && c.isHardwareAccelerated()) {
            sh.setFloatUniform("res", w, h);
            sh.setFloatUniform("mid", w / 2f, h / 2f);
            sh.setFloatUniform("R", radius);
            sh.setFloatUniform("t", t);
            sh.setFloatUniform("spin", spin);
            sh.setFloatUniform("vort", vort);
            sh.setFloatUniform("size", size);
            sh.setFloatUniform("amp", amp);
            sh.setFloatUniform("hasScr", scr);
            sh.setFloatUniform("dim", dim * smooth(t / 0.3f));
            paint.setShader(sh);
            paint.setAlpha(Math.round(255 * fade));
            c.drawRect(0, 0, w, h, paint);
        } else {
            paint.setShader(null);
            paint.setColor(0xFF000000);
            paint.setAlpha(Math.round(255 * fade));
            c.drawCircle(w / 2f, h / 2f, radius * 0.45f * size, paint);
        }
        if (x >= 1) { post(this::end); return; }
        if (closeAt != 0 || vort > 0.01f || t < form) postInvalidateOnAnimation();
        else postInvalidateDelayed(12);   // about 60 a second is plenty for the slow spin
    }
}
