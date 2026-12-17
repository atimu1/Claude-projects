package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors of the app and of the cover panel, chosen on the Appearance tab. */
final class Look {
    static final int[] APP_BG = {0xFFF5F1E8, 0xFFFFFFFF, 0xFFE8F0FE, 0xFFFDE2E4,
            0xFF1F2933, 0xFF000000, 0xFF0B3D2E, 0xFF2D1B4E};
    static final int[] ACCENT = {0xFFE4572E, 0xFF2E7D4F, 0xFF1E6FD9, 0xFF8E44AD,
            0xFFD81B60, 0xFFF2B705, 0xFF009688, 0xFF5B6670};
    static final int[] COVER = {0xFF1F2933, 0xFF000000, 0xFFFFFFFF, 0xFFF5F1E8,
            0xFF0B3D2E, 0xFF1E3A5F, 0xFF2D1B4E, 0xFF7A1F1F};

    private final SharedPreferences p;

    Look(Context c) {
        p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    int appBg() { return p.getInt("app_bg", APP_BG[0]); }
    int accent() { return p.getInt("accent", ACCENT[0]); }
    int cover() { return p.getInt("cover", COVER[0]); }
    /** 0 = fully see-through, 100 = solid. */
    int coverOpacity() { return p.getInt("cover_opacity", 100); }
    boolean coverText() { return p.getBoolean("cover_text", true); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void setCoverText(boolean on) { p.edit().putBoolean("cover_text", on).apply(); }

    /** The cover color with the chosen see-through amount applied. */
    int coverWithAlpha() {
        int a = Math.round(coverOpacity() * 255 / 100f);
        return (a << 24) | (cover() & 0x00FFFFFF);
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
