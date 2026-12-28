package com.edgegestures.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One strip along the left or right edge of the screen, with its gestures and look. */
final class Zone {
    static final int LEFT = 0, RIGHT = 1;

    // What the strip does while the keyboard is open.
    static final int KB_ALWAYS = 0;   // stays where it is
    static final int KB_HIDE = 1;     // goes away while the keyboard is open
    static final int KB_ONLY = 2;     // only there while the keyboard is open, sitting right above it
    static final int KB_MOVE = 3;     // always there, and jumps up above the keyboard while it is open
    static final String[] KB_LABELS = {
            "Stay put", "Hide", "Only show, above it", "Move above it"};

    // Swipe directions. The "& hold" version of a direction is at index + DIRS.
    static final int OUT = 0, UP = 1, DOWN = 2, DIAG_UP = 3, DIAG_DOWN = 4, DIRS = 5;
    static final String[] DIR_LABELS = {
            "Out", "Up", "Down", "Diagonal up", "Diagonal down"};

    /** Stable id, so animation rules keep pointing at the right bar after renames and reorders. */
    String id = newId();
    /** True when the id was just made up while loading (so the store saves it). */
    transient boolean freshId;
    String name = "Zone";
    int side = LEFT;
    /** Top and bottom of the strip, as % of the screen height (0 = top). */
    int top = 20, bottom = 60;
    /** How far in from the edge the strip reaches, in dp. */
    int widthDp = 18;
    int kb = KB_ALWAYS;
    int color = 0xFF4FB3A9;
    /** 0 = invisible, 100 = solid. */
    int opacity = 25;
    /** Off = the strip is gone until switched back on; its settings are kept. */
    boolean enabled = true;
    /** This bar's own hold time in ms (0 = the universal one). */
    int holdMs = 0;
    /** Set on a bar that was changed by itself while a universal setting was on: it keeps its own. */
    boolean ownWidth, ownHold, ownColor, ownOpacity;
    /** Action codes per gesture slot ("" = nothing; see Actions). */
    final String[] actions = {"", "", "", "", "", "", "", "", "", ""};

    static String newId() {
        return Long.toString(System.nanoTime() ^ (long) (Math.random() * Long.MAX_VALUE), 36);
    }

    static String slotLabel(int slot) {
        return slot < DIRS ? DIR_LABELS[slot] : DIR_LABELS[slot - DIRS] + " & hold";
    }

    boolean has(int dir) {
        return !actions[dir].isEmpty() || !actions[dir + DIRS].isEmpty();
    }

    int count(int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (!actions[i].isEmpty()) n++;
        return n;
    }

    int colorWithAlpha(int extra) {
        int a = Math.min(255, Math.round(opacity * 255 / 100f) + extra);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    boolean hasAnyAction() {
        for (String a : actions) if (a != null && !a.isEmpty()) return true;
        return false;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("side", side);
        o.put("top", top);
        o.put("bottom", bottom);
        o.put("width", widthDp);
        o.put("kb", kb);
        o.put("color", color);
        o.put("opacity", opacity);
        o.put("enabled", enabled);
        o.put("hold", holdMs);
        o.put("ownW", ownWidth); o.put("ownH", ownHold); o.put("ownC", ownColor); o.put("ownO", ownOpacity);
        JSONArray a = new JSONArray();
        for (String s : actions) a.put(s == null ? "" : s);
        o.put("acts", a);
        return o;
    }

    static Zone fromJson(JSONObject o) {
        Zone z = new Zone();
        String id = o.optString("id", "");
        if (id.isEmpty()) z.freshId = true;
        else z.id = id;
        z.name = o.optString("name", "Zone");
        z.side = o.optInt("side", LEFT);
        z.top = o.optInt("top", 20);
        z.bottom = o.optInt("bottom", 60);
        z.widthDp = o.optInt("width", 18);
        z.kb = o.optInt("kb", KB_ALWAYS);
        z.color = o.optInt("color", 0xFF4FB3A9);
        z.opacity = o.optInt("opacity", 25);
        z.enabled = o.optBoolean("enabled", true);
        z.holdMs = o.optInt("hold", 0);
        z.ownWidth = o.optBoolean("ownW", false); z.ownHold = o.optBoolean("ownH", false);
        z.ownColor = o.optBoolean("ownC", false); z.ownOpacity = o.optBoolean("ownO", false);
        JSONArray a = o.optJSONArray("acts");
        if (a != null) {
            for (int i = 0; i < z.actions.length && i < a.length(); i++) z.actions[i] = a.optString(i, "");
        } else {
            // Older saves: in, up, down, in-hold, up-hold, down-hold.
            JSONArray old = o.optJSONArray("actions");
            int[] map = {OUT, UP, DOWN, OUT + DIRS, UP + DIRS, DOWN + DIRS};
            if (old != null) for (int i = 0; i < map.length && i < old.length(); i++) {
                z.actions[map[i]] = old.optString(i, "");
            }
        }
        return z;
    }

    Zone copy() {
        try {
            return fromJson(toJson());
        } catch (JSONException e) {
            return new Zone();
        }
    }
}
