package com.blackhole.app;

import android.Manifest;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Self-repair. When the phone kills Black Hole to free memory, Android leaves the button switched on in
 * Accessibility settings but doesn't start it again. Switching it off and on does, and this does that by
 * itself. Only touches Black Hole's own entry, and never turns the button on if you turned it off.
 */
final class Repair {
    private static final long HOUR = 3600_000L;
    private static volatile boolean busy;

    private Repair() { }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean busy() { return busy; }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("health", Context.MODE_PRIVATE); }

    /** When it last brought the button back, or 0. */
    static long last(Context c) { return prefs(c).getLong("fixed_at", 0); }

    /** Is there something to repair? "mid" = we had switched it off and were killed before switching it back on. */
    private static boolean needed(Context c) {
        return BtnService.instance == null && (BtnService.enabled(c) || prefs(c).getBoolean("mid", false));
    }

    /** The button is up, so nothing is half done anymore; if you switch it off later, it stays off. */
    static void running(Context c) { if (prefs(c).getBoolean("mid", false)) prefs(c).edit().putBoolean("mid", false).apply(); }

    /** Starts a repair if one is needed, allowed and not tried a moment ago. done runs on the main thread. */
    static boolean start(Context any, Runnable done) {
        Context c = any.getApplicationContext();
        synchronized (Repair.class) {
            if (busy || !allowed(c) || !needed(c) || !mayTry(c)) return false;
            busy = true;
        }
        new Thread(() -> {
            try { fix(c); } catch (RuntimeException ignored) { } finally { busy = false; }
            if (done != null) new Handler(Looper.getMainLooper()).post(done);
        }, "repair").start();
        return true;
    }

    /** At most once a minute and six times an hour, so a phone that keeps killing it isn't kept busy. */
    private static boolean mayTry(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis(), from = p.getLong("try_from", 0);
        boolean fresh = now - from > HOUR || now < from;
        int n = fresh ? 0 : p.getInt("tries", 0);
        long since = now - p.getLong("try_at", 0);
        return n < 6 && (since > 60_000 || since < 0);
    }

    private static void fix(Context c) {
        // the phone may be starting it right now: give it a moment first
        long up = SystemClock.uptimeMillis() - Process.getStartUptimeMillis();
        if (up < 4000) SystemClock.sleep(4000 - up);
        if (!needed(c)) return;

        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis(), from = p.getLong("try_from", 0);
        boolean fresh = now - from > HOUR || now < from;
        p.edit().putLong("try_at", now).putLong("try_from", fresh ? now : from).putInt("tries", fresh ? 1 : p.getInt("tries", 0) + 1)
                .putBoolean("mid", true).commit();   // written first, so a kill halfway is finished next time
        ContentResolver r = c.getContentResolver();
        String me = new ComponentName(c, BtnService.class).flattenToString();
        if (BtnService.enabled(c)) {
            if (!Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without(c, list(r)))) return;
            SystemClock.sleep(800);
        }
        String rest = without(c, list(r));   // read again: another app's entry may have changed meanwhile
        Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, rest.isEmpty() ? me : rest + ":" + me);
        Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        if (!BtnService.enabled(c)) return;
        p.edit().putBoolean("mid", false).commit();
        for (int i = 0; i < 30 && BtnService.instance == null; i++) SystemClock.sleep(200);
        if (BtnService.instance != null) p.edit().putLong("fixed_at", System.currentTimeMillis()).apply();
    }

    private static String list(ContentResolver r) {
        String s = Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s == null ? "" : s;
    }

    /** Everybody else's entries, exactly as they were. */
    private static String without(Context c, String all) {
        ComponentName me = new ComponentName(c, BtnService.class);
        StringBuilder out = new StringBuilder();
        for (String s : all.split(":")) {
            if (s.isEmpty() || me.equals(ComponentName.unflattenFromString(s))) continue;
            if (out.length() > 0) out.append(':');
            out.append(s);
        }
        return out.toString();
    }

    /** Blocking. Asks Shizuku for the permission, once. Returns "" when it worked, otherwise why not. */
    static String grant(Context c) {
        try {
            String said = Shell.run("pm grant " + c.getPackageName() + " " + Manifest.permission.WRITE_SECURE_SETTINGS);
            if (allowed(c)) { RepairJob.plan(c); return ""; }
            return said.isEmpty() ? "The phone didn't allow it" : said.length() > 200 ? said.substring(0, 200) : said;
        } catch (Exception e) {
            return "Shizuku didn't answer. Open Shizuku, check it's running, and try again.";
        }
    }
}
