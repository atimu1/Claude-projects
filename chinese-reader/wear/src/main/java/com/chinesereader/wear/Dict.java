package com.chinesereader.wear;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline Chinese-English dictionary (CC-CEDICT, CC BY-SA 4.0, by MDBG), sorted most common first.
 * Loaded once in the background; lookups take English or Chinese.
 */
final class Dict {
    static final class Hit {
        final String h, p, d;
        final double score;
        Hit(String h, String p, String d, double score) { this.h = h; this.p = p; this.d = d; this.score = score; }
        /** First senses, without measure-word notes, for a small screen. */
        String shortDef() {
            String[] s = d.split(" / ");
            StringBuilder b = new StringBuilder();
            for (String x : s) {
                x = x.replaceAll("CL:[^ ]*", "").trim();
                if (x.isEmpty()) continue;
                if (b.length() > 0) b.append("; ");
                b.append(x);
                if (b.length() > 60) break;
            }
            return b.toString();
        }
    }

    private static String[] H, P, D, L;
    private static int[] F;
    private static final CountDownLatch ready = new CountDownLatch(1);
    private static boolean started;

    private static final Pattern BAD = Pattern.compile(
            "surname|variant of|used in names|old variant|archaic|abbr\\.|\\(literary\\)|\\(dialect\\)|\\(Tw\\)|\\(Cantonese\\)|\\(old\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FILL = Pattern.compile(
            "^(how (do|would|can) (you|i) say|what('s| is| are)|how to say|say|the word( for)?|in chinese|chinese for)\\s+");
    private static final Pattern HAN = Pattern.compile("[\\u3400-\\u9FFF\\uF900-\\uFAFF]");

    private Dict() { }

