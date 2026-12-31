package com.wristclaude.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings and colors kept on the phone. Everything the watch needs is sent from here. */
final class Look {
    static final int DEF_BG = 0xFF17131F, DEF_ACCENT = 0xFFE8A15C;
    private final SharedPreferences p;

    Look(Context c) { p = c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    int num(String key, int def) { return p.getInt(key, def); }
    String str(String key) { return p.getString(key, ""); }
    String str(String key, String def) { return p.getString(key, def); }
    boolean flag(String key, boolean def) { return p.getBoolean(key, def); }
    long time(String key) { return p.getLong(key, 0); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }
    void set(String key, String v) { p.edit().putString(key, v).apply(); }
    void set(String key, long v) { p.edit().putLong(key, v).apply(); }

    int appBg() { return num("app_bg", DEF_BG); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return num("app_opacity", 88); }
    int accent() { return num("accent", DEF_ACCENT); }
    int watchBg() { return num("watch_bg", DEF_BG); }
    int watchOpacity() { return num("watch_opacity", 100); }
    int widgetBg() { return num("widget_bg", DEF_BG); }
    int widgetOpacity() { return num("widget_opacity", 82); }

    static int alpha(int color, float a) {
        return Math.round(Math.max(0, Math.min(1, a)) * 255) << 24 | (color & 0xFFFFFF);
    }

    static boolean light(int c) {
        return 0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255) > 150;
    }

    /** Text color that reads on this background, and a quieter one. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF6F3F0; }
    static int muted(int bg) { return light(bg) ? 0xFF4B5660 : 0xFFC4BCC9; }
}
