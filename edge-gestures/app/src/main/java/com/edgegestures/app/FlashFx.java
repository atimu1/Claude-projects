package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.Random;

/**
 * Shows that the flashlight is on, whatever switched it on: a glow around the screen's edges, a
 * yellow status bar, a tap-to-turn-off pill, and optional scope, blur, flames and sparks.
 */
final class FlashFx {
    static final int DEF_COLOR = 0xFFFFD21F;

    private final EdgeService svc;
    private final WindowManager wm;
    private FxLayer layer;
    private View bar, blur;
    private TextView pill;
    private boolean showing;

    /** When the flashlight goes off, everything fades over this long instead of vanishing. */
    static final long FADE_MS = 10_000;
    private long fadeAt;   // 0 = not fading
    private final android.os.Handler fh = new android.os.Handler(android.os.Looper.getMainLooper());

    /** 1 while on, falling to 0 over the fade. */
    float fadeK() {
        if (fadeAt == 0) return 1f;
        return Math.max(0f, 1f - (SystemClock.uptimeMillis() - fadeAt) / (float) FADE_MS);
    }

    boolean fading() { return fadeAt != 0; }

    private final Runnable fadeStep = new Runnable() {
        @Override public void run() {
            if (fadeAt == 0) return;
            float k = fadeK();
            if (k <= 0f) { hide(); return; }
            // the yellow bar fades, and the blur eases off so the screen sharpens again
            if (bar != null && bar.getParent() != null) {
                int a = Math.round(i("fl_bar_a", 55) * 2.55f * k);
                bar.setBackgroundColor((a << 24) | (i("fl_color", DEF_COLOR) & 0xFFFFFF));
            }
            if (blur != null && blur.getParent() != null && Build.VERSION.SDK_INT >= 31) {
                Rect s = svc.screen();
                WindowManager.LayoutParams lp = base(0, 0, s.width(), s.height());
                lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                int r = Math.round(dp(i("fl_blur_r", 6)) * k * k);
                if (r < 1) { remove(blur); }
                else { lp.setBlurBehindRadius(r); lp.dimAmount = 0f; put(blur, lp); }
            }
            if (layer != null) layer.invalidate();
            fh.postDelayed(this, 80);
        }
    };

    FlashFx(EdgeService svc, WindowManager wm) {
        this.svc = svc;
        this.wm = wm;
    }

    private SharedPreferences p() { return svc.store.p; }
    private boolean b(String k, boolean def) { return p().getBoolean(k, def); }
    private int i(String k, int def) { return p().getInt(k, def); }
    private int dp(float v) { return Math.round(v * svc.getResources().getDisplayMetrics().density); }

