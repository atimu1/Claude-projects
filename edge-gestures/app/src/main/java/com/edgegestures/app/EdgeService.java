package com.edgegestures.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Draws the edge strips over everything and runs their gestures. */
public class EdgeService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    static EdgeService instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<ZoneView> views = new ArrayList<>();
    private WindowManager wm;
    private Store store;
    private Vibrator vib;

    private Rect keyboard;          // null when the keyboard is closed
    private String foreground = "";
    private int replaying;

    // Cached settings, read by ZoneView.
    float swipePx = 60;
    int holdMs = 450;
    boolean highlight = true;
    private boolean vibrate = true;

    private final Runnable relayout = this::layoutAll;
    private final Runnable restoreTouch = () -> {
        replaying = 0;
        setTouchable(true);
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        store = new Store(this);
        store.p.registerOnSharedPreferenceChangeListener(this);
        readSettings();
        rebuild();
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    private void shutdown() {
        if (store != null) store.p.unregisterOnSharedPreferenceChangeListener(this);
        h.removeCallbacksAndMessages(null);
        removeAll();
        views.clear();
        if (instance == this) instance = null;
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Rotation or folding/unfolding: the screen size changed.
        h.removeCallbacks(relayout);
        h.postDelayed(relayout, 120);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        readSettings();
        if (Store.K_ZONES.equals(key)) rebuild();
        else layoutAll();
    }

    private void readSettings() {
        swipePx = dp(store.swipeDp());
        holdMs = store.holdMs();
        highlight = store.highlight();
        vibrate = store.vibrate();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int type = e.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null) {
            String pkg = e.getPackageName().toString();
            if (!pkg.equals("com.android.systemui") && !pkg.equals(imePackage())
                    && !pkg.equals(foreground)) {
                foreground = pkg;
                layoutAll();
            }
        }
        checkKeyboard();
    }

    private String imePackage() {
        String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (id == null) return "";
        int slash = id.indexOf('/');
        return slash > 0 ? id.substring(0, slash) : id;
    }

    private void checkKeyboard() {
        Rect found = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    if (r.height() > dp(60)) found = r;
                }
            }
        } catch (RuntimeException ignored) { }
        boolean changed = (found == null) != (keyboard == null)
                || (found != null && !found.equals(keyboard));
        if (changed) {
            keyboard = found;
            layoutAll();
        }
    }

    // ---- strips

    private void rebuild() {
        removeAll();
        views.clear();
        for (Zone z : store.zones()) views.add(new ZoneView(this, this, z));
        layoutAll();
    }

    private void removeAll() {
        for (ZoneView v : views) detach(v);
    }

    private Rect screen() {
        DisplayMetrics m = new DisplayMetrics();
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        d.getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }

    void layoutAll() {
        if (wm == null) return;
        Rect s = screen();
        boolean landscape = s.width() > s.height();
        Set<String> excluded = store.excluded();
        boolean off = store.paused()
                || (landscape && store.offInLandscape())
                || excluded.contains(foreground);
        boolean kbOpen = keyboard != null && keyboard.top > 0 && keyboard.top < s.height();

        for (ZoneView v : views) {
            Zone z = v.zone;
            int w = Math.max(1, dp(z.widthDp));
            int top = s.height() * Math.min(z.top, z.bottom) / 100;
            int bottom = s.height() * Math.max(z.top, z.bottom) / 100;
            if (bottom - top < dp(24)) bottom = top + dp(24);
            boolean show = !off;
            boolean move = false;
            switch (z.kb) {
                case Zone.KB_HIDE: if (kbOpen) show = false; break;
                case Zone.KB_ONLY: if (!kbOpen) show = false; else move = true; break;
                case Zone.KB_MOVE: if (kbOpen) move = true; break;
                default: break;
            }
            if (move) {
                int hgt = bottom - top;
                bottom = keyboard.top;
                top = Math.max(0, bottom - hgt);
            }
            int x = z.side == Zone.LEFT ? 0 : s.width() - w;
            if (show) attach(v, x, top, w, bottom - top);
            else detach(v);
        }
    }

    private WindowManager.LayoutParams params(int x, int y, int w, int hgt) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, hgt,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (replaying > 0) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return lp;
    }

    private void attach(ZoneView v, int x, int y, int w, int hgt) {
        WindowManager.LayoutParams lp = params(x, y, w, hgt);
        try {
            if (v.attached) wm.updateViewLayout(v, lp);
            else {
                wm.addView(v, lp);
                v.attached = true;
            }
            v.invalidate();
        } catch (RuntimeException ignored) { }
    }

    private void detach(ZoneView v) {
        if (!v.attached) return;
        try {
            wm.removeViewImmediate(v);
        } catch (RuntimeException ignored) { }
        v.attached = false;
    }

    private void setTouchable(boolean on) {
        for (ZoneView v : views) {
            if (!v.attached) continue;
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
            if (lp == null) continue;
            if (on) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            try {
                wm.updateViewLayout(v, lp);
            } catch (RuntimeException ignored) { }
        }
    }

    // ---- called by the strips

    void fire(String code) {
        if (vibrate && vib != null && vib.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= 29) vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                else vib.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE));
            } catch (RuntimeException ignored) { }
        }
        Actions.perform(this, code);
    }

    /**
     * Sends a touch that landed on a strip to whatever is underneath: the strips
     * stop catching touches for a moment, the same touch is played back, then
     * they catch touches again.
     */
    void replay(List<float[]> pts, long duration, boolean tap) {
        if (pts.isEmpty()) return;
        Path path = new Path();
        float[] first = pts.get(0);
        path.moveTo(Math.max(0, first[0]), Math.max(0, first[1]));
        long dur;
        if (tap) {
            dur = Math.max(1, Math.min(duration, 60));
        } else {
            int step = Math.max(1, pts.size() / 60);
            float[] last = first;
            for (int i = step; i < pts.size(); i += step) {
                last = pts.get(i);
                path.lineTo(Math.max(0, last[0]), Math.max(0, last[1]));
            }
            float[] end = pts.get(pts.size() - 1);
            if (end != last) path.lineTo(Math.max(0, end[0]), Math.max(0, end[1]));
            dur = Math.max(1, Math.min(duration, GestureDescription.getMaxGestureDuration()));
        }
        final GestureDescription g;
        try {
            g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, dur))
                    .build();
        } catch (RuntimeException e) {
            return;
        }
        replaying++;
        setTouchable(false);
        h.removeCallbacks(restoreTouch);
        h.postDelayed(restoreTouch, dur + 1500);   // safety net
        h.postDelayed(() -> {
            boolean sent = dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { finished(); }
                @Override public void onCancelled(GestureDescription d) { finished(); }
            }, h);
            if (!sent) finished();
        }, 30);
    }

    private void finished() {
        h.postDelayed(() -> {
            replaying = Math.max(0, replaying - 1);
            if (replaying == 0) {
                h.removeCallbacks(restoreTouch);
                setTouchable(true);
            }
        }, 20);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
