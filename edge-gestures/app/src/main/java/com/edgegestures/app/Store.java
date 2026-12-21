package com.edgegestures.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** All saved settings. The gesture service listens for changes and redraws right away. */
final class Store {
    static final String PREFS = "edge";
    static final String K_ZONES = "zones";

    final SharedPreferences p;
    private final Context ctx;

    Store(Context c) {
        ctx = c.getApplicationContext();
        p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    List<Zone> zones() {
        String s = p.getString(K_ZONES, null);
        if (s == null) return defaults();
        List<Zone> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) out.add(Zone.fromJson(a.getJSONObject(i)));
        } catch (JSONException e) {
            return defaults();
        }
        return out;
    }

    void saveZones(List<Zone> zones) {
        JSONArray a = new JSONArray();
        try {
            for (Zone z : zones) a.put(z.toJson());
        } catch (JSONException ignored) { }
        p.edit().putString(K_ZONES, a.toString()).apply();
    }

    /** A starting layout like the one he described: back strips above the keyboard, launch strips on the rest of the edges. */
    static List<Zone> defaults() {
        List<Zone> list = new ArrayList<>();

        Zone l = new Zone();
        l.name = "Left edge";
        l.side = Zone.LEFT; l.top = 12; l.bottom = 88; l.widthDp = 16;
        l.kb = Zone.KB_HIDE; l.color = 0xFF4FB3A9; l.opacity = 20;
        l.actions[Zone.IN] = "back";
        l.actions[Zone.DOWN] = "notifications";
        l.actions[Zone.UP] = "recents";
        list.add(l);

        Zone r = new Zone();
        r.name = "Right edge";
        r.side = Zone.RIGHT; r.top = 12; r.bottom = 88; r.widthDp = 16;
        r.kb = Zone.KB_HIDE; r.color = 0xFFE4572E; r.opacity = 20;
        r.actions[Zone.IN] = "back";
        r.actions[Zone.DOWN] = "quick_settings";
        r.actions[Zone.UP] = "recents";
        list.add(r);

        Zone lk = new Zone();
        lk.name = "Left, above keyboard";
        lk.side = Zone.LEFT; lk.top = 40; lk.bottom = 52; lk.widthDp = 22;
        lk.kb = Zone.KB_ONLY; lk.color = 0xFFF2B705; lk.opacity = 30;
        lk.actions[Zone.IN] = "back";
        list.add(lk);

        Zone rk = new Zone();
        rk.name = "Right, above keyboard";
        rk.side = Zone.RIGHT; rk.top = 40; rk.bottom = 52; rk.widthDp = 22;
        rk.kb = Zone.KB_ONLY; rk.color = 0xFFF2B705; rk.opacity = 30;
        rk.actions[Zone.IN] = "back";
        list.add(rk);
        return list;
    }

    boolean paused() { return p.getBoolean("paused", false); }

    void setPaused(boolean v) {
        p.edit().putBoolean("paused", v).apply();
        ToggleWidget.refresh(ctx);
        GestureTile.refresh(ctx);
    }

    /** How far a finger must travel to count as a swipe. */
    int swipeDp() { return p.getInt("swipe_dp", 28); }
    /** How long to stay still after a swipe for the "& hold" version. */
    int holdMs() { return p.getInt("hold_ms", 450); }
    boolean vibrate() { return p.getBoolean("vibrate", true); }
    boolean highlight() { return p.getBoolean("highlight", true); }
    boolean offInLandscape() { return p.getBoolean("off_landscape", false); }

    Set<String> excluded() { return new HashSet<>(p.getStringSet("excluded", new HashSet<>())); }

    void setInt(String k, int v) { p.edit().putInt(k, v).apply(); }
    void setBool(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    void setExcluded(Set<String> s) { p.edit().putStringSet("excluded", new HashSet<>(s)).apply(); }

    // App look (separate from the strips' own colors).
    static final int[] APP_BG = {0xFF15191E, 0xFF000000, 0xFF1F2933, 0xFF0B3D2E,
            0xFF2D1B4E, 0xFF1E3A5F, 0xFFF5F1E8, 0xFFFFFFFF};
    static final int[] ACCENT = {0xFF4FB3A9, 0xFFE4572E, 0xFFF2B705, 0xFF1E6FD9,
            0xFFD81B60, 0xFF8E44AD, 0xFF00E676, 0xFFFF6B00};
    static final int[] ZONE = {0xFF4FB3A9, 0xFFE4572E, 0xFFF2B705, 0xFF1E6FD9,
            0xFFD81B60, 0xFF8E44AD, 0xFF00E676, 0xFFFF6B00,
            0xFFFFFFFF, 0xFF9AA5B1, 0xFF000000, 0xFF00C2C7,
            0xFFFF2D95, 0xFF7B2FF7, 0xFFFFD400, 0xFFFF1744};

    int appBg() { return p.getInt("app_bg", APP_BG[0]); }
    int accent() { return p.getInt("accent", ACCENT[0]); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }

    int appBgWithAlpha() {
        int a = Math.round(appOpacity() * 255 / 100f);
        return (a << 24) | (appBg() & 0x00FFFFFF);
    }
}
