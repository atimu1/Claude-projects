package com.blackhole.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Ideas and notes, in named sections. Kept only on the phone, apart from the to-do list. */
final class Notes {
    static final class Note {
        String id, text;
        boolean done;
    }

    static final class Section {
        String id, name;
        final List<Note> notes = new ArrayList<>();
    }

    private static int seq;

    private Notes() { }

    private static String id() { return Long.toString(System.currentTimeMillis(), 36) + "_" + (seq++); }

    static Note note(String text) {
        Note n = new Note();
        n.id = id();
        n.text = text;
        return n;
    }

    static Section section(String name) {
        Section s = new Section();
        s.id = id();
        s.name = name;
        return s;
    }

    static List<Section> all(Context c) {
        SharedPreferences p = c.getSharedPreferences("notes", Context.MODE_PRIVATE);
        List<Section> out = new ArrayList<>();
        String raw = p.getString("all", null);
        if (raw == null) {   // the first time
            Section s = section("Ideas");
            s.notes.add(note("Location-based reminders: items jump up in priority, or move up in the lists, based on where I am."));
            out.add(s);
            save(c, out);
            return out;
        }
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Section s = new Section();
                s.id = o.getString("id");
                s.name = o.getString("name");
                JSONArray l = o.getJSONArray("notes");
                for (int k = 0; k < l.length(); k++) {
                    JSONObject q = l.getJSONObject(k);
                    Note n = new Note();
                    n.id = q.getString("id");
                    n.text = q.getString("x");
                    n.done = q.optBoolean("d");
                    s.notes.add(n);
                }
                out.add(s);
            }
        } catch (org.json.JSONException ignored) { }
        return out;
    }

    private static void save(Context c, List<Section> all) {
        try {
            JSONArray a = new JSONArray();
            for (Section s : all) {
                JSONArray l = new JSONArray();
                for (Note n : s.notes) l.put(new JSONObject().put("id", n.id).put("x", n.text).put("d", n.done));
                a.put(new JSONObject().put("id", s.id).put("name", s.name).put("notes", l));
            }
            c.getSharedPreferences("notes", Context.MODE_PRIVATE).edit().putString("all", a.toString()).commit();
        } catch (org.json.JSONException ignored) { }
    }

    static void change(Context c, Consumer<List<Section>> how) {
        List<Section> l = all(c);
        how.accept(l);
        save(c, l);
    }

    /** Changes one section, if it's still there. */
    static void in(Context c, String section, Consumer<Section> how) {
        change(c, l -> { for (Section s : l) if (s.id.equals(section)) how.accept(s); });
    }
}
