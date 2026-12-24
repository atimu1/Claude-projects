package com.edgegestures.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One edge panel: a column of widgets, a grid of apps, or a note. */
final class Panel {
    static final int WIDGETS = 0, APPS = 1, NOTES = 2, TODO = 3;
    static final String[] TYPE_LABELS = {"Widgets", "Apps", "Notes", "To-do list"};
    /** Which edge it slides in from. FOLLOW = the edge you swiped from. */
    static final int FOLLOW = -1;

    String id = Zone.newId();
    String name = "Panel";
    int type = WIDGETS;
    int widthDp = 300;
    /** Width as % of the screen. */
    int widthPct = 80;
    /** Show the panel's name at the top. */
    boolean showTitle = true;
    /** Up/down position: % of the screen height away from centered (negative = higher). */
    int offsetPct = 0;
    /** App icon corners, % of the icon size (0 = square, 50 = circle); -1 = each app's own shape. */
    int iconRadius = -1;
    int heightPct = 85;
    int side = FOLLOW;
    int color = 0xFF202326;
    /** 0 = fully see-through, 100 = solid. */
    int opacity = 90;

    /** Widgets, top to bottom: {appWidgetId, heightDp}. */
    final List<int[]> widgets = new ArrayList<>();

    final List<String> apps = new ArrayList<>();
    int columns = 4;
    /** Empty rows kept at the end of an apps panel, for room to add more. */
    int extraRows = 1;
    int iconDp = 48;
    boolean appNames = true;
    /** Show every app on the phone, A to Z, instead of a picked list. */
    boolean allApps;

    String notes = "";

    /** To-do items: {text, "1" if done}. */
    final List<String[]> todos = new ArrayList<>();

    /** A text file (usually in Google Drive) this panel's notes / to-dos are copied to, and what was last written there. */
    String cloudUri = "";
    String cloudLast = "";

    static Panel allAppsPanel() {
        Panel p = new Panel();
        p.type = APPS;
        p.name = "All apps";
        p.allApps = true;
        p.columns = 5;
        p.iconDp = 46;
        p.appNames = false;
        p.widthDp = 340;
        p.widthPct = 80;
        p.showTitle = false;
        p.heightPct = 88;
        return p;
    }

    /** Apps-panel widget entries look like "w:<appWidgetId>:<columns wide>:<height dp>". */
    static boolean isWidget(String e) { return e != null && e.startsWith("w:"); }

    static int[] widgetParts(String e) {
        String[] s = e.split(":");
        try {
            return new int[]{Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3])};
        } catch (RuntimeException ex) {
            return new int[]{-1, 4, 180};
        }
    }

    static String widgetEntry(int id, int span, int hDp) { return "w:" + id + ":" + span + ":" + hDp; }

    int colorWithAlpha() {
        int a = Math.round(opacity * 255 / 100f);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("type", type);
        o.put("w", widthDp);
        o.put("wp", widthPct);
        o.put("title", showTitle);
        o.put("off", offsetPct);
        o.put("irad", iconRadius);
        o.put("h", heightPct);
        o.put("side", side);
        o.put("color", color);
        o.put("opacity", opacity);
        JSONArray w = new JSONArray();
        for (int[] x : widgets) w.put(new JSONArray().put(x[0]).put(x[1]));
        o.put("widgets", w);
        o.put("apps", new JSONArray(apps));
        o.put("cols", columns);
        o.put("xrows", extraRows);
        o.put("icon", iconDp);
        o.put("names", appNames);
        o.put("all", allApps);
        o.put("notes", notes);
        JSONArray td = new JSONArray();
        for (String[] t : todos) td.put(new JSONArray().put(t[0]).put(t[1]));
        o.put("todos", td);
        o.put("cloud", cloudUri);
        o.put("cloudLast", cloudLast);
        return o;
    }

    static Panel fromJson(JSONObject o) {
        Panel p = new Panel();
        p.id = o.optString("id", p.id);
        p.name = o.optString("name", "Panel");
        p.type = o.optInt("type", WIDGETS);
        p.widthDp = o.optInt("w", 300);
        p.widthPct = o.optInt("wp", 80);
        p.offsetPct = o.optInt("off", 0);
        p.iconRadius = o.optInt("irad", -1);
        p.heightPct = o.optInt("h", 85);
        p.side = o.optInt("side", FOLLOW);
        p.color = o.optInt("color", 0xFF202326);
        p.opacity = o.optInt("opacity", 90);
        JSONArray w = o.optJSONArray("widgets");
        if (w != null) for (int i = 0; i < w.length(); i++) {
            JSONArray x = w.optJSONArray(i);
            if (x != null) p.widgets.add(new int[]{x.optInt(0), x.optInt(1, 180)});
        }
        JSONArray a = o.optJSONArray("apps");
        if (a != null) for (int i = 0; i < a.length(); i++) p.apps.add(a.optString(i));
        p.columns = o.optInt("cols", 4);
        p.extraRows = o.optInt("xrows", 1);
        p.iconDp = o.optInt("icon", 48);
        p.appNames = o.optBoolean("names", true);
        p.allApps = o.optBoolean("all", false);
        p.showTitle = o.optBoolean("title", !p.allApps);
        p.notes = o.optString("notes", "");
        JSONArray td = o.optJSONArray("todos");
        if (td != null) for (int i = 0; i < td.length(); i++) {
            JSONArray t = td.optJSONArray(i);
            if (t != null) p.todos.add(new String[]{t.optString(0, ""), t.optString(1, "0")});
        }
        p.cloudUri = o.optString("cloud", "");
        p.cloudLast = o.optString("cloudLast", "");
        return p;
    }
}
