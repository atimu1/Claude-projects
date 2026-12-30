package com.tuesdaysaver.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/** What was saved each week, what's coming, and how the last run went. Stays on the phone. */
final class Store {
    private static final int WEEKS = 12;
    private final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("store", Context.MODE_PRIVATE); }

    static LocalDate week() { return Rules.tuesday(System.currentTimeMillis()); }

    private static JSONArray write(Collection<Perk> l) {
        JSONArray a = new JSONArray();
        try {
            for (Perk k : l) a.put(new JSONObject().put("n", k.name).put("d", k.detail).put("e", k.ends).put("s", k.state));
        } catch (JSONException ignored) { }
        return a;
    }

    private static List<Perk> read(String s) {
        List<Perk> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Perk(o.optString("n"), o.optString("d"), o.optString("e"), o.optString("s")));
            }
        } catch (JSONException ignored) { }
        return out;
    }

    List<Perk> perks(LocalDate tuesday) { return read(p.getString("w:" + tuesday, "[]")); }

    static int count(List<Perk> l, String state) {
        int n = 0;
        for (Perk k : l) if (state.equals(k.state)) n++;
        return n;
    }

    /** Weeks with something in them, newest first. */
    List<LocalDate> weeks() {
        TreeSet<LocalDate> t = new TreeSet<>();
        for (String k : p.getAll().keySet()) if (k.startsWith("w:")) t.add(LocalDate.parse(k.substring(2)));
        return new ArrayList<>(t.descendingSet());
    }

    /** Adds a run's results to that Tuesday; a perk once seen as saved stays saved. */
    void finish(LocalDate tuesday, Brain b) {
        List<Perk> all = perks(tuesday);
        for (Perk o : all) if (o.detail.isEmpty()) {   // from before cards were split into name and offer
            String[] n = Rules.split(o.name);
            o.name = n[0];
            o.detail = n[1];
        }
        for (Perk k : b.perks.values()) {
            Perk old = null;
            for (Perk o : all) if (o.name.equals(k.name) && o.detail.equals(k.detail)) old = o;
            if (old == null) all.add(k);
            else {
                if (!Perk.SAVED.equals(old.state)) old.state = k.state;
                if (old.ends.isEmpty()) old.ends = k.ends;
            }
        }
        SharedPreferences.Editor e = p.edit();
        if (!all.isEmpty()) e.putString("w:" + tuesday, write(all).toString());
        if (!b.soon.isEmpty()) e.putString("soon", write(b.soon.values()).toString()).putString("soonWeek", tuesday.toString());
        e.putLong("ran", System.currentTimeMillis()).putString("problem", b.problem).putString("log", b.log.toString());
        if (b.problem.isEmpty()) e.putString("done", tuesday.toString());
        else e.putInt("tries:" + tuesday, tries(tuesday) + 1).putLong("snooze", System.currentTimeMillis() + 45 * 60000);
        e.apply();
        List<LocalDate> w = weeks();
        for (int i = WEEKS; i < w.size(); i++) p.edit().remove("w:" + w.get(i)).remove("tries:" + w.get(i)).apply();
    }

    List<Perk> soon() { return week().toString().equals(p.getString("soonWeek", "")) ? read(p.getString("soon", "[]")) : new ArrayList<>(); }

    boolean done(LocalDate t) { return t.toString().equals(p.getString("done", "")); }
    int tries(LocalDate t) { return p.getInt("tries:" + t, 0); }
    long ran() { return p.getLong("ran", 0); }
    String problem() { return p.getString("problem", ""); }
    String log() { return p.getString("log", ""); }
    long snooze() { return p.getLong("snooze", 0); }
    void snooze(long until) { p.edit().putLong("snooze", until).apply(); }

    /** Headlines: name = title, detail = link. */
    List<Perk> news() { return read(p.getString("news", "[]")); }
    long newsAt() { return p.getLong("newsAt", 0); }
    void newsTried() { p.edit().putLong("newsAt", System.currentTimeMillis()).apply(); }
    void news(List<Perk> l) { p.edit().putString("news", write(l).toString()).apply(); }

    boolean auto() { return p.getBoolean("auto", true); }
    void auto(boolean v) { p.edit().putBoolean("auto", v).apply(); }
    boolean wake() { return p.getBoolean("wake", false); }
    void wake(boolean v) { p.edit().putBoolean("wake", v).apply(); }
    /** 5 to 22, New York time. */
    int hour() { return p.getInt("hour", 9); }
    void hour(int h) { p.edit().putInt("hour", h).apply(); }
}
