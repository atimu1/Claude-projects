package com.staypayout.app;

import android.content.SharedPreferences;
import android.graphics.Color;

/** The user's chosen look, shared by the app and the widget. */
final class Look {
    static final int[] ACCENTS = {
            0xFF0B4F8A, 0xFF7C3AED, 0xFFDB2777, 0xFFE11D48,
            0xFFEA580C, 0xFF16A34A, 0xFF0D9488, 0xFF111827
    };
    static final int[] CHIP_ON = {
            R.drawable.chip_on_0, R.drawable.chip_on_1, R.drawable.chip_on_2, R.drawable.chip_on_3,
            R.drawable.chip_on_4, R.drawable.chip_on_5, R.drawable.chip_on_6, R.drawable.chip_on_7
    };
    static final int[] BGS = {
            0xFFFFFFFF, 0xFFF1F5F9, 0xFFFFF4E6, 0xFFE9E4FF,
            0xFF1E1B2E, 0xFF0F172A, 0xFF111111
    };
    static final int[] RADIUS_DP = {0, 12, 22, 32};
    static final String[] RADIUS_NAMES = {"Square", "Soft", "Round", "Extra"};
    static final int[] BG_RES = {
            R.drawable.bg_r0, R.drawable.bg_r1, R.drawable.bg_r2, R.drawable.bg_r3
    };

    // App look (same palettes as Feed Guard). First rows calm, last rows vibrant.
    static final int[] APP_BG = {0xFFFFFFFF, 0xFFF5F1E8, 0xFFE8F0FE, 0xFFFDE2E4,
            0xFF1F2933, 0xFF000000, 0xFF0B3D2E, 0xFF2D1B4E,
            0xFFFF2D95, 0xFF0066FF, 0xFF7B2FF7, 0xFFFF6B00,
            0xFF00C2C7, 0xFFFFD400, 0xFFFF1744, 0xFF00C853};
    static final int[] APP_ACCENT = {0xFF0B4F8A, 0xFF2E7D4F, 0xFF1E6FD9, 0xFF8E44AD,
            0xFFD81B60, 0xFFF2B705, 0xFF009688, 0xFFE4572E,
            0xFF00E676, 0xFFFF4081, 0xFF00B0FF, 0xFFD500F9,
            0xFFFFEA00, 0xFFFF3D00, 0xFF1DE9B6, 0xFF651FFF};

    private Look() {}

    static int appBg(SharedPreferences p)     { return p.getInt("app_bg", APP_BG[0]); }
    static int appAccent(SharedPreferences p) { return p.getInt("app_accent", APP_ACCENT[0]); }
    /** The app's own background: 0 = wallpaper shows fully, 100 = solid. */
    static int appOpacity(SharedPreferences p) { return Math.max(0, Math.min(100, p.getInt("app_opacity", 100))); }
    static int appBgWithAlpha(SharedPreferences p) {
        int a = Math.round(appOpacity(p) * 255 / 100f);
        return (a << 24) | (appBg(p) & 0x00FFFFFF);
    }
    static void resetApp(SharedPreferences p) {
        p.edit().remove("app_bg").remove("app_accent").remove("app_opacity").apply();
    }

    static int accentIdx(SharedPreferences p) { return clamp(p.getInt("accentIdx", 0), ACCENTS.length); }
    static int bgIdx(SharedPreferences p)     { return clamp(p.getInt("bgIdx", 0), BGS.length); }
    static int radiusIdx(SharedPreferences p) { return clamp(p.getInt("radiusIdx", 2), RADIUS_DP.length); }
    /** Widget background opacity, 0 to 100. */
    static int opacity(SharedPreferences p)   { return Math.max(0, Math.min(100, p.getInt("opacity", 100))); }

    static int accent(SharedPreferences p) { return ACCENTS[accentIdx(p)]; }
    static int bg(SharedPreferences p)     { return BGS[bgIdx(p)]; }

    static void reset(SharedPreferences p) {
        p.edit().remove("accentIdx").remove("bgIdx").remove("radiusIdx").remove("opacity").apply();
    }

    static boolean dark(int c) {
        double l = (0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)) / 255.0;
        return l < 0.5;
    }

    static int ink(int bg)   { return dark(bg) ? 0xFFF5F5F7 : 0xFF10131A; }
    static int mute(int bg)  { return dark(bg) ? 0xFFA6ABB8 : 0xFF5A6070; }
    static int chip(int bg)  { return dark(bg) ? 0x2EFFFFFF : 0x14000000; }
    static int field(int bg) { return dark(bg) ? 0x1AFFFFFF : 0x0A000000; }
    static int line(int bg)  { return dark(bg) ? 0x33FFFFFF : 0x22000000; }
    static int chipOffRes(int bg) { return dark(bg) ? R.drawable.chip_off_d : R.drawable.chip_off_l; }

    /** Text colour readable on an accent-filled background. */
    static int onAccent(int accent) { return dark(accent) ? 0xFFFFFFFF : 0xFF10131A; }

    /** The accent, lightened if needed so it reads on a dark background. */
    static int accentOn(int accent, int bg) {
        if (dark(bg) && dark(accent)) return blend(accent, 0xFFFFFFFF, 0.55f);
        return accent;
    }

    static int blend(int a, int b, float t) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    private static int clamp(int i, int n) { return i < 0 || i >= n ? 0 : i; }
}
