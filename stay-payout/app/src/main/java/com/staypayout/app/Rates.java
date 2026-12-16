package com.staypayout.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers which nightly rates you use. Each use adds 1 to that rate's score and
 * shrinks every older score a little, so the buttons favour rates you use often
 * and recently. The top 4 are shown, lowest price first, so they don't jump around.
 */
final class Rates {
    static final int SLOTS = 4;
    private static final float DECAY = 0.85f;
    private static final int KEEP = 12;
    private static final String KEY = "rateHistory";

    private Rates() {}

    static void use(Context c, float rate) {
        if (rate <= 0) return;
        SharedPreferences p = Calc.prefs(c);
        Map<Float, Float> m = load(p);
        for (Map.Entry<Float, Float> e : m.entrySet()) e.setValue(e.getValue() * DECAY);
        Float old = m.get(rate);
        m.put(rate, (old == null ? 0f : old) + 1f);
        while (m.size() > KEEP) {
            Float worst = null;
            for (Map.Entry<Float, Float> e : m.entrySet()) {
                if (worst == null || e.getValue() < m.get(worst)) worst = e.getKey();
            }
            m.remove(worst);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Float, Float> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        p.edit().putString(KEY, sb.toString()).apply();
    }

    /** Up to 4 rates for the buttons, lowest first. Never empty. */
    static float[] top(Context c) {
        SharedPreferences p = Calc.prefs(c);
        Map<Float, Float> m = load(p);
        if (m.isEmpty()) return new float[]{Calc.rate(p)};
        List<Map.Entry<Float, Float>> list = new ArrayList<>(m.entrySet());
        list.sort((a, b) -> Float.compare(b.getValue(), a.getValue()));
        int n = Math.min(SLOTS, list.size());
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = list.get(i).getKey();
        Arrays.sort(out);
        return out;
    }

    private static Map<Float, Float> load(SharedPreferences p) {
        Map<Float, Float> m = new LinkedHashMap<>();
        String s = p.getString(KEY, "");
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split(";")) {
            String[] kv = part.split("=");
            if (kv.length != 2) continue;
            try {
                m.put(Float.parseFloat(kv[0]), Float.parseFloat(kv[1]));
            } catch (NumberFormatException ignored) {
                // skip a damaged entry
            }
        }
        return m;
    }
}
