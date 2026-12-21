package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors of the app and of the cover panel, chosen with the color sliders on the Settings tab. */
final class Look {
    static final int DEF_APP_BG = 0xFFF5F1E8;
    static final int DEF_ACCENT = 0xFFE4572E;
    static final int DEF_COVER = 0xFF1F2933;

    private final SharedPreferences p;

    Look(Context c) {
        p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    int appBg() { return p.getInt("app_bg", DEF_APP_BG); }
    int accent() { return p.getInt("accent", DEF_ACCENT); }
    int cover() { return p.getInt("cover", DEF_COVER); }
    /** 0 = fully see-through, 100 = solid. */
    int coverOpacity() { return p.getInt("cover_opacity", 100); }
    /** The app's own background: 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    boolean coverText() { return p.getBoolean("cover_text", true); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void setCoverText(boolean on) { p.edit().putBoolean("cover_text", on).apply(); }

    /** The cover color with the chosen see-through amount applied. */
    int coverWithAlpha() {
        int a = Math.round(coverOpacity() * 255 / 100f);
        return (a << 24) | (cover() & 0x00FFFFFF);
    }

    int appBgWithAlpha() {
        int a = Math.round(appOpacity() * 255 / 100f);
        return (a << 24) | (appBg() & 0x00FFFFFF);
    }

    static boolean light(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /** Text color that reads on this background. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF5F1E8; }

    /** Quieter text color for the same background. */
    static int muted(int bg) { return light(bg) ? 0xFF5B6670 : 0xFFB8C2CC; }
}
