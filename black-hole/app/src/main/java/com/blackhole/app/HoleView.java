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
    private final float form, speed, dim, q;   // q = share of full sharpness it's drawn at
    private final Face face;
    private final Sky sky;
    private final Quake quake = new Quake();
    private final Pieces pieces;
    private final float pieceMm;
    private Debris debris;
    private Bitmap picture;
    private float broken, debrisReach;
    private final float boom, reach, afterReach, shards, quakeSpeed, rumble, drift, throwPx, gain, dust, window;
    private final Shaker shaker;
    final Haptics haptics;
    private Shader screen;
    private int frames;
    /** How the last launch went, for the Speed check in the app. */
    static volatile int lastFps;
    private static final RuntimeShader[] READY = {null, null};
    final int hot, cool, third;
    private long born;            // 0 until arm()
    private float shown;
    private Level level = () -> 0f;
    private long last, closeAt;
    private float spin, amp, size, vort, wave, size0, vort0, wave0, scr;
    private boolean hasPic;
    private float closeTime;

    // ---- dragged by your finger, then flung (all in full-size screen pixels)
    /** Shares of the fling: when the big hole slams onto the edge, and when the tiny one has swallowed it. */
    float caught = 0.3f, eaten = 0.45f;
    private final Magnet magnet;
    private final float dragSize, flingTime, grabTime;
    private final boolean grips;
    /** Radius of the tiny hole. */
    final float portal;
    private boolean flung, inPieces;
    private float fromX, fromY, fromScale, keep, turnSign = 1, offX, offY, zoom = 1;
    private float[] exit = {0, 0};
    private final float[] jolt = {0, 0, 0, 1};
    private Runnable gone;

    HoleView(Context c) {
        super(c);
        SharedPreferences p = Look.get(c);
        nova = p.getInt("style", 0) == 0;
        form = (nova ? 1.9f : 1.5f) * 100f / Math.max(40, p.getInt("form_speed", 100));
        closeTime = nova ? 0.85f : 0.6f;
        magnet = new Magnet(p.getInt("trail2_in", 15) / 10f * dpi(c), p.getInt("magnet_pull", 100) / 100f);
        dragSize = p.getInt("drag_size", 70) / 100f;
        flingTime = p.getInt("fling_ms", 900) / 1000f;
        grabTime = p.getInt("grab_ms", 300) / 1000f;
        portal = p.getInt("portal_in", 5) / 10f * dpi(c) / 2f;
        grips = p.getBoolean("magnet", true);
        speed = p.getInt("spin_speed", 35) / 50f;
        dim = p.getInt("veil", 25) / 100f;
        q = nova ? sharpness(p) / 100f : 1f;
        face = new Face(c);
        if (q < 1f) {
            face.setLayerType(LAYER_TYPE_HARDWARE, null);
            face.setPivotX(0);
            face.setPivotY(0);
            face.setScaleX(1 / q);
            face.setScaleY(1 / q);
        }
        pieceMm = p.getInt("piece_mm", 10) / 10f;
        pieces = new Pieces(c);
        addView(pieces);
        addView(face);
        sky = new Sky(c, this);
        addView(sky);
        boom = Math.max(60, p.getInt("boom_ms", 450)) / 1000f;
        reach = p.getInt("quake_in", 40) / 10f * dpi(c) * q;
        shards = p.getInt("shards", 70) / 100f;
        quakeSpeed = p.getInt("quake_speed", 100) / 100f;
        rumble = p.getInt("rumble", 35) / 100f * 0.16f * dpi(c) * q;
        drift = p.getInt("drift", 0) / 100f;
        afterReach = p.getInt("shock_in", 20) / 10f * dpi(c) * q;
        throwPx = p.getInt("galaxy", 60) / 100f * 0.9f * dpi(c) * q;
        gain = p.getInt("glow_through", 130) / 100f;
        dust = p.getInt("dust", 60) / 100f;
        window = p.getInt("window", 0) / 100f;
        shaker = new Shaker(new java.util.Random(), p.getBoolean("shocks", true) ? p.getInt("shock_ms", 1000) / 1000f : 0, p.getInt("shock_big", 35) / 100f);
        haptics = new Haptics(c, this);
        hot = p.getInt("hot", Look.HOT);
        cool = p.getInt("cool", Look.COOL);
        third = p.getInt("third", THIRD);
        RuntimeShader s = null;
        int n = nova ? 0 : 1;
        try {
            if (READY[n] == null) READY[n] = new RuntimeShader(source(c, n));   // built once: it's the slow part
            s = READY[n];
        } catch (Exception ignored) { }
        sh = s;
        if (sh == null) return;
        Bitmap none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        screen = new BitmapShader(none, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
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
    }

    /** Keeps the graphics chip ready while waiting. */
    void poke() { if (born == 0) face.invalidate(); }

    static int sharpness(SharedPreferences p) {
        int s = Math.max(30, Math.min(100, p.getInt("sharp", 65)));
        return p.getBoolean("auto_sharp", true) ? Math.min(s, p.getInt("auto_q", 100)) : s;
    }

    float great() { return shaker.great; }
    float shock() { return shaker.shock; }
    float[] galaxy() { return shaker.galaxy; }
    float scale() { return q; }

    boolean armed() { return born != 0; }
    boolean closing() { return closeAt != 0; }
    float time() { return frames == 0 ? 0 : (SystemClock.uptimeMillis() - born) / 1000f; }
    float loud() { return amp; }
    /** 0 before the hole is there, 1 while it is. */
    float presence() { return shown; }

    static float dpi(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        float dpi = (m.xdpi + m.ydpi) / 2f;
        return dpi < m.densityDpi * 0.6f || dpi > m.densityDpi * 1.7f ? m.densityDpi : dpi;   // some phones report nonsense
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        pieces.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        sky.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        face.measure(MeasureSpec.makeMeasureSpec((int) Math.ceil(w * q), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((int) Math.ceil(h * q), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean ch, int l, int t, int r, int b) {
        face.layout(0, 0, face.getMeasuredWidth(), face.getMeasuredHeight());
        pieces.layout(0, 0, r - l, b - t);
        if ((nova && shards > 0 || grips) && r - l > 100 && (ch || debris == null)) {   // cut up ahead of time, not at launch
            debris = new Debris(r - l, b - t, pieceMm / 25.4f * dpi(getContext()));
        }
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
        screen = pic;
        picture = b;
        hasPic = true;
        if (born == 0 || SystemClock.uptimeMillis() - born < 90) scr = 1f;
    }

    /** Your finger, while it holds and slides. */
    void finger(float x, float y) {
        if (closeAt != 0 || getWidth() == 0) return;
        magnet.finger(x - getWidth() / 2f, y - getHeight() / 2f);
    }

    /** Off it goes: into a tiny hole at the edge, taking the screen with it. vx, vy = px a second. */
    void fling(float vx, float vy, Runnable then) {
        if (closeAt != 0) return;
        int w = getWidth(), h = getHeight();
        fromX = w / 2f + offX;
        fromY = h / 2f + offY;
        fromScale = zoom;
        exit = Magnet.exit(fromX, fromY, vx, vy, w, h, Math.max(portal * 1.1f, 0.2f * dpi(getContext())));
        float far = Math.max(1, (float) Math.hypot(exit[0] - fromX, exit[1] - fromY));
        closeTime = grabTime + flingTime;
        caught = grabTime / closeTime;
        eaten = Math.min(0.8f, caught + Math.min(0.2f, flingTime * 0.25f) / closeTime);
        keep = Math.max(0.6f, (float) Math.hypot(vx, vy) * grabTime / far);   // it shoots off at once
        turnSign = Math.random() < 0.5 ? 1 : -1;
        flung = true;
        inPieces = nova && broken > 0;
        if (debris != null) debris.capture(inPieces);
        collapse(then);
    }

    boolean flung() { return flung; }
    float[] exit() { return exit; }
    /** The shaking alone, without the dragging. */
    float[] jolt() { return jolt; }
    float zoom() { return zoom; }
    float centerX() { return getWidth() / 2f + offX; }
    float centerY() { return getHeight() / 2f + offY; }
    /** 0..1 through the collapse or fling. */
    float gone() { return closeAt == 0 ? 0 : Math.min(1, (SystemClock.uptimeMillis() - closeAt) / 1000f / closeTime); }

    /** How hard it tugs right now, for the vibration. */
    float tug() {
        if (flung) {
            float x = gone();
            return x > 0.9f ? 0 : 0.25f + 0.75f * smooth(x / 0.8f);
        }
        return magnet.on && closeAt == 0 ? Math.min(0.4f, (float) Math.hypot(magnet.vx, magnet.vy) / (22f * dpi(getContext()))) : 0;
    }

    /** Where the hole is and how big, before any shaking. */
    private void place(float x, float dt) {
        if (flung) {
            float u = Math.min(1, x / caught), s = Magnet.flight(u, keep);
            offX = fromX + (exit[0] - fromX) * s - getWidth() / 2f;
            offY = fromY + (exit[1] - fromY) * s - getHeight() / 2f;
            float in = Math.max(0, Math.min(1, (x - caught) / (eaten - caught)));
            if (in > 0 && in < 1) {   // it hits, springs back a touch, and holds on
                float far = Math.max(1, (float) Math.hypot(exit[0] - fromX, exit[1] - fromY));
                float back = 0.16f * dpi(getContext()) * (float) (Math.sin(in * Math.PI * 2.5) * (1 - in) * (1 - in));
                offX -= (exit[0] - fromX) / far * back;
                offY -= (exit[1] - fromY) / far * back;
            }
            float end = portal / Math.max(1, radiusPx(getContext(), getWidth(), getHeight())) * 0.8f;
            float hit = Math.max(end, fromScale * 0.62f);   // still big when it lands, then squeezed into the tiny one
            zoom = in > 0 ? hit + (end - hit) * smooth(in) : fromScale + (hit - fromScale) * u;
            return;
        }
        if (closeAt != 0) return;   // letting go: it collapses where it is
        magnet.step(dt);
        offX = magnet.x;
        offY = magnet.y;
        zoom = 1 + (dragSize - 1) * magnet.grip;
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

    private float glow = 1;

    /** The screen in tiny squares, drawn sharp underneath the galaxy. */
    private final class Pieces extends View {
        private final Paint ink = new Paint();
        private Shader made;

        Pieces(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            if (born == 0 || picture == null || !c.isHardwareAccelerated() || !(flung || nova && broken > 0)) return;
            int w = getWidth(), h = getHeight();
            if (debris == null) debris = new Debris(w, h, pieceMm / 25.4f * dpi(getContext()));
            float x = 1 / q;
            float[] whole = {quake.whole[0] * x, quake.whole[1] * x, quake.whole[2], quake.whole[3]};
            float R = radiusPx(getContext(), w, h), light = (1 - dim * Math.min(1, time() * 4)) * glow;
            float gone = gone();
            if (flung) debris.suck(gone, exit[0], exit[1], fromX, fromY, w, h, Math.min(1, light), turnSign);
            else debris.fly(time(), broken, debrisReach * x, whole, w, h, w / 2f + shaker.galaxy[0] * x, h / 2f + shaker.galaxy[1] * x, R,
                    Math.min(1, size), Math.min(1, light), quakeSpeed);
            // once it's all gone, your real screen comes back
            c.drawColor(Math.round(255 * (flung ? 1 - smooth((gone - 0.74f) / 0.24f) : 1)) << 24);
            if (made == null) {
                made = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                ink.setShader(made);
            }
            // the explosion lights them up, so pieces of a dark screen show too
            float up = Math.max(1, light), lit = 34 * Math.min(1, flung ? gone * 5 : broken * 4);
            ink.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{
                    up, 0, 0, 0, lit * 0.85f, 0, up, 0, 0, lit * 0.8f, 0, 0, up, 0, lit * 1.25f, 0, 0, 0, 1, 0}));
            for (int b = 0; b < debris.at.length; b++) {
                c.drawVertices(Canvas.VertexMode.TRIANGLES, debris.at[b].length, debris.at[b], 0, debris.from[b], 0,
                        debris.tint[b], 0, debris.order[b], 0, debris.order[b].length, ink);
            }
        }
    }

    private final class Face extends View {
        Face(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            if (born == 0) {   // waiting: one nearly invisible dot gets the phone's graphics chip ready
                if (sh == null || !c.isHardwareAccelerated()) return;
                sh.setInputShader("scr", screen);
                sh.setFloatUniform("res", w, h);
                sh.setFloatUniform("mid", w / 2f, h / 2f);
                sh.setFloatUniform("R", 100f);
                paint.setShader(sh);
                paint.setAlpha(2);
                c.drawRect(0, 0, 1, 1, paint);
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (frames++ == 0) born = last = now;   // the first frame is always the start of the blast
            if (closeAt == 0) countFrames(now);
            float dt = Math.min(0.05f, (now - last) / 1000f), t = (now - born) / 1000f;
            last = now;
            amp += (Math.max(0, Math.min(1, level.now())) - amp) * 0.22f;
            if (hasPic) scr = Math.min(1f, scr + dt * 14);
            float x = closeAt == 0 ? 0 : Math.min(1, (now - closeAt) / 1000f / closeTime);
            place(x, dt);
            float radius = radiusPx(getContext(), HoleView.this.getWidth(), HoleView.this.getHeight()) * q;
            boolean ok = sh != null && c.isHardwareAccelerated();
            if (ok) {
                sh.setInputShader("scr", screen);
                colors(drift > 0 ? t * drift * 120 : 0);
                sh.setFloatUniform("res", w, h);
                sh.setFloatUniform("mid", w / 2f, h / 2f);
                sh.setFloatUniform("R", radius);
                sh.setFloatUniform("t", t);
                sh.setFloatUniform("hasScr", scr);
            }
            float fade = nova ? supernova(ok, t, x, dt, (float) Math.hypot(w / 2f, h / 2f) / radius * 1.25f)
                    : classic(ok, t, x, dt);
            if (ok) {
                sh.setFloatUniform("galaxy", shaker.galaxy);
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
            shown = smooth((size - 0.25f) / 0.6f) * (1 - Math.min(1, flung ? x / eaten : x));
            sky.invalidate();
            pieces.invalidate();
            if (x >= 1) { HoleView.this.post(HoleView.this::end); return; }
            if (closeAt != 0 || t < form || magnet.on) postInvalidateOnAnimation();
            else postInvalidateDelayed(12);   // about 60 a second is plenty for the slow spin
        }
    }

    private boolean measured;

    /** Counts frames over the opening second; if the phone can't keep up, the next launch is drawn a little softer. */
    private void countFrames(long now) {
        long ms = now - born;
        if (measured || ms < 1000) return;
        measured = true;
        lastFps = Math.round((frames - 1) * 1000f / ms);
        if (!nova) return;
        SharedPreferences p = Look.get(getContext());
        int cur = sharpness(p);
        if (p.getBoolean("auto_sharp", true) && lastFps < 42 && cur > 30) p.edit().putInt("auto_q", Math.max(30, Math.round(cur * 0.85f))).apply();
    }

    private void shake(float t, float x, float great, float dt) {
        shaker.at(t, great, closeAt == 0 && t > form * 0.9f);
        float in = smooth(t / 0.2f) * (closeAt == 0 ? 1 : 1 - smooth(x / 0.85f));
        shaker.shake(t, flung ? 0 : throwPx, rumble * in, quakeSpeed);
        System.arraycopy(shaker.galaxy, 0, jolt, 0, 4);
        // the galaxy goes where the hole goes
        shaker.galaxy[0] += offX * q;
        shaker.galaxy[1] += offY * q;
        shaker.galaxy[3] *= zoom;
    }

    private float classic(boolean ok, float t, float x, float dt) {
        float fade = 1f;
        if (closeAt == 0) {
            float f = t / form;
            vort = smooth(f / 0.4f) * (1 - smooth((f - 0.45f) / 0.55f));
            size = smooth((f - 0.3f) / 0.7f) * (1 + 0.04f * amp);
        } else if (flung) {
            size = size0 * swallowed(x);
            vort = vort0 * Math.max(0, 1 - 4 * x);
        } else {
            size = size0 * (1 - x * x);
            vort = vort0 * (1 - x) + 0.6f * (float) Math.sin(Math.PI * x);
            fade = 1 - smooth((x - 0.6f) / 0.4f);
        }
        spin += dt * speed * (1 + 5 * vort + 6 * x);
        if (ok) {
            shake(t, x, vort, dt);
            sh.setFloatUniform("vort", vort);
            sh.setFloatUniform("dim", dim * smooth(t / 0.3f) * (flung ? 1 - smooth(x / 0.3f) : 1));
            if (flung) sh.setFloatUniform("hasScr", scr * (1 - smooth(x / 0.14f)));
        }
        return fade;
    }

    /** 1 until the tiny hole has caught it, then quickly 0. */
    private float swallowed(float x) { return 1 - smooth((x - eaten * 0.94f) / 0.06f); }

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
        } else if (flung) {
            wave = wave0;
            force = flash = big = 0;
            fire = 0.35f * smooth(x / 0.08f) * (1 - smooth(x / 0.34f));
            size = size0 * swallowed(x);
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
            // however far it's dragged or shrunk, space still reaches every corner
            sh.setFloatUniform("wave", wave * (1 + (float) Math.hypot(offX, offY) * 2 / (float) Math.hypot(getWidth(), getHeight())) / Math.min(1, zoom));
            sh.setFloatUniform("force", force);
            sh.setFloatUniform("fire", fire);
            sh.setFloatUniform("flash", flash);
            shake(t, x, big, dt);
            float after = shaker.shock, sum = big + after;
            // both quakes blend into one: the opening one throws things further than the random ones
            float far2 = sum <= 0 ? 0 : (big * reach + after * afterReach) / sum;
            float cut = big > 0.02f ? shards : shaker.strength > 0.55f ? shards * 0.8f : 0;
            float in = smooth(t / 0.2f) * (closeAt == 0 ? 1 : 1 - smooth(x / 0.85f));
            debrisReach = far2;
            if (!flung) broken = hasPic && far2 > 0 ? cut * Math.min(1, sum) : 0;
            // the more it crumbles, the less it moves as one
            quake.at(t, far2 > 0 ? Math.min(1, sum) * (1 - 0.8f * cut) : 0, far2, rumble * in * (1 + 1.6f * amp), quakeSpeed, face.getWidth());
            // flung from a whole screen, the bent picture melts into the pieces instead of snapping straight
            float apart = flung ? (inPieces ? 1 : smooth(x / 0.14f)) : scr * smooth(broken / 0.05f);
            sh.setFloatUniform("apart", apart);
            sh.setFloatUniform("hasScr", scr * (1 - apart));
            sh.setFloatUniform("whole", quake.whole);
            float back = closeAt == 0 ? smooth(t / 0.25f) : 1 - smooth(x / 0.85f);
            sh.setFloatUniform("dark", dim);
            glow = 1 + (gain - 1) * back;
            sh.setFloatUniform("gain", glow);
            sh.setFloatUniform("dust", flung ? dust * (1 - smooth(x / 0.22f)) : dust);
            sh.setFloatUniform("window", window);
        }
        return fade;
    }
}
