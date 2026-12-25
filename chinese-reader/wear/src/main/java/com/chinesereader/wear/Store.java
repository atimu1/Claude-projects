package com.chinesereader.wear;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Everything the watch app keeps: word list, Gemini key, reminder and look settings. */
final class Store {
    static final class Word {
        String w, p, e;
        boolean known;

        Word(String w, String p, String e) { this.w = w; this.p = p == null ? "" : p; this.e = e == null ? "" : e; }

        JSONObject json() {
            JSONObject o = new JSONObject();
            try { o.put("w", w).put("p", p).put("e", e).put("k", known); } catch (Exception ignored) { }
            return o;
        }
    }

    private final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("cr", Context.MODE_PRIVATE); }

    // ----- words -----
    List<Word> words() {
        List<Word> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("words", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Word w = new Word(o.optString("w"), o.optString("p"), o.optString("e"));
                w.known = o.optBoolean("k");
                if (!w.w.isEmpty()) out.add(w);
            }
        } catch (Exception ignored) { }
        return out;
    }

    void saveWords(List<Word> list) {
        JSONArray a = new JSONArray();
        for (Word w : list) a.put(w.json());
        p.edit().putString("words", a.toString()).apply();
    }

    /** Words still being learned (not marked known). */
    List<Word> learning() {
        List<Word> out = new ArrayList<>();
        for (Word w : words()) if (!w.known) out.add(w);
        return out;
    }

    /** Adds a word if it isn't there yet. Returns true if it was new. */
    boolean addWord(String w, String py, String en) {
        List<Word> list = words();
        for (Word x : list) if (x.w.equals(w)) { x.known = false; saveWords(list); return false; }
        list.add(new Word(w, py, en));
        saveWords(list);
        return true;
    }

    void setKnown(String w, boolean known) {
        List<Word> list = words();
        for (Word x : list) if (x.w.equals(w)) x.known = known;
        saveWords(list);
    }

    /** The word shown on the main screen and the tile. */
    Word current() {
        List<Word> l = learning();
        if (l.isEmpty()) return null;
        return l.get(Math.floorMod(idx(), l.size()));
    }

    int idx() { return p.getInt("idx", 0); }
    void setIdx(int i) { p.edit().putInt("idx", i).apply(); }
    void step(int d) {
        int n = Math.max(1, learning().size());
        setIdx(Math.floorMod(idx() + d, n));
    }

    // ----- Gemini -----
    String key() { return p.getString("key", ""); }
    String model() { return p.getString("model", "gemini-3.6-flash"); }
    void setKey(String k) { p.edit().putString("key", k == null ? "" : k.trim()).apply(); }
    void setModel(String m) { if (m != null && !m.trim().isEmpty()) p.edit().putString("model", m.trim()).apply(); }

    // ----- settings -----
    int i(String k, int d) { return p.getInt(k, d); }
    boolean b(String k, boolean d) { return p.getBoolean(k, d); }
    void put(String k, int v) { p.edit().putInt(k, v).apply(); }
    void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }

    boolean remindersOn() { return b("rem", true); }
    int intervalMin() { return i("every", 10); }
    int quietFrom() { return i("qfrom", 22); }
    int quietTo() { return i("qto", 8); }
    boolean wakeScreen() { return b("wake", true); }
    boolean listenOnOpen() { return b("autolisten", true); }
    int level() { return i("level", 3); }
    int accent() { return i("accent", 0xFF9A96FF); }
    /** Card background: 0 = see-through, 100 = solid. */
    int cardOpacity() { return i("cardop", 70); }
    /** Text size in percent (80..140). */
    int textSize() { return i("size", 100); }
    /** Speaking speed in percent (50..120). */
    int speed() { return i("speed", 85); }
}
