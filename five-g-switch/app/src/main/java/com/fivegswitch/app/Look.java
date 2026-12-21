package com.fivegswitch.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors and see-through amounts, chosen with the color sliders in the app. */
final class Look {
    static final int DEF_BG = 0xFF15191E;
    static final int DEF_ACCENT = 0xFF4FB3A9;

    private final SharedPreferences p;

    Look(Context c) { p = c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    int appBg() { return p.getInt("app_bg", DEF_BG); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    int accent() { return p.getInt("accent", DEF_ACCENT); }
    int widgetBg() { return p.getInt("widget_bg", DEF_BG); }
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
