package com.tuesdaysaver.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Colors, see-through amounts and effects, chosen with the sliders in the app. */
final class Look {
    static final int DEF_BG = 0xFF1A1020, DEF_ACCENT = 0xFFFF6FB1;
    private final SharedPreferences p;

    Look(Context c) { p = c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    int appBg() { return p.getInt("app_bg", DEF_BG); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 88); }
    int accent() { return p.getInt("accent", DEF_ACCENT); }
    int widgetBg() { return p.getInt("widget_bg", DEF_BG); }
    int widgetOpacity() { return p.getInt("widget_opacity", 82); }
    /** Effects, 0..1. */
    float fx(String key, int def) { return p.getInt(key, def) / 100f; }
    boolean flag(String key, boolean def) { return p.getBoolean(key, def); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }

    /** The last run whose confetti has been thrown. */
    long seen() { return p.getLong("seen", 0); }
    void seen(long ran) { p.edit().putLong("seen", ran).apply(); }

    static int alpha(int color, float a) {
        return Math.round(Math.max(0, Math.min(1, a)) * 255) << 24 | (color & 0xFFFFFF);
    }

    static boolean light(int c) {
        return 0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255) > 150;
    }

    /** Text color that reads on this background, and a quieter one. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF2F4F5; }
    static int muted(int bg) { return light(bg) ? 0xFF4B5660 : 0xFFB4BEC7; }
}
