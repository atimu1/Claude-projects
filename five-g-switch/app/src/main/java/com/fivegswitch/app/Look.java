package com.fivegswitch.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors and see-through amounts, chosen under Appearance in the app. */
final class Look {
    static final int[] BG = {0xFF15191E, 0xFF000000, 0xFF1F2933, 0xFF0B3D2E,
            0xFF2D1B4E, 0xFF1E3A5F, 0xFFF5F1E8, 0xFFFFFFFF,
            0xFFE8F0FE, 0xFFFDE2E4, 0xFFFF2D95, 0xFF0066FF,
            0xFF7B2FF7, 0xFFFF6B00, 0xFF00C2C7, 0xFFFFD400};
    static final int[] ACCENT = {0xFF4FB3A9, 0xFF00E676, 0xFF00B0FF, 0xFFFF4081,
            0xFFFFEA00, 0xFFFF3D00, 0xFFD500F9, 0xFF1DE9B6,
            0xFFE4572E, 0xFF2E7D4F, 0xFF1E6FD9, 0xFF8E44AD,
            0xFFD81B60, 0xFFF2B705, 0xFF009688, 0xFF651FFF};

    private final SharedPreferences p;

    Look(Context c) { p = c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    int appBg() { return p.getInt("app_bg", BG[0]); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    int accent() { return p.getInt("accent", ACCENT[0]); }
    int widgetBg() { return p.getInt("widget_bg", BG[0]); }
    /** 0 = fully see-through, 100 = solid. */
    int widgetOpacity() { return p.getInt("widget_opacity", 90); }
    int widgetAccent() { return accent(); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }

    int appBgWithAlpha() {
        int a = Math.round(appOpacity() * 255 / 100f);
        return (a << 24) | (appBg() & 0x00FFFFFF);
    }

    static boolean light(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /** Text color that reads on this background. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF2F4F5; }

    /** Quieter text color for the same background. */
    static int muted(int bg) { return light(bg) ? 0xFF5B6670 : 0xFFA9B3BC; }
}
