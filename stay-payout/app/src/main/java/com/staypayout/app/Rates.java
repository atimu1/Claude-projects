package com.staypayout.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers the nightly rates you use, for 6 quick buttons:
 * slots 0-2 are your most-used rates of all time (lowest price first),
 * slots 3-5 are your most recent rates not already shown (newest first).
 */
final class Rates {
    static final int SLOTS = 6;
    private static final int RECENT_KEEP = 12;
    private static final String COUNTS = "rateCounts";
    private static final String RECENT = "rateRecent";

    private Rates() {}

    static void use(Context c, float rate) {
        if (rate <= 0) return;
        SharedPreferences p = Calc.prefs(c);
        Map<Float, Integer> counts = loadCounts(p);
        Integer old = counts.get(rate);
        counts.put(rate, old == null ? 1 : old + 1);

        List<Float> recent = loadRecent(p);
        recent.remove((Float) rate);
        recent.add(0, rate);
        while (recent.size() > RECENT_KEEP) recent.remove(recent.size() - 1);

        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Float, Integer> e : counts.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        StringBuilder rb = new StringBuilder();
        for (Float f : recent) {
            if (rb.length() > 0) rb.append(';');
            rb.append(f);
        }
        p.edit().putString(COUNTS, sb.toString()).putString(RECENT, rb.toString()).apply();
    }

    /**
     * Six slots; 0 means "empty". Slots 0-2: most used. Slots 3-5: most recent.
     * With no history yet, the current rate fills the first slot.
     */
    static float[] slots(Context c) {
        SharedPreferences p = Calc.prefs(c);
        Map<Float, Integer> counts = loadCounts(p);
        List<Float> recent = loadRecent(p);
        float[] out = new float[SLOTS];
        if (counts.isEmpty()) {
            out[0] = Calc.rate(p);
            return out;
        }

        // Most used; ties go to the one used more recently.
        List<Float> keys = new ArrayList<>(counts.keySet());
        keys.sort((a, b) -> {
            int byCount = Integer.compare(counts.get(b), counts.get(a));
            if (byCount != 0) return byCount;
            return Integer.compare(rank(recent, a), rank(recent, b));
        });
        int nTop = Math.min(3, keys.size());
        float[] top = new float[nTop];
        for (int i = 0; i < nTop; i++) top[i] = keys.get(i);
        Arrays.sort(top);
        System.arraycopy(top, 0, out, 0, nTop);

        int k = 3;
        for (Float f : recent) {
            if (k >= SLOTS) break;
            boolean shown = false;
            for (float t : top) if (t == f) { shown = true; break; }
            if (!shown) out[k++] = f;
        }
        return out;
    }

    private static int rank(List<Float> recent, Float f) {
        int i = recent.indexOf(f);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    private static Map<Float, Integer> loadCounts(SharedPreferences p) {
        Map<Float, Integer> m = new LinkedHashMap<>();
        String s = p.getString(COUNTS, "");
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split(";")) {
            String[] kv = part.split("=");
            if (kv.length != 2) continue;
            try {
                m.put(Float.parseFloat(kv[0]), Integer.parseInt(kv[1]));
            } catch (NumberFormatException ignored) {
                // skip a damaged entry
            }
        }
        return m;
    }

    private static List<Float> loadRecent(SharedPreferences p) {
        List<Float> l = new ArrayList<>();
        String s = p.getString(RECENT, "");
        if (s == null || s.isEmpty()) return l;
        for (String part : s.split(";")) {
            try {
                l.add(Float.parseFloat(part));
            } catch (NumberFormatException ignored) {
                // skip a damaged entry
            }
        }
        return l;
    }
}
