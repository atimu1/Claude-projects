package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Puts the Screen Buttons on screen. Each one is two windows: the picture (never touchable) and an
 * invisible touch area, so the touch area can be bigger or smaller than the picture.
 */
final class ScreenButtons {
    private final EdgeService svc;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, ScreenBtnView> pics = new HashMap<>();
    private final Map<String, View> touches = new HashMap<>();
    private List<ScreenBtn> list = new ArrayList<>();
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private boolean sampling, sampleBusy;

    /** What matching last did, shown in the Screen Buttons tab so problems can be seen. */
    static volatile String matchStatus = null;
    static volatile long matchAt = 0;
    static volatile int matchTop, matchBottom;
    static volatile boolean matchOk;

    private static void report(boolean ok, String msg, int top, int bottom) {
        matchOk = ok;
        matchStatus = msg;
        matchAt = System.currentTimeMillis();
        matchTop = top;
        matchBottom = bottom;
    }

    ScreenButtons(EdgeService svc, WindowManager wm) {
        this.svc = svc;
        this.wm = wm;
        refresh();
    }

    void refresh() {
        list = ScreenBtn.load(svc.store.p);
        List<String> keep = new ArrayList<>();
        for (ScreenBtn b : list) {
            keep.add(b.id);
            ScreenBtnView v = pics.get(b.id);
            if (v == null) {
                v = new ScreenBtnView(svc, b);
                pics.put(b.id, v);
                touches.put(b.id, touchView(b.id));
            } else {
                v.set(b);
            }
        }
        for (String id : new ArrayList<>(pics.keySet())) {
            if (keep.contains(id)) continue;
            remove(pics.remove(id));
            remove(touches.remove(id));
        }
        layout();
    }

    private ScreenBtn byId(String id) {
        for (ScreenBtn b : list) if (b.id.equals(id)) return b;
        return null;
    }

