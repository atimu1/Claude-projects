package com.blackhole.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import java.util.List;

/** Hands a tap or swipe from the activation area to whatever is underneath, like PyroPhone's strips do. */
final class Passer {
    private static final int FROM_ACCESSIBILITY = 0x800;   // MotionEvent.FLAG_IS_ACCESSIBILITY_EVENT
    private final BtnService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable restore = this::restore;
    private GestureDescription pending;
    private final java.util.ArrayDeque<Runnable> next = new java.util.ArrayDeque<>();
    private boolean busy, bounced;
    private int tries;
    private float x0, y0;
    private long sentAt;

    /** The last result, shown in the app so a problem can be seen. */
    static volatile boolean failed;

    Passer(BtnService s) { svc = s; }

    boolean busy() { return busy || openedAt > 0; }

    private long openedAt;

    /** As a finger lands: the area keeps this touch but already lets the next one through, so a tap goes on without a wait. */
    void open() {
        if (busy) return;
        openedAt = SystemClock.uptimeMillis();
        h.removeCallbacks(restore);
        svc.touchable(false);
    }

    /** That touch wasn't for anyone else. */
    void close() {
        if (openedAt == 0) return;
        openedAt = 0;
        if (!busy) svc.touchable(true);
    }

    /** How long the phone needs to let touches through; it learns upward. */
    private int delay() { return svc.prefs.getInt("pass_wait", 40); }

    /** True for a played-back touch that came back to us (directly, or by way of another app's strip). */
    boolean isOurs(MotionEvent e) {
        boolean played = e.getDeviceId() <= 0 || (e.getFlags() & FROM_ACCESSIBILITY) != 0;
        // while one is being sent, anything at that same spot is it, whatever the phone labels it as
        if (pending != null && sentAt > 0 && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < 24) {
            bounced = true;
            return true;
        }
        if (!played) return false;
        return SystemClock.uptimeMillis() - sentAt < 1000 && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < 40;
    }

    void pass(List<float[]> pts, long ms, boolean tap) {
        if (busy) {   // typing fast: this one goes right after the one on its way
            if (next.size() < 8) next.add(() -> start(pts, ms, tap));
            if (pending == null) runNext();
            return;
        }
        start(pts, ms, tap);
    }

    private boolean runNext() {
        Runnable r = next.poll();
        if (r != null) r.run();
        return r != null;
    }

    private void start(List<float[]> pts, long ms, boolean tap) {
        float[] a = pts.get(0);
        x0 = Math.max(0, a[0]);
        y0 = Math.max(0, a[1]);
        Path p = new Path();
        p.moveTo(x0, y0);
        long dur = Math.max(1, Math.min(ms, 20));
        if (!tap) {
            int step = Math.max(1, pts.size() / 60);
            for (int i = step; i < pts.size() - 1; i += step) p.lineTo(Math.max(0, pts.get(i)[0]), Math.max(0, pts.get(i)[1]));
            float[] z = pts.get(pts.size() - 1);
            p.lineTo(Math.max(0, z[0]), Math.max(0, z[1]));
            dur = Math.max(1, Math.min(ms, GestureDescription.getMaxGestureDuration()));
        }
        try {
            pending = new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, dur)).build();
        } catch (RuntimeException e) {
            return;
        }
        boolean wasOpen = busy;
        long waited = openedAt > 0 ? SystemClock.uptimeMillis() - openedAt : 0;
        openedAt = 0;
        busy = true;
        tries = 0;
        sentAt = 0;
        svc.touchable(false);
        h.removeCallbacks(restore);
        h.postDelayed(restore, dur + 2000);   // safety net
        h.postDelayed(this::send, wasOpen ? 10 : Math.max(0, delay() - waited));
    }

    private void send() {
        if (!busy || pending == null) return;
        bounced = false;
        tries++;
        sentAt = SystemClock.uptimeMillis();
        boolean ok = false;
        try {
            ok = svc.dispatchGesture(pending, new AccessibilityService.GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { sent(); }
                @Override public void onCancelled(GestureDescription d) { sent(); }
            }, h);
        } catch (RuntimeException ignored) { }
        failed = !ok;
        if (!ok) done();
    }

    private void sent() {
        sentAt = SystemClock.uptimeMillis();
        if (bounced && tries < 4) {   // it hit our own area: wait longer, now and from here on
            int d = Math.min(300, delay() + 15);
            svc.prefs.edit().putInt("pass_wait", d).apply();
            h.postDelayed(this::send, d);
            return;
        }
        done();
    }

    /** Stay open a moment longer: while typing fast, the next taps then go straight to the keys. */
    private void done() {
        pending = null;
        h.removeCallbacks(restore);
        if (!runNext()) h.postDelayed(restore, 200);
    }

    private void restore() {
        pending = null;
        next.clear();
        busy = false;
        if (openedAt == 0) svc.touchable(true);
    }

    void stop() { h.removeCallbacksAndMessages(null); busy = false; openedAt = 0; pending = null; next.clear(); }
}
