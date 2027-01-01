package com.edgegestures.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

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

    static final String DEFAULT_NAME = "PyroPhone";

    /** The app's name as you set it in the App tab (the Home Screen label stays as built). */
    static String name(Context c) {
        String n = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("app_name", null);
        return n == null || n.trim().isEmpty() ? DEFAULT_NAME : n.trim();
    }

    String name() { return name(ctx); }

    Store(Context c) {
        ctx = c.getApplicationContext();
        p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    List<Zone> zones() {
        String s = p.getString(K_ZONES, null);
        if (s == null) return defaults();
        List<Zone> out = new ArrayList<>();
        boolean fresh = false;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                Zone z = Zone.fromJson(a.getJSONObject(i));
                fresh |= z.freshId;
                out.add(z);
            }
        } catch (JSONException e) {
            return defaults();
        }
        if (fresh) saveZones(out);   // keep the new ids
        return out;
    }

    void saveZones(List<Zone> zones) {
        JSONArray a = new JSONArray();
        try {
            for (Zone z : zones) a.put(z.toJson());
        } catch (JSONException ignored) { }
        p.edit().putString(K_ZONES, a.toString()).apply();
    }

    /** Starting layout: two bars on each side, one for the upper half and one for the lower half. */
    static List<Zone> defaults() {
        List<Zone> list = new ArrayList<>();
        list.add(bar("Left top", Zone.LEFT, 0, 50, 0xFF4FB3A9, Zone.KB_ALWAYS, "notifications"));
        list.add(bar("Right top", Zone.RIGHT, 0, 50, 0xFFE4572E, Zone.KB_ALWAYS, "quick_settings"));
        // The lower bars jump up above the keyboard while you type, so they never cover keys.
        list.add(bar("Left bottom", Zone.LEFT, 50, 100, 0xFF1E6FD9, Zone.KB_MOVE, ""));
        list.add(bar("Right bottom", Zone.RIGHT, 50, 100, 0xFFF2B705, Zone.KB_MOVE, ""));
        return list;
    }

    private static Zone bar(String name, int side, int top, int bottom, int color, int kb, String down) {
        Zone z = new Zone();
        z.name = name;
        z.side = side;
        z.top = top;
        z.bottom = bottom;
        z.widthDp = 18;
        z.kb = kb;
        z.color = color;
        z.opacity = 22;
        z.actions[Zone.OUT] = "back";
        z.actions[Zone.DOWN] = down;
        return z;
    }

    /** Version 2 switched to the top/bottom-half layout; older layouts are replaced once. */
    /** His apps panel, in his exact order (Dec 23). "pick:" = an icon to choose by hand. */
    static final String[] HIS_APPS_V1 = {
            "pick:Red C",
            "pick:Blue robot chat face",
            "find:InBody|com.inbody.inbody",
            "find:Health|com.hihonor.health|com.huawei.health",
            "find:Fit|com.google.android.apps.fitness",
            "find:Domino's|com.dominospizza",
            "find:Burger King|com.emn8.mobilem8.nativeapp.bk",
            "find:McDonald's|com.mcdonalds.app",
            "pick:Black W on pink",
            "find:eBay|com.ebay.mobile",
            "find:KFC|com.yum.kfc|com.kfc.us",
            "pick:Purple M",
            "find:GitHub|com.github.android",
            "find:Files|com.google.android.apps.nbu.files",
            "find:MacroDroid|com.arlosoft.macrodroid",
            "find:PUBG MOBILE|com.tencent.ig",
            "find:Walmart|com.walmart.android",
            "pick:Heart on fire",
            "pick:Red Chinese-character icon",
            "pick:White angel car",
            "pick:Colorful speech bubbles",
            "pick:Green leaves",
            "find:Drive|com.google.android.apps.docs",
            "find:Car Scanner|com.ovz.carscanner",
            "find:Google Lens|com.google.ar.lens",
            "find:Todaii",
            "find:Temu|com.einnovation.temu",
            "find:Docs|com.google.android.apps.docs.editors.docs",
            "pick:Green T (battery shape)",
            "find:Gmail|com.google.android.gm",
            "pick:Yellow ring",
            "find:Planet Fitness|com.planetfitness",
            "find:Meetup|com.meetup",
            "pick:Red hexagon play button",
            "find:Chrome|com.android.chrome",
            "find:小红书|com.xingin.xhs",
            "find:TikTok|com.zhiliaoapp.musically",
            "find:Facebook|com.facebook.katana",
            "find:Messenger|com.facebook.orca",
            "find:Instagram|com.instagram.android",
            "pick:Blue 音",
            "find:OBD Check",
            "find:CapCut|com.lemon.lvoverseas",
            "find:Maps|com.google.android.apps.maps",
            "find:Waze|com.waze",
            "pick:Green 人-like symbol",
            "pick:Beige flower",
            "find:Amazon Shopping|com.amazon.mShop.android.shopping",
            "find:Indego",
            "find:Messages|com.google.android.apps.messaging",
            "pick:Green P",
            "find:Venmo|com.venmo",
            "find:Discord|com.discord",
            "pick:Phone (green and blue)",
            "pick:Phone (all green)",
            "find:T-Mobile|com.tmobile.pr.mytmobile",
            "find:Airbnb|com.airbnb.android",
            "find:Opera|com.opera.browser",
            "find:Brave|com.brave.browser",
            "pick:Red AB shield (2026)"};

    /** His apps panel, in his exact order, matched against his app drawer (Dec 24). */
    static final String[] HIS_APPS = {
            "find:Costco|com.costco.app.android",
            "find:Langotalk",
            "find:InBody|com.inbody.inbody",
            "find:Samsung Health|com.sec.android.app.shealth",
            "find:Fit|com.google.android.apps.fitness",
            "find:Domino's|com.dominospizza",
            "find:Burger King|com.emn8.mobilem8.nativeapp.bk",
            "find:McDonald's|com.mcdonalds.app",
            "find:Wally",
            "find:eBay|com.ebay.mobile",
            "find:KFC|com.yum.kfc|com.kfc.us",
            "find:Mercari|com.mercariapp.mercari",
            "find:GitHub|com.github.android",
            "find:Files|com.google.android.apps.nbu.files",
            "find:MacroDroid|com.arlosoft.macrodroid",
            "find:PUBG MOBILE|com.tencent.ig",
            "find:Walmart|com.walmart.android",
            "find:Welltory",
            "find:Du Chinese",
            "find:SpotAngels",
            "find:HelloTalk|com.hellotalk",
            "find:Too Good To Go|com.app.tgtg",
            "find:Drive|com.google.android.apps.docs",
            "find:Car Scanner|com.ovz.carscanner",
            "find:Lens|com.google.ar.lens",
            "find:Easy Chinese",
            "find:Temu|com.einnovation.temu",
            "find:Docs|com.google.android.apps.docs.editors.docs",
            "find:Sheets|com.google.android.apps.docs.editors.sheets",
            "find:Gmail|com.google.android.gm",
            "find:Insta360",
            "find:Planet Fitness|com.planetfitness",
            "find:Meetup|com.meetup",
            "find:YT Studio|com.google.android.apps.youtube.creator",
            "find:Chrome|com.android.chrome",
            "find:rednote|com.xingin.xhs",
            "find:TikTok|com.zhiliaoapp.musically",
            "find:Facebook|com.facebook.katana",
            "find:Messenger|com.facebook.orca",
            "find:Instagram|com.instagram.android",
            "find:Pinyin Web",
            "find:Torque|org.prowl.torque",
            "find:CapCut|com.lemon.lvoverseas",
            "find:Maps|com.google.android.apps.maps",
            "find:Waze|com.waze",
            "find:Hanping Popup",
            "find:Gallery|com.hihonor.photos",
            "find:Amazon Shopping|com.amazon.mShop.android.shopping",
            "find:Indego",
            "find:Messages|com.google.android.apps.messaging",
            "find:ParkMobile",
            "find:Venmo|com.venmo",
            "find:Discord|com.discord",
            "find:Voice|com.google.android.apps.googlevoice",
            "find:Phone",
            "find:T-Life|com.tmobile.tlife|com.tmobile.pr.mytmobile",
            "find:Airbnb|com.airbnb.android",
            "find:Opera|com.opera.browser",
            "find:Brave|com.brave.browser",
            "find:FREE ADBLOCKER"};

    /**
     * Turns "find:Label|package|package" into a package name: an installed package from the list
     * first, else an app whose name is exactly (or starts with) Label. Unmatched entries stay as they are.
     */
    static String resolveEntry(Context c, String e) {
        if (e == null || !e.startsWith("find:")) return e;
        String[] parts = e.substring(5).split("\\|");
        PackageManager pm = c.getPackageManager();
        for (int i = 1; i < parts.length; i++) {
            if (pm.getLaunchIntentForPackage(parts[i]) != null) return parts[i];
        }
        String want = parts[0].trim().toLowerCase();
        String hit = byLabel(c, want);
        if (hit != null) return hit;
        return e;
    }

    /** The icon named exactly (or starting with) this, as "package/activity" (or just the package if it has one icon). */
    static String byLabel(Context c, String want) {
        String starts = null;
        for (String[] app : labels(c)) {
            if (app[0].equals(want)) return single(c, app[1]);
            if (starts == null && app[0].startsWith(want)) starts = app[1];
        }
        return starts != null ? single(c, starts) : null;
    }

    /** "package/activity" -> "package" when that app has only one icon. */
    private static String single(Context c, String comp) {
        String pkg = Actions.pkgOf(comp);
        int n = 0;
        for (String[] app : labels(c)) if (Actions.pkgOf(app[1]).equals(pkg)) n++;
        return n > 1 ? comp : pkg;
    }

    private static List<String[]> labelCache;
    private static long labelCacheAt;

    /** Every launchable app as {lowercase name, package}; read once and reused for a minute. */
    private static synchronized List<String[]> labels(Context c) {
        if (labelCache != null && System.currentTimeMillis() - labelCacheAt < 60_000) return labelCache;
        PackageManager pm = c.getPackageManager();
        android.content.Intent main = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        List<String[]> out = new ArrayList<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            out.add(new String[]{r.loadLabel(pm).toString().trim().toLowerCase(),
                    r.activityInfo.packageName + "/" + r.activityInfo.name});
        }
        labelCache = out;
        labelCacheAt = System.currentTimeMillis();
        return out;
    }

    /** True for an entry that is a real app (not a "find:" or "pick:" placeholder). */
    static boolean isPackage(String e) {
        return e != null && !e.isEmpty() && !e.startsWith("find:") && !e.startsWith("pick:") && !e.startsWith("w:");
    }

    void upgradeLayout() {
        if (!p.getBoolean("phone_fix_v1", false)) {
            p.edit().putBoolean("phone_fix_v1", true).apply();
            // his Phone spot pointed at the Phone/Contacts app as a whole, which opens Contacts
            String phone = byLabel(ctx, "phone");
            if (phone != null) {
                List<Panel> ps = panels();
                boolean changed = false;
                for (Panel x : ps) {
                    if (x.type != Panel.APPS) continue;
                    for (int i = 0; i < x.apps.size(); i++) {
                        String cur = x.apps.get(i);
                        if (cur.equals(Actions.pkgOf(phone)) && !cur.equals(phone)) { x.apps.set(i, phone); changed = true; }
                    }
                }
                if (changed) savePanels(ps);
            }
        }
        if (!p.getBoolean("self_app_v1", false)) {
            p.edit().putBoolean("self_app_v1", true).apply();
            // Edge Gestures itself goes at the end of his main apps panel
            List<Panel> ps = panels();
            for (Panel x : ps) {
                if (x.type != Panel.APPS || x.allApps || x.apps.size() < 50) continue;
                if (x.apps.contains(ctx.getPackageName())) break;
                while (!x.apps.isEmpty() && x.apps.get(x.apps.size() - 1).isEmpty()) x.apps.remove(x.apps.size() - 1);
                x.apps.add(ctx.getPackageName());
                savePanels(ps);
                break;
            }
        }
        if (!p.getBoolean("his_apps_v2", false)) {
            p.edit().putBoolean("his_apps_v2", true).apply();
            // Fill in the spots that were guesses or unknown; keep anything he set by hand.
            List<Panel> ps = panels();
            for (Panel x : ps) {
                if (x.type != Panel.APPS || x.allApps) continue;
                boolean his = x.apps.size() >= 50;
                for (String e : x.apps) if (e.startsWith("pick:")) his = true;
                if (!his) continue;
                boolean touched = false;
                for (int i = 0; i < x.apps.size() && i < HIS_APPS.length; i++) {
                    String cur = x.apps.get(i);
                    String oldDefault = resolveEntry(ctx, HIS_APPS_V1[i]);
                    if (!Store.isPackage(cur) || cur.equals(oldDefault)) {
                        if (!cur.startsWith("w:")) {
                            x.apps.set(i, resolveEntry(ctx, HIS_APPS[i]));
                            touched = true;
                        }
                    }
                }
                if (touched) break;   // only his main apps panel
            }
            savePanels(ps);
        }
        if (!p.getBoolean("gap_off_v1", false)) {
            p.edit().putBoolean("gap_off_v1", true).putBoolean("gap_r_on", false).apply();
        }
        if (!p.getBoolean("his_apps_v1", false)) {
            p.edit().putBoolean("his_apps_v1", true).apply();
            List<Panel> ps = panels();
            Panel target = null;
            for (Panel x : ps) if (x.allApps) { target = x; break; }
            if (target == null) {
                target = Panel.allAppsPanel();
                ps.add(0, target);
            }
            target.allApps = false;
            target.name = "Apps";
            target.apps.clear();
            for (String e : HIS_APPS) target.apps.add(resolveEntry(ctx, e));
            savePanels(ps);
        }
        if (!p.getBoolean("all_apps_added", false)) {
            p.edit().putBoolean("all_apps_added", true).apply();
            List<Panel> ps = panels();
            boolean has = false;
            for (Panel x : ps) if (x.allApps) has = true;
            if (!has) {
                ps.add(0, Panel.allAppsPanel());
                savePanels(ps);
            }
        }
        int v = p.getInt("layout_v", 1);
        if (v >= 3) return;
        p.edit().putInt("layout_v", 3).apply();
        List<Zone> zs = v < 2 ? defaults() : zones();
        applyHisGestures(zs);
        saveZones(zs);
    }

    /**
     * The gestures he asked for (Dec 23). Applied once to the upper and lower bar on
     * each side; positions, widths and colors are kept.
     */
    private void applyHisGestures(List<Zone> zs) {
        Zone lt = barFor(zs, Zone.LEFT, true), lb = barFor(zs, Zone.LEFT, false);
        Zone rt = barFor(zs, Zone.RIGHT, true), rb = barFor(zs, Zone.RIGHT, false);
        for (Zone z : new Zone[]{lt, lb, rt, rb}) {
            java.util.Arrays.fill(z.actions, "");
            z.actions[Zone.OUT] = "back";
            z.actions[Zone.OUT + Zone.DIRS] = "screenshot";
        }
        rt.actions[Zone.UP] = "find:Muse";
        rt.actions[Zone.UP + Zone.DIRS] = "find:Weather";
        rt.actions[Zone.DOWN] = "find:Translate";
        rb.actions[Zone.UP] = "find:Weather";
        rb.actions[Zone.UP + Zone.DIRS] = "find:micts";
        rb.actions[Zone.DOWN] = "find:Translate";
        lt.actions[Zone.UP] = "find:Calculator";
        lt.actions[Zone.DOWN] = "find:blurams";
        lb.actions[Zone.UP] = "find:eufy";
        lb.actions[Zone.DOWN] = "find:Sensi";
        for (Zone z : zs) for (int i = 0; i < z.actions.length; i++) z.actions[i] = Actions.resolve(ctx, z.actions[i]);
    }

    /** The highest (upper) or lowest bar on a side; adds one if the side has too few. */
    private static Zone barFor(List<Zone> zs, int side, boolean upper) {
        List<Zone> mine = new ArrayList<>();
        for (Zone z : zs) if (z.side == side) mine.add(z);
        while (mine.size() < 2) {
            Zone n = bar((side == Zone.LEFT ? "Left " : "Right ") + (mine.isEmpty() ? "top" : "bottom"),
                    side, mine.isEmpty() ? 0 : 50, mine.isEmpty() ? 50 : 100,
                    side == Zone.LEFT ? 0xFF4FB3A9 : 0xFFE4572E, mine.isEmpty() ? Zone.KB_ALWAYS : Zone.KB_MOVE, "");
            zs.add(n);
            mine.add(n);
        }
        Zone best = mine.get(0);
        for (Zone z : mine) {
            int key = Math.min(z.top, z.bottom), bestKey = Math.min(best.top, best.bottom);
            if (upper ? key < bestKey : key > bestKey) best = z;
        }
        return best;
    }

    // ---- animations

    /** Which animations play for which bars and gestures. Empty bars/slots = all of them. */
    static final class Rule {
        final Set<String> bars = new HashSet<>();
        final Set<Integer> slots = new HashSet<>();
        final List<String> fx = new ArrayList<>();
    }

    List<Rule> fxRules() {
        List<Rule> out = new ArrayList<>();
        String s = p.getString("fx_rules", null);
        if (s == null) {
            Rule r = new Rule();
            r.fx.add("flash");
            r.fx.add("ripple");
            out.add(r);
            return out;
        }
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                Rule r = new Rule();
                JSONArray b = o.optJSONArray("bars");
                if (b != null) for (int j = 0; j < b.length(); j++) r.bars.add(b.getString(j));
                JSONArray sl = o.optJSONArray("slots");
                if (sl != null) for (int j = 0; j < sl.length(); j++) r.slots.add(sl.getInt(j));
                JSONArray f = o.optJSONArray("fx");
                if (f != null) for (int j = 0; j < f.length(); j++) r.fx.add(f.getString(j));
                out.add(r);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    void saveFxRules(List<Rule> rules) {
        JSONArray a = new JSONArray();
        try {
            for (Rule r : rules) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("bars", new JSONArray(r.bars));
                o.put("slots", new JSONArray(r.slots));
                o.put("fx", new JSONArray(r.fx));
                a.put(o);
            }
        } catch (JSONException ignored) { }
        p.edit().putString("fx_rules", a.toString()).apply();
    }

    /** Every animation that should play for this bar and gesture (from all matching rules). */
    List<String> effectsFor(Zone z, int slot) {
        List<String> out = new ArrayList<>();
        for (Rule r : fxRules()) {
            if (!r.bars.isEmpty() && !r.bars.contains(z.id)) continue;
            if (!r.slots.isEmpty() && !r.slots.contains(slot)) continue;
            for (String f : r.fx) if (!out.contains(f)) out.add(f);
        }
        return out;
    }

    boolean fxOn() { return p.getBoolean("fx_on", true); }
    /** 0 = each bar's own color, 1 = rainbow, 2 = one custom color. */
    int fxColorMode() { return p.getInt("fx_color_mode", 0); }
    int fxColor() { return p.getInt("fx_color", 0xFF00E5FF); }
    /** % */
    int fxSize() { return p.getInt("fx_size", 100); }
    /** % of each animation's normal length. */
    int fxLength() { return Math.round(10000f / fxSpeed()); }

    /** Animation speed, %: 100 = normal, 200 = twice as fast, 50 = half speed. */
    int fxSpeed() {
        if (p.contains("fx_speed_pct")) return p.getInt("fx_speed_pct", 100);
        return Math.round(10000f / p.getInt("fx_length", 100));   // from the old Length slider
    }
    /** Lightning bolt color: bright purple by default. */
    int boltColor() { return p.getInt("fx_bolt_color", 0xFFB44CFF); }
    boolean fxSpeedScale() { return p.getBoolean("fx_speed", true); }
    /** 0 = solid, 1 = fades in from the edge, 2 = neon line at the edge. */
    int barStyle() { return p.getInt("bar_style", 0); }

    // ---- edge panels

    static final String K_PANELS = "panels";
    static final int WIDGET_HOST_ID = 4207;

    List<Panel> panels() {
        List<Panel> out = new ArrayList<>();
        String s = p.getString(K_PANELS, null);
        if (s == null) return out;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) out.add(Panel.fromJson(a.getJSONObject(i)));
        } catch (JSONException ignored) { }
        return out;
    }

    void savePanels(List<Panel> list) {
        JSONArray a = new JSONArray();
        try {
            for (Panel x : list) a.put(x.toJson());
        } catch (JSONException ignored) { }
        p.edit().putString(K_PANELS, a.toString()).apply();
    }

    String panelName(String id) {
        for (Panel x : panels()) if (x.id.equals(id)) return x.name;
        return "(deleted panel)";
    }

    /** Blur behind open panels, in dp (Android 12+). */
    int panelBlur() { return p.getInt("pn_blur", 24); }
    /** How much the screen behind darkens, %. */
    int panelDim() { return p.getInt("pn_dim", 35); }
    int panelRadius() { return p.getInt("pn_radius", 26); }
    boolean panelSlide() { return p.getBoolean("pn_slide", true); }
    // ---- gaps in the bars for the phone's own edge swipes (like Honor's sidebar)

    private static String sk(int side) { return side == Zone.LEFT ? "l" : "r"; }
    /** Right edge starts with a gap where Honor's sidebar handle sits. */
    boolean gapOn(int side) { return p.getBoolean("gap_" + sk(side) + "_on", false); }
    int gapTop(int side) { return p.getInt("gap_" + sk(side) + "_top", 40); }
    int gapBottom(int side) { return p.getInt("gap_" + sk(side) + "_bot", 52); }

    /** Color behind an open panel (with panelDim as how solid it is). */
    int panelBgColor() { return p.getInt("pn_bg", 0xFF000000); }

    static final String[] PANEL_OPEN = {"Slide in", "Fade", "Zoom", "Fly in"};
    static final String[] PANEL_SWITCH = {"Fly through", "Slide", "Zoom", "Flip"};
    static final String[] PANEL_CLOSE = {"Slide away", "Fade", "Shatter / explode", "Spin away up", "Zoom out",
            "Drop down", "Shrink away", "Flip away"};
    /** Closing because a bar gesture was used while it was open. Shatter unless the old switch was turned off. */
    int panelGestureCloseStyle() {
        return p.getInt("pn_close_gesture", p.getBoolean("pn_shatter", true) ? 2 : panelCloseStyle());
    }
    /** Closing because you opened an app from the panel: fade (after the tap effect). */
    int panelAppCloseStyle() { return p.getInt("pn_close_app", 2); }
    /** Closing because you went home or switched apps: spin away up. */
    int panelHomeCloseStyle() { return p.getInt("pn_close_home", 3); }
    /** What plays when you tap an app in a panel (TapFx.NAMES). Water drop by default. */
    int panelTapFx() { return p.getInt("pn_tap", 1); }
    /** Blur the rest of the panel while the tapped app stays sharp. */
    boolean panelTapBlur() { return p.getBoolean("pn_tap_blur", true); }
    int panelOpenStyle() { return p.getInt("pn_open", 0); }
    int panelSwitchStyle() { return p.getInt("pn_switch", 0); }
    int panelCloseStyle() { return p.getInt("pn_close", 0); }
    /** A swipe on a bar while a panel is open shatters it. */
    boolean panelShatterOnGesture() { return p.getBoolean("pn_shatter", true); }
    /** Panel animation speed, %: 100 = normal. */
    int panelAnimSpeed() { return p.getInt("pn_speed", 100); }

    // ---- button mapping

    /** The action for a button (see Btn) with the screen on or off; "" = nothing. */
    String btn(String id, boolean on) {
        // Starts with the one thing he asked for: hold volume down with the screen off = flashlight.
        return p.getString((on ? "btn_on_" : "btn_off_") + id, !on && id.equals("D_") ? "flash" : "");
    }

    void setBtn(String id, boolean on, String code) {
        p.edit().putString((on ? "btn_on_" : "btn_off_") + id, code).apply();
    }

    /** Scan codes of extra buttons found with "Find a button". */
    List<Integer> learned() {
        List<Integer> out = new ArrayList<>();
        for (String s : p.getString("btn_learned", "").split(",")) if (!s.isEmpty()) out.add(Integer.parseInt(s));
        return out;
    }

    boolean addLearned(int scan) {
        List<Integer> l = learned();
        if (l.contains(scan)) return false;
        l.add(scan);
        saveLearned(l);
        return true;
    }

    void saveLearned(List<Integer> l) {
        StringBuilder sb = new StringBuilder();
        for (int c : l) sb.append(sb.length() > 0 ? "," : "").append(c);
        p.edit().putString("btn_learned", sb.toString()).apply();
    }

    static boolean isButtonKey(String k) {
        return k.startsWith("btn_on_") || k.startsWith("btn_off_") || k.startsWith("spot_") || k.startsWith("torch_")
                || k.equals("btn_learned") || k.equals("btn_master") || k.equals("btn_hold") || k.equals("btn_gap")
                || k.equals("btn_alert") || k.equals("mo_on") || k.equals("bt_on") || k.equals("tap_force") || k.equals("shake_force") || k.equals("pocket_guard")
                || k.equals("flash_note");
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

    // ---- Universal settings for all left bars / all right bars (a bar changed by itself keeps its own)

    static String uniKey(int side, String what) { return "u_" + (side == Zone.LEFT ? "l" : "r") + "_" + what; }
    boolean uniOn(int side, String what) { return p.getBoolean(uniKey(side, what) + "_on", false); }
    int uni(int side, String what, int def) { return p.getInt(uniKey(side, what), def); }

    /** The bar as it really behaves: universal values filled in where the bar doesn't have its own. */
    Zone resolve(Zone z) {
        Zone r = z.copy();
        if (uniOn(z.side, "width") && !z.ownWidth) r.widthDp = uni(z.side, "width", 18);
        if (uniOn(z.side, "color") && !z.ownColor) r.color = uni(z.side, "color", 0xFF4FB3A9);
        if (uniOn(z.side, "op") && !z.ownOpacity) r.opacity = uni(z.side, "op", 25);
        if (z.ownHold && z.holdMs > 0) r.holdMs = z.holdMs;
        else if (uniOn(z.side, "hold")) r.holdMs = uni(z.side, "hold", holdMs());
        else r.holdMs = 0;   // the all-bars hold time
        return r;
    }
    /** Diagonal sensitivity, 0-100: higher = diagonals trigger more easily. */
    int diagSensitivity() { return p.getInt("diag_sens", 40); }
    /** The tilt (degrees) up to which a swipe still counts as straight Out: 60 at 0, 10 at 100. */
    double outAngle() { return 60 - diagSensitivity() * 0.5; }
    boolean vibrate() { return p.getBoolean("vibrate", true); }
    boolean highlight() { return p.getBoolean("highlight", false); }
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
