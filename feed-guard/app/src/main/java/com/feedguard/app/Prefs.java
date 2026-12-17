package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Settings and today's story count. */
final class Prefs {
    /** Which app a story count belongs to. */
    static final String IG = "ig", FB = "fb";
    /** Master switches: all blocking and story limits for that app. */
    static final String IG_ON = "ig_on", FB_ON = "fb_on";

    static final String IG_HOME = "ig_home", IG_REELS = "ig_reels", IG_EXPLORE = "ig_explore",
            IG_DM_REELS = "ig_dm_reels", FB_HOME = "fb_home", FB_VIDEO = "fb_video";

    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    boolean on(String key) { return p.getBoolean(key, true); }

    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }

    int limit(String app) {
        return p.getInt("limit_" + app, IG.equals(app) ? p.getInt("limit", 6) : 6);
    }

    void setLimit(String app, int n) {
        p.edit().putInt("limit_" + app, Math.max(0, Math.min(50, n))).apply();
    }

    /** Minutes between story-count resets; 0 means once a day at midnight. */
    int resetMinutes() { return p.getInt("reset_min", 0); }

    void setResetMinutes(int m) { p.edit().putInt("reset_min", Math.max(0, Math.min(24 * 60, m))).apply(); }

    private static Calendar midnight(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /** Windows start at midnight and repeat every interval, so "every hour" resets on the hour. */
    private String period() {
        long now = System.currentTimeMillis();
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        int m = resetMinutes();
        if (m <= 0) return day;
        long mins = (now - midnight(now).getTimeInMillis()) / 60000;
        return day + "#" + (mins / m);
    }

    /** When the count next goes back to zero. */
    long nextReset() {
        long now = System.currentTimeMillis();
        Calendar mid = midnight(now);
        Calendar n = (Calendar) mid.clone();
        n.add(Calendar.DAY_OF_MONTH, 1);
        long next = n.getTimeInMillis();
        int m = resetMinutes();
        if (m > 0) {
            long mins = (now - mid.getTimeInMillis()) / 60000;
            next = Math.min(next, mid.getTimeInMillis() + (mins / m + 1) * m * 60000L);
        }
        return next;
    }

    /** "2:00 PM", or "midnight". */
    String nextResetText() {
        long t = nextReset();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0) return "midnight";
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(t));
    }

    /** Accounts whose stories were opened in this period (a new period starts empty). */
    Set<String> seenToday(String app) {
        if (!period().equals(p.getString("day_" + app, ""))) return new HashSet<>();
        return new HashSet<>(p.getStringSet("seen_" + app, new HashSet<>()));
    }

    int watchedToday(String app) { return seenToday(app).size(); }

    int leftToday(String app) { return Math.max(0, limit(app) - watchedToday(app)); }

    /**
     * Records that this account's story is on screen. Returns false when it is a new
     * account and today's limit is already used up.
     */
    boolean allowStory(String app, String key) {
        Set<String> seen = seenToday(app);
        if (seen.contains(key)) return true;
        if (seen.size() >= limit(app)) return false;
        seen.add(key);
        p.edit().putString("day_" + app, period()).putStringSet("seen_" + app, seen).apply();
        return true;
    }
}
