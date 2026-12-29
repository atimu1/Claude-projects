package com.fanswitch.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** What the app knows about the fans, and the one place that switches them. */
final class Fans {
    /** After this long, "Turning on…" has clearly failed. */
    private static final long GIVE_UP = 60000;
    static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    private Fans() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("sensi", Context.MODE_PRIVATE); }

    // ---- sign-in

    static boolean signedIn(Context c) { return !prefs(c).getString("refresh", "").isEmpty(); }

    static void signIn(Context c, String key) {
        prefs(c).edit().clear().putString("refresh", key).commit();
        changed(c);
    }

    static void signOut(Context c) {
        prefs(c).edit().clear().commit();
        changed(c);
    }

    private static Sensi.Keys keys(Context c) {
        SharedPreferences p = prefs(c);
        return new Sensi.Keys() {
            private String mine = p.getString("refresh", "");
            @Override public String refresh() { return p.getString("refresh", ""); }
            @Override public String access() { return p.getString("access", ""); }
            @Override public long expires() { return p.getLong("expires", 0); }
            @Override public void save(String r, String a, long e) {
                if (!refresh().equals(mine)) return;   // signed out or in again meanwhile
                mine = r;
                p.edit().putString("refresh", r).putString("access", a).putLong("expires", e).commit();
            }
        };
    }

    // ---- what's known

    static synchronized List<Sensi.Fan> list(Context c) {
        List<Sensi.Fan> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("fans", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Sensi.Fan.from(a.getJSONObject(i)));
        } catch (JSONException ignored) { }
        out.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
        return out;
    }

    /** null = nothing going on, otherwise what it's being switched to. */
    static Boolean pending(Context c, String id) {
        SharedPreferences p = prefs(c);
        long age = System.currentTimeMillis() - p.getLong("at_" + id, 0);
        return age >= 0 && age < GIVE_UP ? (Boolean) p.getBoolean("want_" + id, false) : null;
    }

    static String error(Context c, String id) { return prefs(c).getString("err_" + id, ""); }
    /** What went wrong with the last check as a whole, or "". */
    static String problem(Context c) { return prefs(c).getString("problem", ""); }
    static long checked(Context c) { return prefs(c).getLong("checked", 0); }

    static String note(Context c, Sensi.Fan f) {
        Boolean w = pending(c, f.id);
        if (w != null) return w ? "Turning on…" : "Turning off…";
        String e = error(c, f.id);
        if (!e.isEmpty()) return e;
        if (!f.known) return "No status yet";
        if (!f.online) return "Offline";
        String s = f.on ? "Fan on" : f.circulate ? "Circulating now and then" : "Off (auto)";
        if (!f.doing.isEmpty()) s += " · " + f.doing;
        else if (!f.on && f.running) s += " · running now";
        if (!Double.isNaN(f.temp)) s += " · " + Math.round(f.temp) + "°";
        return s;
    }

    // ---- switching

    /** Shows "Turning on…" right away. Returns the ones that weren't already being switched. */
    static synchronized List<String> mark(Context c, Collection<String> ids, boolean on) {
        List<String> out = new ArrayList<>();
        SharedPreferences.Editor e = prefs(c).edit();
        for (String id : ids) {
            if (pending(c, id) != null) continue;
            out.add(id);
            e.putBoolean("want_" + id, on).putLong("at_" + id, System.currentTimeMillis()).remove("err_" + id);
        }
        e.commit();
        if (!out.isEmpty()) changed(c);
        return out;
    }

    /** Blocking: switches the marked fans (none = only read) and saves what Sensi says. Returns "" or the problem. */
    static String run(Context c, Collection<String> ids, boolean on) {
        Map<String, Boolean> want = new LinkedHashMap<>();
        for (String id : ids) want.put(id, on);
        String who = prefs(c).getString("refresh", "");
        if (who.isEmpty()) return "Sign in first";
        String problem = "";
        Sensi.Result r = null;
        try {
            r = Sensi.talk(keys(c), want, new Look(c).flag("stop_circulate", true));
        } catch (Sensi.SignedOut e) {
            problem = e.getMessage();
        } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.SocketTimeoutException e) {
            problem = "Couldn't reach Sensi. Check your internet.";
        } catch (IOException | RuntimeException e) {
            problem = e.getMessage() == null ? "Couldn't reach Sensi" : e.getMessage();
        }
        String first = save(c, ids, r, problem);
        changed(c);
        return first;
    }

    private static synchronized String save(Context c, Collection<String> ids, Sensi.Result r, String problem) {
        SharedPreferences p = prefs(c);
        if (!signedIn(c)) return "";
        SharedPreferences.Editor e = p.edit().putString("problem", problem);
        String first = problem;
        if (r != null) {
            Map<String, Sensi.Fan> had = new LinkedHashMap<>();
            for (Sensi.Fan f : list(c)) had.put(f.id, f);
            JSONArray a = new JSONArray();
            for (Sensi.Fan f : r.fans.values()) {
                // Keep what we knew if this visit ended before its state came. Another tap may own it too.
                Sensi.Fan old = had.get(f.id);
                boolean others = pending(c, f.id) != null && !ids.contains(f.id);
                try { a.put((old != null && (!f.known || others) ? old : f).json()); } catch (JSONException ignored) { }
                if (!others && !ids.contains(f.id) && f.known && f.online) e.remove("err_" + f.id);
            }
            e.putString("fans", a.toString()).putLong("checked", System.currentTimeMillis());
        }
        for (String id : ids) {
            e.remove("at_" + id).remove("want_" + id);
            String err = r == null ? "Didn't switch" : r.errors.get(id);
            if (err == null) e.remove("err_" + id);
            else { e.putString("err_" + id, r == null ? err : "Didn't switch · " + err); if (first.isEmpty()) first = err; }
        }
        e.commit();
        return first;
    }

    /** A tap that never got to run. */
    static synchronized void giveUp(Context c, Collection<String> ids) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String id : ids) e.remove("at_" + id).remove("want_" + id).putString("err_" + id, "Didn't switch · tap again");
        e.commit();
        changed(c);
    }

    static void changed(Context c) {
        FanWidget.redraw(c);
        for (Runnable r : listeners) r.run();
    }

    static List<String> one(String id) { return Collections.singletonList(id); }
}
