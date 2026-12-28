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
    private final Sky sky;
    private final Quake quake = new Quake(new java.util.Random());
    private final float boom, reach, shards, quakeSpeed, rumble, drift;
    private final boolean hum;
    private final int hot, cool, third;
    private long born;            // 0 until arm()
    private float shown;
    private Level level = () -> 0f;
    private long last, closeAt;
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
        sky = new Sky(c, this);
        addView(sky);
        boom = Math.max(60, p.getInt("boom_ms", 450)) / 1000f;
        reach = p.getInt("quake_in", 40) / 10f * dpi(c) * q;
        shards = p.getInt("shards", 70) / 100f;
        quakeSpeed = p.getInt("quake_speed", 100) / 100f;
        rumble = p.getInt("rumble", 35) / 100f * 0.16f * dpi(c) * q;
        drift = p.getInt("drift", 0) / 100f;
        hum = p.getBoolean("hum", false);
        hot = p.getInt("hot", Look.HOT);
        cool = p.getInt("cool", Look.COOL);
        third = p.getInt("third", THIRD);
        RuntimeShader s = null;
        try { s = new RuntimeShader(source(c, nova ? 0 : 1)); } catch (Exception ignored) { }
        sh = s;
        if (sh == null) return;
        colors(0);
        if (nova) sh.setFloatUniform("pieceA", quake.a);
        if (nova) sh.setFloatUniform("pieceB", quake.b);
        Bitmap none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        sh.setInputShader("scr", new BitmapShader(none, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
    }

    private void colors(float turn) {
        rgb("hot", turned(hot, turn));
        rgb("cool", turned(cool, turn));
        if (nova) rgb("third", turned(third, turn));
    }

    private static int turned(int c, float turn) {
        if (turn == 0) return c;
        float[] v = new float[3];
        android.graphics.Color.colorToHSV(c, v);
        v[0] = (v[0] + turn) % 360;
        return android.graphics.Color.HSVToColor(v);
    }

    /** Built ahead of time and invisible; this is the moment it goes off. */
    void arm() {
        born = last = SystemClock.uptimeMillis();
        face.invalidate();
        sky.invalidate();
        if (hum) vibrate(getContext(), Math.round(Math.min(1.4f, form * 0.6f) * 1000), 255);
    }

    boolean armed() { return born != 0; }
    boolean closing() { return closeAt != 0; }
    float time() { return (SystemClock.uptimeMillis() - born) / 1000f; }
    float loud() { return amp; }
    /** 0 before the hole is there, 1 while it is. */
    float presence() { return shown; }

    static void vibrate(Context c, int ms, int strength) {
        try {
            c.getSystemService(android.os.Vibrator.class).vibrate(android.os.VibrationEffect.createOneShot(ms, strength));
        } catch (RuntimeException ignored) { }
    }

    static float dpi(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        float dpi = (m.xdpi + m.ydpi) / 2f;
        return dpi < m.densityDpi * 0.6f || dpi > m.densityDpi * 1.7f ? m.densityDpi : dpi;   // some phones report nonsense
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        sky.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        face.measure(MeasureSpec.makeMeasureSpec((int) Math.ceil(w * q), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((int) Math.ceil(h * q), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean ch, int l, int t, int r, int b) {
        face.layout(0, 0, face.getMeasuredWidth(), face.getMeasuredHeight());
        sky.layout(0, 0, r - l, b - t);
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
        return Math.min(Look.get(c).getInt("hole_in", 30) / 10f * dpi(c) / 2f, Math.min(w, h) * 0.49f);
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
        if (born == 0 || SystemClock.uptimeMillis() - born < 90) scr = 1f;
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
            if (born == 0) {   // waiting: one nearly invisible dot gets the phone's graphics chip ready
                if (sh == null || !c.isHardwareAccelerated()) return;
                sh.setFloatUniform("res", w, h);
                sh.setFloatUniform("mid", w / 2f, h / 2f);
                sh.setFloatUniform("R", 100f);
                paint.setShader(sh);
                paint.setAlpha(2);
                c.drawRect(0, 0, 1, 1, paint);
                return;
            }
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - last) / 1000f), t = (now - born) / 1000f;
            last = now;
            amp += (Math.max(0, Math.min(1, level.now())) - amp) * 0.22f;
            if (hasPic) scr = Math.min(1f, scr + dt * 14);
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
            shown = smooth((size - 0.25f) / 0.6f) * (1 - x);
            if (ok && drift > 0) colors(t * drift * 120);
            sky.invalidate();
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
        float force, fire, flash, big, fade = 1f;
        if (closeAt == 0) {
            float f = t / form;
            // the blast is already under way in the very first frame
            wave = far * (1 - (float) Math.pow(1 - Math.min(1, (t + 0.03f) / boom), 1.7));
            force = 1 - smooth((t - boom * 0.3f) / boom);
            fire = smooth((t + 0.02f) / 0.05f) * (1 - smooth((f - 0.35f) / 0.6f));
            flash = smooth((t + 0.02f) / 0.04f) * (1 - smooth((f - 0.05f) / 0.36f));
            big = smooth(t / 0.14f) * (1 - smooth((f - 0.45f) / 0.45f));
            size = smooth((f - 0.32f) / 0.62f) * (1 + 0.03f * amp);
        } else {   // everything falls back in, one last flash, and your screen returns
            wave = wave0 * (1 - smooth(x / 0.8f));
            force = 0.9f * smooth(x / 0.2f) * (1 - smooth((x - 0.75f) / 0.25f));
            fire = 0.7f * (float) Math.sin(Math.PI * x);
            flash = 0.8f * smooth((x - 0.45f) / 0.35f) * (1 - smooth((x - 0.8f) / 0.2f));
            size = size0 * (1 - smooth(x / 0.75f));
            fade = 1 - smooth((x - 0.88f) / 0.12f);
            big = 0.45f * (float) Math.sin(Math.PI * Math.min(1, x / 0.86f));
        }
        spin += dt * speed * 1.15f * (1 + 3 * fire + 6 * x);
        if (ok) {
            sh.setFloatUniform("wave", wave);
            sh.setFloatUniform("force", force);
            sh.setFloatUniform("fire", fire);
            sh.setFloatUniform("flash", flash);
            float in = smooth(t / 0.2f) * (closeAt == 0 ? 1 : 1 - smooth(x / 0.85f));
            quake.at(t, reach > 0 ? big : 0, shards, reach, rumble * in * (1 + 1.6f * amp), quakeSpeed, face.getWidth());
            sh.setFloatUniform("broken", quake.broken ? 1f : 0f);
            sh.setFloatUniform("whole", quake.whole);
            if (quake.broken) {
                sh.setFloatUniform("pieceA", quake.a);
                sh.setFloatUniform("pieceB", quake.b);
            }
            sh.setFloatUniform("dark", 1 - (float) Math.pow(1 - dim, 1.35));
        }
        return fade;
    }
}
