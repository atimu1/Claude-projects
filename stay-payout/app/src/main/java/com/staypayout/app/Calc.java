package com.staypayout.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.NumberFormat;
import java.util.Locale;

/** Stored inputs and the payout math, shared by the app screen and the widget. */
final class Calc {
    static final float DEFAULT_FEE = 15.5f;
    static final int[] PRESET_NIGHTS = {7, 14, 28, 30, 31};

    private Calc() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("payout", Context.MODE_PRIVATE);
    }

    static float rate(SharedPreferences p)  { return p.getFloat("rate", 45f); }
    static int nights(SharedPreferences p)  { return p.getInt("nights", 30); }
    static float fee(SharedPreferences p)   { return p.getFloat("fee", DEFAULT_FEE); }
    static float clean(SharedPreferences p) { return p.getFloat("clean", 0f); }

    /** What the guest pays before taxes: nights x rate + cleaning fee. */
    static double gross(SharedPreferences p) {
        return (double) rate(p) * nights(p) + clean(p);
    }

    /** Airbnb's host fee is taken from the whole subtotal, cleaning included. */
    static double feeAmount(SharedPreferences p) {
        return gross(p) * Math.min(100f, fee(p)) / 100.0;
    }

    static double net(SharedPreferences p) {
        return gross(p) - feeAmount(p);
    }

    static String money(double v) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(v);
    }

    /** 45 -> "45", 45.5 -> "45.5", 15.25 -> "15.25" */
    static String plain(float v) {
        if (v == Math.rint(v)) return String.valueOf((long) v);
        String s = String.format(Locale.US, "%.2f", v);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    static float parse(String s, float fallback) {
        try {
            float v = Float.parseFloat(s.trim());
            return v < 0 ? 0 : v;
        } catch (Exception e) {
            return fallback;
        }
    }
}
