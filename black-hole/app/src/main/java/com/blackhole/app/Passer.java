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
    private boolean busy, bounced;
    private int tries;
    private float x0, y0;
    private long sentAt;

    /** The last result, shown in the app so a problem can be seen. */
    static volatile boolean failed;

    Passer(BtnService s) { svc = s; }

    boolean busy() { return busy; }

    /** True for a played-back touch that came back to us (directly, or by way of another app's strip). */
    boolean isOurs(MotionEvent e) {
        boolean played = e.getDeviceId() <= 0 || (e.getFlags() & FROM_ACCESSIBILITY) != 0;
        if (!played) return false;
        if (busy) { bounced = true; return true; }
        return SystemClock.uptimeMillis() - sentAt < 1000 && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < 40;
    }

    void pass(List<float[]> pts, long ms, boolean tap) {
        if (busy) return;
        float[] a = pts.get(0);
        x0 = Math.max(0, a[0]);
        y0 = Math.max(0, a[1]);
        Path p = new Path();
        p.moveTo(x0, y0);
        long dur = Math.max(1, Math.min(ms, 50));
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
        busy = true;
        tries = 0;
        svc.touchable(false);
        h.removeCallbacks(restore);
        h.postDelayed(restore, dur + 2000);   // safety net
        h.postDelayed(this::send, 25);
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
        if (bounced && tries < 4) { h.postDelayed(this::send, 30L * tries); return; }
        done();
    }

    /** Stay open a moment longer: while typing fast, the next taps then go straight to the keys. */
    private void done() {
        pending = null;
        h.removeCallbacks(restore);
        h.postDelayed(restore, 200);
    }

    private void restore() {
        pending = null;
        busy = false;
        svc.touchable(true);
    }

    void stop() { h.removeCallbacksAndMessages(null); busy = false; pending = null; }
}