    /** Called when the flashlight turns on or off, and when a setting changes. */
    void update() {
        boolean want = Torch.on || svc.store.p.getBoolean("fl_preview", false);
        if (!want) {
            // fade out slowly: flames stop, embers drift up and die out, the blur clears
            if (showing && fadeAt == 0) {
                fadeAt = SystemClock.uptimeMillis();
                remove(pill);
                fh.post(fadeStep);
            } else if (!showing) hide();
            return;
        }
        boolean wasFading = fadeAt != 0;
        fadeAt = 0;   // back on during a fade: carry on as normal
        fh.removeCallbacks(fadeStep);
        // flames that burnt out in a fade are marked finished; light them again
        if ((!showing || wasFading) && layer != null) layer.relight();
        showing = true;
        Rect s = svc.screen();
        int color = i("fl_color", DEF_COLOR);

        // soft blur behind everything (Android 12+)
        if (b("fl_blur", false) && Build.VERSION.SDK_INT >= 31) {
            if (blur == null) blur = new View(svc);
            WindowManager.LayoutParams lp = base(0, 0, s.width(), s.height());
            lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(dp(i("fl_blur_r", 6)));
            lp.dimAmount = 0f;
            put(blur, lp);
        } else remove(blur);

        // the drawn effects
        boolean anyDraw = b("fl_glow", true) || b("fl_scope", false) || b("fl_fire", false) || b("fl_sparks", false);
        if (anyDraw) {
            if (layer == null) layer = new FxLayer();
            layer.read();
            put(layer, base(0, 0, s.width(), s.height()));
            layer.invalidate();
        } else remove(layer);

        // yellow status bar
        if (b("fl_bar", true)) {
            if (bar == null) bar = new View(svc);
            int a = Math.round(i("fl_bar_a", 55) * 2.55f);
            bar.setBackgroundColor((a << 24) | (color & 0xFFFFFF));
            put(bar, base(0, 0, s.width(), statusBar()));
        } else remove(bar);

        // tap to turn off
        if (b("fl_pill", true) && Torch.on) {
            if (pill == null) {
                pill = new TextView(svc);
                pill.setText("🔦  Flashlight on · tap to turn off");
                pill.setTextSize(12);
                pill.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                pill.setGravity(Gravity.CENTER);
                pill.setPadding(dp(14), dp(6), dp(14), dp(6));
                pill.setOnClickListener(v -> Torch.set(svc, false));
            }
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(20));
            g.setColor(0xE6000000 | (color & 0xFFFFFF));
            pill.setBackground(g);
            pill.setTextColor(isLight(color) ? 0xFF1F1A00 : 0xFFFFFFFF);
            pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int w = pill.getMeasuredWidth(), h = pill.getMeasuredHeight();
            WindowManager.LayoutParams lp = base((s.width() - w) / 2, statusBar() + dp(6), w, h);
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            put(pill, lp);
        } else remove(pill);
    }

    void hide() {
        showing = false;
        fadeAt = 0;
        fh.removeCallbacks(fadeStep);
        remove(layer);
        remove(bar);
        remove(blur);
        remove(pill);
    }

    private static boolean isLight(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 150;
    }

    private int statusBar() {
        int id = svc.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? svc.getResources().getDimensionPixelSize(id) : dp(28);
    }

    private WindowManager.LayoutParams base(int x, int y, int w, int h) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return lp;
    }

    private void put(View v, WindowManager.LayoutParams lp) {
        try {
            if (v.getParent() != null) wm.updateViewLayout(v, lp);
            else wm.addView(v, lp);
        } catch (RuntimeException ignored) { }
    }

    private void remove(View v) {
        if (v == null || v.getParent() == null) return;
        try { wm.removeViewImmediate(v); } catch (RuntimeException ignored) { }
    }

    // ---- the drawn layer: edge glow, scope, flames, sparks

    @SuppressLint("ViewConstructor")
    private final class FxLayer extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint add = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Random rnd = new Random();
        private Bitmap dot;
        private boolean glow, pulse, scope, fire, sparks;
        private int color, glowA, glowW, scopeA, fireA, fireH;

        // flame and spark particles: x, y, vx, vy, life, max life, size
        private static final int FN = 140, SN = 40;
        private final float[][] fl = new float[FN][7], sp = new float[SN][7];
        private long last;

    private final Awake awake = new Awake(this);

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); awake.start(); }
    @Override protected void onDetachedFromWindow() { awake.stop(); super.onDetachedFromWindow(); }

        FxLayer() {
            super(svc);
            add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            for (float[] f : fl) f[4] = -1;
            for (float[] f : sp) f[4] = -1;
        }

        /** Every flame and ember ready to start again (after a fade burnt them out). */
        void relight() {
            for (float[] f : fl) f[4] = -1;
            for (float[] f : sp) f[4] = -1;
            last = 0;
        }

        void read() {
            glow = b("fl_glow", true);
            pulse = b("fl_pulse", true);
            scope = b("fl_scope", false);
            fire = b("fl_fire", false);
            sparks = b("fl_sparks", false);
            color = i("fl_color", DEF_COLOR);
            glowA = Math.round(i("fl_glow_a", 45) * 2.55f);
            glowW = dp(i("fl_glow_w", 26));
            scopeA = Math.round(i("fl_scope_a", 55) * 2.55f);
            fireA = i("fl_fire_a", 35);
            fireH = i("fl_fire_h", 45);
        }

        private Bitmap dot() {
            if (dot != null) return dot;
            int n = 64;
            dot = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(dot);
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setShader(new RadialGradient(n / 2f, n / 2f, n / 2f,
                    new int[]{0xFFFFFFFF, 0x99FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(n / 2f, n / 2f, n / 2f, g);
            return dot;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (!showing) return;
            float W = getWidth(), H = getHeight();
            long now = SystemClock.uptimeMillis();
            float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
            last = now;
            float k = fadeK();
            boolean fadingNow = fading();
            boolean animate = fadingNow;

            if (scope) {
                int sa = Math.round(scopeA * k);
                float rad = (float) Math.hypot(W, H) / 2f;
                paint.setShader(new RadialGradient(W / 2f, H / 2f, rad,
                        new int[]{0x00000000, 0x00000000, sa << 24, Math.round(Math.min(255, scopeA + 60) * k) << 24},
                        new float[]{0f, 0.38f, 0.8f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, W, H, paint);
                paint.setShader(null);
            }

            if (glow) {
                float pk = 1f;
                if (pulse) { pk = 0.6f + 0.4f * (float) (0.5 + 0.5 * Math.sin(now / 1000.0 * Math.PI)); animate = true; }
                int a = Math.round(glowA * pk * k);
                int solid = (a << 24) | (color & 0xFFFFFF), clear = color & 0xFFFFFF;
                paint.setShader(new LinearGradient(0, 0, 0, glowW, solid, clear, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, W, glowW, paint);
                paint.setShader(new LinearGradient(0, H, 0, H - glowW, solid, clear, Shader.TileMode.CLAMP));
                c.drawRect(0, H - glowW, W, H, paint);
                paint.setShader(new LinearGradient(0, 0, glowW, 0, solid, clear, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, glowW, H, paint);
                paint.setShader(new LinearGradient(W, 0, W - glowW, 0, solid, clear, Shader.TileMode.CLAMP));
                c.drawRect(W - glowW, 0, W, H, paint);
                paint.setShader(null);
            }

            if (fire) { flames(c, W, H, dt, k, fadingNow); animate = true; }
            // embers: their own option, plus the ones the flames leave behind as they die out
            if (sparks || (fadingNow && fire)) { sparks(c, W, H, dt, k, fadingNow); animate = true; }

            // battery: this covers the whole screen. Moving flames and embers get 60 frames a second, the slow
            // pulse 20, and nothing is drawn while the screen is off.
            if (!animate || !awake.on) last = 0;
            else postInvalidateDelayed(fire || sparks ? 16 : 50);
        }

        /** Soft glowing blobs rising from the bottom, white-yellow at the base, orange then red as they fade. */
        private void flames(Canvas c, float W, float H, float dt, float k, boolean fadingNow) {
            Bitmap b = dot();
            float top = H * (1f - fireH / 100f);
            float base = W / 9f;
            for (float[] f : fl) {
                if (f[4] <= -2) continue;   // burnt out during the fade
                if (f[4] < 0 || f[4] > f[5]) {
                    if (fadingNow) {
                        // no new flames: a dying one may leave an ember that keeps drifting up
                        if (f[4] > f[5] && rnd.nextFloat() < 0.6f * k + 0.15f) ember(f[0], f[1]);
                        f[4] = -2;
                        continue;
                    }
                    f[0] = rnd.nextFloat() * W;
                    f[1] = H + base * 0.3f;
                    f[2] = (rnd.nextFloat() - 0.5f) * 30 * getResources().getDisplayMetrics().density;
                    f[3] = -(0.35f + rnd.nextFloat() * 0.5f) * (H - top);
                    f[5] = 0.9f + rnd.nextFloat() * 1.2f;
                    f[4] = rnd.nextFloat() * f[5] * (f[4] == -1 ? 1f : 0f);
                    f[6] = base * (0.6f + rnd.nextFloat() * 0.9f);
                }
                f[4] += dt;
                float t = f[4] / f[5];
                f[0] += (f[2] + (float) Math.sin((f[1] + f[4] * 300) / 60f) * 20) * dt;
                f[1] += f[3] * dt;
                float size = f[6] * (1f - 0.7f * t);
                int col = t < 0.25f ? mix(0xFFFFF4C0, 0xFFFFB020, t / 0.25f)
                        : t < 0.6f ? mix(0xFFFFB020, 0xFFFF4A10, (t - 0.25f) / 0.35f)
                        : mix(0xFFFF4A10, 0xFF801000, (t - 0.6f) / 0.4f);
                float fade = t < 0.15f ? t / 0.15f : 1f - (t - 0.15f) / 0.85f;
                add.setColorFilter(new PorterDuffColorFilter(col, PorterDuff.Mode.MULTIPLY));
                add.setAlpha(Math.max(0, Math.min(255, Math.round(255 * fireA / 100f * fade * k))));
                r.set(f[0] - size / 2, f[1] - size * 0.7f, f[0] + size / 2, f[1] + size * 0.7f);
                c.drawBitmap(b, null, r, add);
            }
            add.setColorFilter(null);
        }

        /** Tiny bright embers drifting up and flickering out. */
        /** Starts an ember where a flame burnt out. */
        private void ember(float x, float y) {
            float d = getResources().getDisplayMetrics().density;
            for (float[] f : sp) {
                if (f[4] >= 0 && f[4] <= f[5]) continue;
                f[0] = x; f[1] = y;
                f[2] = (rnd.nextFloat() - 0.5f) * 40 * d;
                f[3] = -(60 + rnd.nextFloat() * 160) * d;
                f[5] = 2f + rnd.nextFloat() * 3f;
                f[4] = 0;
                f[6] = (1.2f + rnd.nextFloat() * 2f) * d;
                return;
            }
        }

        private void sparks(Canvas c, float W, float H, float dt, float k, boolean fadingNow) {
            float d = getResources().getDisplayMetrics().density;
            for (float[] f : sp) {
                if (f[4] < 0 || f[4] > f[5]) {
                    // while fading, fewer and fewer new embers start; flames' leftovers come from ember()
                    if (fadingNow && (!sparks || rnd.nextFloat() > k * 0.05f)) { f[4] = -3; continue; }
                    f[0] = rnd.nextFloat() * W;
                    f[1] = H - rnd.nextFloat() * H * 0.2f;
                    f[2] = (rnd.nextFloat() - 0.5f) * 60 * d;
                    f[3] = -(80 + rnd.nextFloat() * 220) * d;
                    f[5] = 1.2f + rnd.nextFloat() * 2f;
                    f[4] = f[4] == -1 ? rnd.nextFloat() * f[5] : 0;
                    f[6] = (1.2f + rnd.nextFloat() * 2f) * d;
                }
                f[4] += dt;
                f[0] += f[2] * dt + (rnd.nextFloat() - 0.5f) * 2 * d;
                f[1] += f[3] * dt;
                float t = f[4] / f[5];
                int a = Math.round(255 * (1 - t) * (0.6f + 0.4f * rnd.nextFloat()) * Math.min(1f, k * 1.4f));
                paint.setColor((Math.max(0, a) << 24) | (mix(0xFFFFF0A0, 0xFFFF7020, t) & 0xFFFFFF));
                c.drawCircle(f[0], f[1], f[6], paint);
            }
        }

        private int mix(int a, int b, float t) {
            t = Math.max(0, Math.min(1, t));
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
        }
    }
}
