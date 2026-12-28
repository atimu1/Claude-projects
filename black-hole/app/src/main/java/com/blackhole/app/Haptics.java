package com.blackhole.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** What you feel: a steady hum, the quakes, the lightning, and a kick when it opens and closes. */
final class Haptics {
    private static Handler h;
    private static final VibrationAttributes USE = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY);

    private final Vibrator v;
    private final boolean on, fine;
    private final float power, hum, great, shock, bolt, open, close, drag;
    private final HoleView hole;
    private volatile boolean running;
    private volatile long kickUntil;

    static boolean enabled(Context c) { return Look.get(c).getBoolean("buzz", true); }

    private static synchronized Handler thread() {
        if (h == null) {
            HandlerThread t = new HandlerThread("haptics");
            t.start();
            h = new Handler(t.getLooper());
        }
        return h;
    }

    Haptics(Context c, HoleView hole) {
        this.hole = hole;
        v = c.getSystemService(Vibrator.class);
        SharedPreferences p = Look.get(c);
        on = enabled(c) && v != null && v.hasVibrator();
        fine = v != null && v.hasAmplitudeControl();
        power = p.getInt("hp_all", 100) / 100f;
        hum = p.getInt("hp_hum", 15) / 100f;
        great = p.getInt("hp_great", 100) / 100f;
        shock = p.getInt("hp_shock", 90) / 100f;
        bolt = p.getInt("hp_bolt", 60) / 100f;
        open = p.getInt("hp_open", 90) / 100f;
        close = p.getInt("hp_close", 70) / 100f;
        drag = p.getInt("hp_drag", 80) / 100f;
    }

    private void play(int ms, float strength) {
        float s = Math.max(0, Math.min(1, strength * power));
        if (s < 0.01f) return;
        try {
            // without strength control, a weaker buzz is a shorter one
            VibrationEffect e = fine ? VibrationEffect.createOneShot(ms, Math.max(1, Math.round(255 * s)))
                    : VibrationEffect.createOneShot(Math.max(5, Math.round(ms * s * 0.6f)), VibrationEffect.DEFAULT_AMPLITUDE);
            v.vibrate(e, USE);
        } catch (RuntimeException ignored) { }
    }

    private void kick(int ms, float strength) {
        if (!on || strength * power < 0.01f) return;
        kickUntil = android.os.SystemClock.uptimeMillis() + ms;
        thread().post(() -> play(ms, strength));
    }

    /** wait = how long until it surely isn't just a tap. */
    void start(long wait) {
        if (!on) return;
        running = true;
        thread().postDelayed(() -> { if (running) { kick(38, open); } }, wait);
        thread().postDelayed(tick, wait + 1);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (android.os.SystemClock.uptimeMillis() >= kickUntil) {
                float q = Math.max(hole.great() * great, Math.max(Math.min(1, hole.shock() * 1.15f) * shock, hole.tug() * drag));
                // quakes growl rather than drone
                float rough = q > 0.02f ? 0.72f + 0.28f * (float) Math.random() : 1f;
                float s = Math.max(hum * (hole.closing() ? 0 : 1), q * rough);
                play(fine ? 90 : 50, s);   // outlasts the next tick, so it never gaps
            }
            thread().postDelayed(this, 55);
        }
    };

    void lightning(boolean huge) { if (running) kick(huge ? 34 : 9, huge ? bolt : bolt * 0.45f); }

    /** The big hole hits the edge. */
    void slam() { if (running) kick(45, Math.min(1, drag * 1.4f)); }

    /** The big hole vanishes into the tiny one. */
    void gulp() { if (running) kick(70, Math.min(1, drag * 1.25f)); }

    void letGo() { if (running) kick(60, close); }

    /** quiet = it was only a tap. */
    void stop(boolean quiet) {
        if (!running) return;
        running = false;
        thread().removeCallbacks(tick);
        if (quiet) thread().post(() -> { try { v.cancel(); } catch (RuntimeException ignored) { } });
    }

    /** One buzz, for the Try buttons and small confirmations. */
    static void once(Context c, int ms, float strength) {
        if (!enabled(c)) return;
        Haptics x = new Haptics(c, null);
        if (x.on) thread().post(() -> x.play(ms, strength));
    }
}
