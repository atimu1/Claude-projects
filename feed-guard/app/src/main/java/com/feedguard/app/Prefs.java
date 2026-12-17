package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Settings and today's story count. */
final class Prefs {
    static final String IG_HOME = "ig_home", IG_REELS = "ig_reels", IG_EXPLORE = "ig_explore",
            IG_DM_REELS = "ig_dm_reels", FB_HOME = "fb_home", FB_VIDEO = "fb_video";

    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    boolean on(String key) { return p.getBoolean(key, true); }

    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }

    int limit() { return p.getInt("limit", 6); }

    void setLimit(int n) { p.edit().putInt("limit", Math.max(0, Math.min(50, n))).apply(); }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    /** Accounts whose stories were opened today (a new day starts empty). */
    Set<String> seenToday() {
        if (!today().equals(p.getString("day", ""))) return new HashSet<>();
        return new HashSet<>(p.getStringSet("seen", new HashSet<>()));
    }

    int watchedToday() { return seenToday().size(); }

    int leftToday() { return Math.max(0, limit() - watchedToday()); }

    /**
     * Records that this account's story is on screen. Returns false when it is a new
     * account and today's limit is already used up.
     */
    boolean allowStory(String key) {
        Set<String> seen = seenToday();
        if (seen.contains(key)) return true;
        if (seen.size() >= limit()) return false;
        seen.add(key);
        p.edit().putString("day", today()).putStringSet("seen", seen).apply();
        return true;
    }
}