    static synchronized void load(Context c) {
        if (started) return;
        started = true;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            List<String[]> rows = new ArrayList<>(130000);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    app.getAssets().open("dict.tsv"), StandardCharsets.UTF_8), 1 << 16)) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t", -1);
                    if (f.length >= 4) rows.add(f);
                }
            } catch (Exception ignored) { }
            int n = rows.size();
            String[] h = new String[n], p = new String[n], d = new String[n], l = new String[n];
            int[] fr = new int[n];
            for (int i = 0; i < n; i++) {
                String[] f = rows.get(i);
                h[i] = f[0]; p[i] = f[1]; d[i] = f[2]; l[i] = f[2].toLowerCase(Locale.ROOT);
                try { fr[i] = Integer.parseInt(f[3]); } catch (NumberFormatException e) { fr[i] = 0; }
            }
            H = h; P = p; D = d; L = l; F = fr;
            ready.countDown();
        }, "dict").start();
    }

    static boolean await() {
        try { ready.await(); } catch (InterruptedException e) { return false; }
        return H != null && H.length > 0;
    }

    static boolean isChinese(String s) { return HAN.matcher(s).find(); }

    static String clean(String q) {
        q = q.toLowerCase(Locale.ROOT).trim().replaceAll("[?.!,\"]+$", "").replaceAll("^[?.!,\"]+", "");
        for (int k = 0; k < 3; k++) q = FILL.matcher(q).replaceFirst("");
        q = q.replaceAll("\\s+in (chinese|mandarin)$", "");
        q = q.replaceAll("^(a|an|the|to) ", "");
        return q.trim();
    }

    /** Best matches, most likely first. Blocks until the dictionary has loaded. */
    static List<Hit> search(String query, int max) {
        List<Hit> out = new ArrayList<>();
        if (!await() || query == null) return out;
        String q = query.trim();
        if (q.isEmpty()) return out;
        if (isChinese(q)) return chinese(q.replaceAll("[^\\u3400-\\u9FFF\\uF900-\\uFAFF]", ""), max);
        q = clean(q);
        if (q.isEmpty()) return out;
        out = english(q, max);
        if (out.isEmpty() && q.contains(" ")) {
            // A phrase or sentence: look up its words one at a time.
            for (String w : q.split("\\s+")) {
                if (w.length() < 3 || STOP.contains(" " + w + " ")) continue;
                List<Hit> one = english(w.replaceAll("'s$", ""), 1);
                if (!one.isEmpty()) out.add(one.get(0));
                if (out.size() >= max) break;
            }
        }
        return out;
    }

    private static final String STOP = " the and for with you your are was were this that what how say can could would please does did have has not but about from into just very really chinese mandarin ";

    private static List<Hit> english(String q, int max) {
        List<Hit> res = new ArrayList<>();
        Pattern word = Pattern.compile("(?<![a-z])" + Pattern.quote(q) + "(?![a-z])");
        for (int i = 0; i < L.length; i++) {
            if (!L[i].contains(q)) continue;
            double best = 0;
            String[] senses = L[i].split(" / |; ");
            for (int k = 0; k < senses.length; k++) {
                String s = senses[k].replaceAll("\\([^)]*\\)", "").trim().replaceAll("^(to|a|an|the) ", "");
                if (s.isEmpty()) continue;
                double sc;
                if (s.equals(q)) sc = 100 - k * 3;
                else if (s.startsWith(q + " ") && s.length() < q.length() + 14) sc = 60 - k * 2;
                else if (word.matcher(s).find()) sc = 40 - Math.min(20, s.length() / 4) - k * 2;
                else continue;
                best = Math.max(best, sc);
            }
            if (best <= 0) continue;
            String first = D[i].split(" / ")[0];
            if (BAD.matcher(first).find()) best -= 35;
            best += Math.min(25, Math.log10(F[i] + 1) * 5);
            res.add(new Hit(H[i], P[i], D[i], best));
        }
        Collections.sort(res, (a, b) -> Double.compare(b.score, a.score));
        return dedupe(res, max);
    }

    private static List<Hit> chinese(String q, int max) {
        List<Hit> res = new ArrayList<>();
        if (q.isEmpty()) return res;
        for (int i = 0; i < H.length && res.size() < max; i++) if (H[i].equals(q)) res.add(new Hit(H[i], P[i], D[i], 100));
        if (!res.isEmpty()) return res;
        // Not one word: split it into the longest words the dictionary knows.
        int pos = 0;
        while (pos < q.length() && res.size() < max) {
            Hit found = null;
            for (int len = Math.min(6, q.length() - pos); len >= 1 && found == null; len--) {
                String part = q.substring(pos, pos + len);
                for (int i = 0; i < H.length; i++) if (H[i].equals(part)) { found = new Hit(H[i], P[i], D[i], 50); break; }
                if (found != null) pos += len;
            }
            if (found == null) pos++;
            else res.add(found);
        }
        return res;
    }

    private static List<Hit> dedupe(List<Hit> in, int max) {
        List<Hit> out = new ArrayList<>();
        for (Hit h : in) {
            boolean dup = false;
            for (Hit o : out) if (o.h.equals(h.h)) { dup = true; break; }
            if (!dup) out.add(h);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** Pinyin and meaning for a word, if the dictionary has it (used to fill in synced words). */
    static Hit lookup(String hanzi) {
        if (!await()) return null;
        for (int i = 0; i < H.length; i++) if (H[i].equals(hanzi)) return new Hit(H[i], P[i], D[i], 100);
        return null;
    }

    static int tone(String syl) {
        String s = java.text.Normalizer.normalize(syl, java.text.Normalizer.Form.NFC);
        if (s.matches(".*[āēīōūǖĀĒĪŌŪǕ].*")) return 1;
        if (s.matches(".*[áéíóúǘÁÉÍÓÚǗ].*")) return 2;
        if (s.matches(".*[ǎěǐǒǔǚǍĚǏǑǓǙ].*")) return 3;
        if (s.matches(".*[àèìòùǜÀÈÌÒÙǛ].*")) return 4;
        Matcher m = Pattern.compile("([1-5])$").matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 5;
    }
}
