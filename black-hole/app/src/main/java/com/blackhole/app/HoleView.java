package com.blackhole.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.FrameLayout;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Runs the black hole: how it arrives, the slow spin while you talk, the collapse at the end. */
@SuppressLint("ViewConstructor")
final class HoleView extends FrameLayout {
    interface Level { float now(); }

    static final String[] STYLES = {"Supernova", "Classic"};
    static final int THIRD = 0xFF0DCCFF;
    private static final String[] FILES = {"nova.agsl", "hole.agsl"}, SOURCE = {null, null};

    private final Paint paint = new Paint();
    private final RuntimeShader sh;
    private final boolean nova;
    private final float form, speed, dim, closeTime, q;   // q = share of full sharpness it's drawn at
    private final Face face;
    private final long born = SystemClock.uptimeMillis();
    private Level level = () -> 0f;
    private long last = born, closeAt;
    private float spin, amp, size, vort, wave, size0, vort0, wave0, scr;
    private boolean hasPic;
    private Runnable gone;

    HoleView(Context c) {
        super(c);
        SharedPreferences p = Look.get(c);
        nova = p.getInt("style", 0) == 0;
        form = (nova ? 1.9f : 1.5f) * 100f / Math.max(40, p.getInt("form_speed", 100));
        closeTime = nova ? 0.85f : 0.6f;
        speed = p.getInt("spin_speed", 35) / 50f;
        dim = p.getInt("dim", 65) / 100f;
        q = nova ? Math.max(30, Math.min(100, p.getInt("sharp", 65))) / 100f : 1f;
        face = new Face(c);
        if (q < 1f) {
            face.setLayerType(LAYER_TYPE_HARDWARE, null);
            face.setPivotX(0);
            face.setPivotY(0);
            face.setScaleX(1 / q);
            face.setScaleY(1 / q);
        }
        addView(face);
        RuntimeShader s = null;
        try { s = new RuntimeShader(source(c, nova ? 0 : 1)); } catch (Exception ignored) { }
        sh = s;
        if (sh == null) return;
        rgb("hot", p.getInt("hot", Look.HOT));
        rgb("cool", p.getInt("cool", Look.COOL));
        if (nova) rgb("third", p.getInt("third", THIRD));
        Bitmap none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        sh.setInputShader("scr", new BitmapShader(none, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        face.measure(MeasureSpec.makeMeasureSpec((int) Math.ceil(w * q), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((int) Math.ceil(h * q), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean ch, int l, int t, int r, int b) {
        face.layout(0, 0, face.getMeasuredWidth(), face.getMeasuredHeight());
    }

    private static String source(Context c, int n) throws java.io.IOException {
        if (SOURCE[n] == null) {
            try (InputStream in = c.getAssets().open(FILES[n])) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int k;
                while ((k = in.read(b)) > 0) o.write(b, 0, k);
                SOURCE[n] = o.toString("UTF-8");
            }
        }
        return SOURCE[n];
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
        BitmapShader pic = new BitmapShader(b, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR);
        if (q < 1f) {
            Matrix m = new Matrix();
            m.setScale(q, q);
            pic.setLocalMatrix(m);
            pic.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        sh.setInputShader("scr", pic);
        hasPic = true;
        if (SystemClock.uptimeMillis() - born < 80) scr = 1f;
    }

    void collapse(Runnable then) {
        if (closeAt != 0) return;
        closeAt = SystemClock.uptimeMillis();
        size0 = size;
        vort0 = vort;
        wave0 = wave;
        gone = then;
        face.invalidate();
        postDelayed(this::end, (long) (closeTime * 1000) + 250);   // even if drawing stopped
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

    private final class Face extends View {
        Face(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - last) / 1000f), t = (now - born) / 1000f;
            last = now;
            amp += (Math.max(0, Math.min(1, level.now())) - amp) * 0.22f;
            if (hasPic) scr = Math.min(1f, scr + dt * 7);
            float x = closeAt == 0 ? 0 : Math.min(1, (now - closeAt) / 1000f / closeTime);
            float radius = radiusPx(getContext(), HoleView.this.getWidth(), HoleView.this.getHeight()) * q;
            boolean ok = sh != null && c.isHardwareAccelerated();
            if (ok) {
                sh.setFloatUniform("res", w, h);
                sh.setFloatUniform("mid", w / 2f, h / 2f);
                sh.setFloatUniform("R", radius);
                sh.setFloatUniform("t", t);
                sh.setFloatUniform("hasScr", scr);
            }
            float fade = nova ? supernova(ok, t, x, dt, (float) Math.hypot(w / 2f, h / 2f) / radius * 1.25f)
                    : classic(ok, t, x, dt);
            if (ok) {
                sh.setFloatUniform("spin", spin);
                sh.setFloatUniform("size", size);
                sh.setFloatUniform("amp", amp);
                paint.setShader(sh);
                paint.setAlpha(Math.round(255 * fade));
                c.drawRect(0, 0, w, h, paint);
            } else {
                paint.setShader(null);
                paint.setColor(0xFF000000);
                paint.setAlpha(Math.round(255 * fade));
                c.drawCircle(w / 2f, h / 2f, radius * 0.45f * size, paint);
            }
            if (x >= 1) { HoleView.this.post(HoleView.this::end); return; }
            if (closeAt != 0 || t < form) postInvalidateOnAnimation();
            else postInvalidateDelayed(12);   // about 60 a second is plenty for the slow spin
        }
    }

    private float classic(boolean ok, float t, float x, float dt) {
        float fade = 1f;
        if (closeAt == 0) {
            float f = t / form;
            vort = smooth(f / 0.4f) * (1 - smooth((f - 0.45f) / 0.55f));
            size = smooth((f - 0.3f) / 0.7f) * (1 + 0.04f * amp);
        } else {
            size = size0 * (1 - x * x);
            vort = vort0 * (1 - x) + 0.6f * (float) Math.sin(Math.PI * x);
            fade = 1 - smooth((x - 0.6f) / 0.4f);
        }
        spin += dt * speed * (1 + 5 * vort + 6 * x);
        if (ok) {
            sh.setFloatUniform("vort", vort);
            sh.setFloatUniform("dim", dim * smooth(t / 0.3f));
        }
        return fade;
    }

    /** far = how wide the blast must get to clear the screen's corners. */
    private float supernova(boolean ok, float t, float x, float dt, float far) {
        float force, fire, flash, fade = 1f;
        if (closeAt == 0) {
            float f = t / form;
            wave = far * (1 - (float) Math.pow(1 - Math.min(1, Math.max(0, (f - 0.05f) / 0.55f)), 2.2));
            force = f > 0.05f ? 1 - smooth((f - 0.12f) / 0.5f) : 0;
            fire = smooth((f - 0.05f) / 0.08f) * (1 - smooth((f - 0.35f) / 0.6f));
            flash = smooth(f / 0.06f) * (1 - smooth((f - 0.08f) / 0.38f));
            size = smooth((f - 0.32f) / 0.62f) * (1 + 0.03f * amp);
        } else {   // everything falls back in, one last flash, and your screen returns
            wave = wave0 * (1 - smooth(x / 0.8f));
            force = 0.9f * smooth(x / 0.2f) * (1 - smooth((x - 0.75f) / 0.25f));
            fire = 0.7f * (float) Math.sin(Math.PI * x);
            flash = 0.8f * smooth((x - 0.45f) / 0.35f) * (1 - smooth((x - 0.8f) / 0.2f));
            size = size0 * (1 - smooth(x / 0.75f));
            fade = 1 - smooth((x - 0.88f) / 0.12f);
        }
        spin += dt * speed * 1.15f * (1 + 3 * fire + 6 * x);
        if (ok) {
            sh.setFloatUniform("wave", wave);
            sh.setFloatUniform("force", force);
            sh.setFloatUniform("fire", fire);
            sh.setFloatUniform("flash", flash);
            sh.setFloatUniform("dark", 1 - (float) Math.pow(1 - dim, 3.2));
        }
        return fade;
    }
}