    void layout() {
        Rect s = svc.screen();
        Rect kb = svc.keyboardRect();
        boolean kbOpen = kb != null && kb.top > 0 && kb.top < s.height();
        boolean paused = svc.store.paused();
        boolean any = false;
        for (ScreenBtn b : list) {
            ScreenBtnView pic = pics.get(b.id);
            View touch = touches.get(b.id);
            boolean show = b.on && !(b.kb == 2 && kbOpen);   // the bars' "All" switch doesn't touch these
            if (!show) { remove(pic); remove(touch); continue; }
            if (b.colorSrc == 1 || b.colorSrc == 2) any = true;   // only screen/keyboard matching needs screenshots
            int up = b.kb == 1 && kbOpen ? kbShift(b, s, kb) : 0;
            place(pic, b, s, dp(b.len), dp(b.depth), false, up);
            place(touch, b, s, dp(b.touchLen), dp(b.touchDepth), true, up);
            if (b.showArea) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(0x3300E5FF);
                g.setStroke(dp(2), 0xCC00E5FF, dp(6), dp(4));
                g.setCornerRadius(dp(6));
                touch.setBackground(g);
            } else {
                touch.setBackground(null);
            }
        }
        setSampling(any && Build.VERSION.SDK_INT >= 30);
    }

    /** Lays a window of the given length (along the edge) and depth against the button's edge. */
    /** How far to lift a button so it sits right on top of the keyboard. */
    private int kbShift(ScreenBtn b, Rect s, Rect kb) {
        int len = dp(Math.max(b.len, b.touchLen)), depth = dp(Math.max(b.depth, b.touchDepth));
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int picLen = dp(b.len);
        int edgeLen = horizontal ? s.width() : s.height();
        int center = Math.round((edgeLen - picLen) * b.pos / 100f) + picLen / 2;
        int bottom;
        if (b.edge == ScreenBtn.BOTTOM) bottom = s.height() - dp(b.lift);
        else if (b.edge == ScreenBtn.TOP) bottom = dp(b.lift) + depth;
        else bottom = center + len / 2;
        return Math.max(0, bottom - kb.top);
    }

    private void place(View v, ScreenBtn b, Rect s, int len, int depth, boolean touchable, int up) {
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int edgeLen = horizontal ? s.width() : s.height();
        // the center sits at pos% along the edge, using the picture's length so the touch area stays centered on it
        int picLen = dp(b.len);
        int center = Math.round((edgeLen - picLen) * b.pos / 100f) + picLen / 2;
        int start = center - len / 2;
        int lift = dp(b.lift);
        int x, y, w, hgt;
        switch (b.edge) {
            case ScreenBtn.TOP: x = start; y = lift; w = len; hgt = depth; break;
            case ScreenBtn.LEFT: x = lift; y = start; w = depth; hgt = len; break;
            case ScreenBtn.RIGHT: x = s.width() - depth - lift; y = start; w = depth; hgt = len; break;
            default: x = start; y = s.height() - depth - lift; w = len; hgt = depth; break;
        }
        y -= up;
        WindowManager.LayoutParams lp = svc.params(x, y, Math.max(1, w), Math.max(1, hgt));
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (!touchable) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        // battery: asking the phone to lay a window out again when nothing moved costs as much as moving it
        if (v.getParent() != null && v.getLayoutParams() instanceof WindowManager.LayoutParams) {
            WindowManager.LayoutParams o = (WindowManager.LayoutParams) v.getLayoutParams();
            if (o.x == lp.x && o.y == lp.y && o.width == lp.width && o.height == lp.height && o.flags == lp.flags) return;
        }
        try {
            if (v.getParent() != null) wm.updateViewLayout(v, lp);
            else wm.addView(v, lp);
        } catch (RuntimeException ignored) { }
    }

    private void remove(View v) {
        if (v == null || v.getParent() == null) return;
        try { wm.removeViewImmediate(v); } catch (RuntimeException ignored) { }
    }

    void torchChanged() {
        for (ScreenBtnView v : pics.values()) v.invalidate();
        // start matching again straight away (the flashlight's own effects shouldn't leave it stuck)
        sampleBusy = false;
        if (sampling) {
            h.removeCallbacks(sampler);
            h.postDelayed(sampler, Torch.on ? 1500 : 400);
        }
    }

    private long sampleStarted;

    void shutdown() {
        sampling = false;
        h.removeCallbacksAndMessages(null);
        for (View v : pics.values()) remove(v);
        for (View v : touches.values()) remove(v);
        pics.clear();
        touches.clear();
        work.shutdownNow();
    }

    private int dp(float v) { return Math.round(v * svc.getResources().getDisplayMetrics().density); }

    // ---- touches: tap, double tap, hold

    @SuppressLint("ClickableViewAccessibility")
    private View touchView(String id) {
        View t = new View(svc);
        final long[] downAt = {0}, lastTap = {0};
        final boolean[] held = {false}, moved = {false};
        final float[] down = {0, 0};
        final int slop = android.view.ViewConfiguration.get(svc).getScaledTouchSlop();
        final Runnable[] single = {null};
        Runnable hold = () -> {
            ScreenBtn b = byId(id);
            if (b == null || b.hold.isEmpty()) return;
            held[0] = true;
            run(b, b.hold);
        };
        t.setOnTouchListener((v, e) -> {
            ScreenBtn b = byId(id);
            if (b == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downAt[0] = e.getEventTime();
                    held[0] = false;
                    moved[0] = false;
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    h.postDelayed(hold, 450);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    // drag to move it along its edge, like the voice bubble
                    if (held[0] || b.lockPos) return true;
                    if (!moved[0] && Math.hypot(e.getRawX() - down[0], e.getRawY() - down[1]) > slop) {
                        moved[0] = true;
                        h.removeCallbacks(hold);
                    }
                    if (moved[0]) dragTo(b, e.getRawX(), e.getRawY(), false);
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    h.removeCallbacks(hold);
                    if (moved[0]) { dragTo(b, e.getRawX(), e.getRawY(), true); return true; }
                    if (held[0]) return true;
                    long now = e.getEventTime();
                    if (!b.dbl.isEmpty()) {
                        if (single[0] != null && now - lastTap[0] < 300) {   // second tap
                            h.removeCallbacks(single[0]);
                            single[0] = null;
                            run(b, b.dbl);
                            return true;
                        }
                        lastTap[0] = now;
                        single[0] = () -> { single[0] = null; ScreenBtn bb = byId(id); if (bb != null) run(bb, bb.tap); };
                        h.postDelayed(single[0], 300);
                    } else {
                        run(b, b.tap);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(hold);
                    return true;
                default:
                    return true;
            }
        });
        return t;
    }

    /** Follows the finger along the edge; a side button let go on the other half of the screen jumps to that side. */
    private void dragTo(ScreenBtn b, float rx, float ry, boolean done) {
        Rect s = svc.screen();
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int picLen = dp(b.len);
        int edgeLen = horizontal ? s.width() : s.height();
        float c = horizontal ? rx : ry;
        int room = Math.max(1, edgeLen - picLen);
        b.pos = Math.max(0, Math.min(100, Math.round((c - picLen / 2f) * 100f / room)));
        if (done) {
            if (b.edge == ScreenBtn.LEFT && rx > s.width() / 2f) b.edge = ScreenBtn.RIGHT;
            else if (b.edge == ScreenBtn.RIGHT && rx < s.width() / 2f) b.edge = ScreenBtn.LEFT;
            ScreenBtn.save(svc.store.p, list);   // refresh() follows from the saved list
        } else {
            layout();
        }
    }

    private void run(ScreenBtn b, String code) {
        ScreenBtnView v = pics.get(b.id);
        if (v != null) v.pressed();
        svc.buzz();
        if (code == null || code.isEmpty()) {
            android.widget.Toast.makeText(svc, b.name + ": nothing set yet. Pick an action in Screen Buttons.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if ("screenshot".equals(code)) h.postDelayed(() -> Actions.perform(svc, code), 250);
        else Actions.perform(svc, code);
    }

    // ---- matching the screen's colors (same way as the voice bubble)

    // Battery: a screenshot is the costly part, so take one only when something on screen changed
    // (an app opened, scrolled, typed...) and at most every 2.5 s; with nothing happening, once every 20 s;
    // with the screen off, never.
    private volatile boolean dirty = true;
    private long lastShot;

    /** Something on screen changed (called from the service's events). */
    void screenChanged() { dirty = true; }

    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (!sampling) return;
            long now = SystemClock.uptimeMillis();
            android.os.PowerManager pm = svc.getSystemService(android.os.PowerManager.class);
            boolean awake = pm == null || pm.isInteractive();
            if (awake && (dirty || now - lastShot > 20000)) {
                dirty = false;
                lastShot = now;
                sample(1);
                sample(2);
            }
            h.postDelayed(this, awake ? 2500 : 5000);
        }
    };

    private void setSampling(boolean want) {
        if (want == sampling) return;
        sampling = want;
        h.removeCallbacks(sampler);
        if (want) h.post(sampler);
    }

    private boolean wants(int src) {
        for (ScreenBtn b : list) if (b.on && b.colorSrc == src) return true;
        return false;
    }

    /** The screenshot never leaves the phone: it's shrunk to a couple of colors and thrown away. */
    private void sample(int src) {
        // a screenshot that never answered must not stop matching for good
        if (sampleBusy && SystemClock.uptimeMillis() - sampleStarted > 4000) sampleBusy = false;
        if (Build.VERSION.SDK_INT < 30 || sampleBusy || !wants(src)) return;
        // while the flashlight's glow and yellow bar are showing they'd be what gets matched: wait
        if (Torch.on) return;
        Rect s = svc.screen();
        Rect region = src == 2 ? svc.keyboardRect() : new Rect(0, dp(40), s.width(), s.height());
        if (region == null) return;
        sampleBusy = true;
        sampleStarted = SystemClock.uptimeMillis();
        try {
            svc.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, svc.getMainExecutor(),
                    new android.accessibilityservice.AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(android.accessibilityservice.AccessibilityService.ScreenshotResult result) {
                            work.execute(() -> {
                                int[] colors = null;
                                android.hardware.HardwareBuffer hb = result.getHardwareBuffer();
                                try {
                                    Bitmap hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                                    if (hw != null) {
                                        Bitmap sw = hw.copy(Bitmap.Config.ARGB_8888, false);
                                        hw.recycle();
                                        if (sw != null) { colors = dominant(sw, region); sw.recycle(); }
                                    }
                                } catch (Throwable ignored) {   // even running out of memory must not leave matching stuck
                                } finally {
                                    try { hb.close(); } catch (Throwable ignored) { }
                                }
                                int[] c = colors;
                                h.post(() -> {
                                    sampleBusy = false;
                                    if (c == null) { report(false, "Got a screenshot but couldn't read its colors", 0, 0); return; }
                                    report(true, "Matched", c[0], c[1]);
                                    for (ScreenBtn b : list) {
                                        if (b.colorSrc != src) continue;
                                        ScreenBtnView v = pics.get(b.id);
                                        if (v != null) v.setAutoColors(c[0], c[1]);
                                    }
                                });
                            });
                        }

                        @Override public void onFailure(int errorCode) {
                            sampleBusy = false;
                            String why;
                            switch (errorCode) {
                                case 1: why = "The phone hasn't given PyroPhone screenshot access yet. Turn PyroPhone off and back on in Accessibility settings."; break;
                                case 3: why = "Screenshots asked too often (will retry)"; break;
                                case 4: why = "The screen can't be captured right now (will retry)"; break;
                                case 2: why = "The phone's screenshot service had an error (will retry)"; break;
                                default: why = "Screenshot refused (code " + errorCode + ")";
                            }
                            report(false, why, 0, 0);
                        }
                    });
        } catch (RuntimeException e) {
            sampleBusy = false;
            report(false, "Screenshot failed: " + e.getClass().getSimpleName(), 0, 0);
        }
    }

    private static int[] dominant(Bitmap b, Rect region) {
        Rect r = new Rect(region);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight()) || r.isEmpty()) return null;
        int[] count = new int[4096];
        long[] sr = new long[4096], sg = new long[4096], sb = new long[4096];
        int steps = 48;
        for (int i = 0; i < steps; i++) {
            for (int j = 0; j < steps; j++) {
                int x = r.left + (int) ((i + 0.5f) * r.width() / steps);
                int y = r.top + (int) ((j + 0.5f) * r.height() / steps);
                int px = b.getPixel(x, y);
                int red = (px >> 16) & 0xFF, gr = (px >> 8) & 0xFF, bl = px & 0xFF;
                int key = (red >> 4) << 8 | (gr >> 4) << 4 | (bl >> 4);
                count[key]++;
                sr[key] += red; sg[key] += gr; sb[key] += bl;
            }
        }
        // Score each color by how much of the screen it covers AND how colorful it is, so a big
        // dark background doesn't win over the colors you actually notice.
        float[] score = new float[4096];
        float[] hsv = new float[3];
        int total = steps * steps;
        for (int k = 0; k < 4096; k++) {
            if (count[k] == 0) continue;
            android.graphics.Color.colorToHSV(avg(k, count, sr, sg, sb), hsv);
            float share = count[k] / (float) total;
            if (share < 0.004f) continue;                       // stray pixels
            score[k] = (float) Math.sqrt(share) * (0.15f + hsv[1] * Math.min(1f, hsv[2] * 1.6f));
        }
        int first = -1, second = -1;
        for (int k = 0; k < 4096; k++) if (score[k] > 0 && (first < 0 || score[k] > score[first])) first = k;
        if (first < 0) return null;
        int c1 = avg(first, count, sr, sg, sb);
        for (int k = 0; k < 4096; k++) {
            if (score[k] <= 0 || k == first) continue;
            if (dist(avg(k, count, sr, sg, sb), c1) < 70) continue;
            if (second < 0 || score[k] > score[second]) second = k;
        }
        int c2 = second >= 0 ? avg(second, count, sr, sg, sb) : shade(c1);
        return new int[]{lively(c1), lively(c2)};
    }

    private static int avg(int k, int[] n, long[] r, long[] g, long[] b) {
        return 0xFF000000 | (int) (r[k] / n[k]) << 16 | (int) (g[k] / n[k]) << 8 | (int) (b[k] / n[k]);
    }

    private static int dist(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static int shade(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[2] = hsv[2] > 0.5f ? hsv[2] * 0.6f : Math.min(1f, hsv[2] + 0.35f);
        return android.graphics.Color.HSVToColor(hsv);
    }

    private static int lively(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(1f, hsv[1] * 1.35f + 0.08f);
        hsv[2] = Math.max(0.45f, hsv[2]);
        return android.graphics.Color.HSVToColor(hsv);
    }
}
