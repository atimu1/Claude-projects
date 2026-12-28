package com.blackhole.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The list itself. Kept only on the phone. */
final class Tasks {
    static final String FILE = "tasks", KEY = "list";
    static final String[] NAMES = {"Urgent", "Today", "Soon", "Later"};
    static final int[] COLORS = {0xFFE53935, 0xFFF59E0B, 0xFF2F80ED, 0xFF8A8FA3};

    static final class Task {
        String id, text;
        int p;            // 0 = most urgent … 3
        long at, done;    // done = 0 while it's still open
    }

    private static int seq;

    private Tasks() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    static Task make(String text, int p) {
        Task t = new Task();
        t.at = System.currentTimeMillis();
        t.id = Long.toString(t.at, 36) + "_" + (seq++);
        t.text = text;
        t.p = Math.max(0, Math.min(3, p));
        return t;
    }

    static synchronized List<Task> all(Context c) {
        List<Task> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Task t = new Task();
                t.id = o.getString("id");
                t.text = o.getString("x");
                t.p = Math.max(0, Math.min(3, o.optInt("p", 2)));
                t.at = o.optLong("at");
                t.done = o.optLong("d");
                out.add(t);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Open tasks, most urgent first, oldest first within a level. */
    static List<Task> open(Context c) {
        List<Task> l = all(c);
        l.removeIf(t -> t.done > 0);
        l.sort((a, b) -> a.p != b.p ? a.p - b.p : Long.compare(a.at, b.at));
        return l;
    }

    static List<Task> finished(Context c) {
        List<Task> l = all(c);
        l.removeIf(t -> t.done == 0);
        l.sort((a, b) -> Long.compare(b.done, a.done));
        return l;
    }

    private static void save(Context c, List<Task> l) {
        List<Task> old = new ArrayList<>(l);
        old.removeIf(t -> t.done == 0);
        old.sort((a, b) -> Long.compare(b.done, a.done));
        if (old.size() > 100) l.removeAll(old.subList(100, old.size()));   // only finished ones ever drop off
        try {
            JSONArray a = new JSONArray();
            for (Task t : l) {
                a.put(new JSONObject().put("id", t.id).put("x", t.text).put("p", t.p).put("at", t.at).put("d", t.done));
            }
            prefs(c).edit().putString(KEY, a.toString()).commit();
        } catch (Exception ignored) { }
        ListWidget.refresh(c);
    }

    static synchronized void add(Context c, List<Task> more) {
        List<Task> l = all(c);
        l.addAll(more);
        save(c, l);
    }

    interface Edit { void on(Task t); }

    static synchronized void edit(Context c, String id, Edit e) {
        List<Task> l = all(c);
        for (Task t : l) if (t.id.equals(id)) e.on(t);
        save(c, l);
    }

    /** Returns what was removed, so it can be put back. */
    static synchronized Task delete(Context c, String id) {
        List<Task> l = all(c);
        Task gone = null;
        for (Task t : l) if (t.id.equals(id)) gone = t;
        if (gone == null) return null;
        l.remove(gone);
        save(c, l);
        return gone;
    }

    static synchronized void clearDone(Context c) {
        List<Task> l = all(c);
        l.removeIf(t -> t.done > 0);
        save(c, l);
    }

    static void cycle(Context c, String id) { edit(c, id, t -> t.p = (t.p + 1) % 4); }

    static int color(Context c, int p) { return Look.get(c).getInt("lvl" + p, COLORS[p]); }
}
