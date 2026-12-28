package com.updateall.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** The list of apps (apps.json in the repo) and what is known about each one on this phone. */
final class Apps {
    static final String REPO = "atimu1/Claude-projects";
    private static final String LIST = "https://raw.githubusercontent.com/" + REPO + "/main/apps.json";

    static final class App {
        String tag, apk, pkg, name;
        String url(String file) {
            return "https://github.com/" + REPO + "/releases/download/" + tag + "/" + file;
        }
    }

    private Apps() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    /** The saved list, or the one built into the app. This app itself always comes last. */
    static List<App> list(Context c) {
        String saved = prefs(c).getString("list", null);
        if (saved != null) {
            try { return parse(c, saved); } catch (Exception ignored) { }
        }
        try (InputStream in = c.getAssets().open("apps.json")) {
            return parse(c, read(in));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** Blocking: gets the newest list so apps added later show up without a new build. */
    static void refresh(Context c) {
        try (InputStream in = Engine.open(LIST).getInputStream()) {
            String s = read(in);
            if (!parse(c, s).isEmpty()) prefs(c).edit().putString("list", s).apply();
        } catch (Exception ignored) { }
    }

    private static List<App> parse(Context c, String s) throws Exception {
        JSONArray a = new JSONObject(s).getJSONArray("apps");
        List<App> out = new ArrayList<>();
        App self = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            App x = new App();
            x.tag = o.getString("tag");
            x.apk = o.getString("apk");
            x.pkg = o.getString("package");
            x.name = o.getString("name");
            if (x.pkg.equals(c.getPackageName())) self = x; else out.add(x);
        }
        // Updating this app restarts it, so it has to be the last one done.
        if (self != null) out.add(self);
        return out;
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    static PackageInfo info(Context c, String pkg) {
        try {
            return c.getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Build number on this phone, 0 when not installed. */
    static long installed(Context c, String pkg) {
        PackageInfo i = info(c, pkg);
        return i == null ? 0 : i.getLongVersionCode();
    }

    /** Build number on GitHub at the last check, 0 when not known. */
    static long latest(Context c, String pkg) { return prefs(c).getLong("latest_" + pkg, 0); }

    static boolean hasUpdate(Context c, String pkg) {
        long mine = installed(c, pkg);
        return mine > 0 && latest(c, pkg) > mine;
    }

    static int updates(Context c) {
        int n = 0;
        for (App a : list(c)) if (hasUpdate(c, a.pkg)) n++;
        return n;
    }

    /** What went wrong last time for this app, or "". */
    static String problem(Context c, String pkg) { return prefs(c).getString("msg_" + pkg, ""); }

    static boolean needsOk(Context c) { return prefs(c).getBoolean("needs_ok", false); }

    static long checked(Context c) { return prefs(c).getLong("checked", 0); }

    static boolean auto(Context c) { return prefs(c).getBoolean("auto", true); }

    static String label(Context c, App a) {
        PackageInfo i = info(c, a.pkg);
        if (i == null || i.applicationInfo == null) return a.name;
        return String.valueOf(i.applicationInfo.loadLabel(c.getPackageManager()));
    }
}
