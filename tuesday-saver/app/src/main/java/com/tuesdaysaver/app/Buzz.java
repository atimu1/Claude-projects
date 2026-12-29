package com.tuesdaysaver.app;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** What you feel: a motor winding up or down, as strong as the slider says. */
final class Buzz {
    private Buzz() { }

    static void spin(Context c, boolean up) {
        float s = new Look(c).fx("fx_buzz", 60);
        Vibrator v = c.getSystemService(Vibrator.class);
        if (s < 0.01f || v == null || !v.hasVibrator()) return;
        int n = 14;
        long[] t = new long[n];
        int[] a = new int[n];
        for (int i = 0; i < n; i++) {
            float u = (i + 1f) / n, k = up ? u * u : (1 - u) * (1 - u);
            t[i] = 32;
            a[i] = i % 2 == 0 ? Math.max(1, Math.round(230 * s * k)) : Math.round(110 * s * k);
        }
        try {
            v.vibrate(v.hasAmplitudeControl() ? VibrationEffect.createWaveform(t, a, -1)
                    : VibrationEffect.createOneShot(up ? 40 : 20, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException ignored) { }
    }
}
