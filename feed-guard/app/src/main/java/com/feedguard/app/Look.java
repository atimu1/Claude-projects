package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors of the app and of the cover panel, chosen on the Appearance tab. */
final class Look {
    // First row: calm. Second row: vibrant.
    static final int[] APP_BG = {0xFFF5F1E8, 0xFFFFFFFF, 0xFFE8F0FE, 0xFFFDE2E4,
            0xFF1F2933, 0xFF000000, 0xFF0B3D2E, 0xFF2D1B4E,
            0xFFFF2D95, 0xFF0066FF, 0xFF7B2FF7, 0xFFFF6B00,
            0xFF00C2C7, 0xFFFFD400, 0xFFFF1744, 0xFF00C853};
    static final int[] ACCENT = {0xFFE4572E, 0xFF2E7D4F, 0xFF1E6FD9, 0xFF8E44AD,
            0xFFD81B60, 0xFFF2B705, 0xFF009688, 0xFF5B6670,
            0xFF00E676, 0xFFFF4081, 0xFF00B0FF, 0xFFD500F9,
            0xFFFFEA00, 0xFFFF3D00, 0xFF1DE9B6, 0xFF651FFF};
    static final int[] COVER = {0xFF1F2933, 0xFF000000, 0xFFFFFFFF, 0xFFF5F1E8,
            0xFF0B3D2E, 0xFF1E3A5F, 0xFF2D1B4E, 0xFF7A1F1F,
            0xFFFF2D95, 0xFF0066FF, 0xFF7B2FF7, 0xFFFF6B00,
            0xFF00C2C7, 0xFFFFD400, 0xFFFF1744, 0xFF00C853};

    private final SharedPreferences p;

    Look(Context c) {
        p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    int appBg() { return p.getInt("app_bg", APP_BG[0]); }
    int accent() { return p.getInt("accent", ACCENT[0]); }
    int cover() { return p.getInt("cover", COVER[0]); }
    /** 0 = fully see-through, 100 = solid. */
    int coverOpacity() { return p.getInt("cover_opacity", 100); }
    /** The app's own background: 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    boolean coverText() { return p.getBoolean("cover_text", true); }

    int hue(String key) { return p.getInt(key, 0); }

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

    /** A vivid color from a 0-360 hue, for the custom color sliders. */
    static int fromHue(int hue) {
        return Color.HSVToColor(new float[]{hue, 0.9f, 1f});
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
