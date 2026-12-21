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

    // Default app colors (picked with the color sliders).
    static final int DEF_APP_BG = 0xFFFFFFFF;
    static final int DEF_APP_ACCENT = 0xFF0B4F8A;

    private Look() {}

    static int appBg(SharedPreferences p)     { return p.getInt("app_bg", DEF_APP_BG); }
    static int appAccent(SharedPreferences p) { return p.getInt("app_accent", DEF_APP_ACCENT); }
    /** The app's own background: 0 = wallpaper shows fully, 100 = solid. */
    static int appOpacity(SharedPreferences p) { return Math.max(0, Math.min(100, p.getInt("app_opacity", 100))); }
    static int appBgWithAlpha(SharedPreferences p) {
        int a = Math.round(appOpacity(p) * 255 / 100f);
        return (a << 24) | (appBg(p) & 0x00FFFFFF);
    }
    static void resetApp(SharedPreferences p) {
        p.edit().remove("app_bg").remove("app_accent").remove("app_opacity").apply();
    }

    /** The preset chip drawable closest to the widget accent (used before Android 12). */
    static int accentIdx(SharedPreferences p) {
        int a = accent(p), best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < ACCENTS.length; i++) {
            long dr = Color.red(a) - Color.red(ACCENTS[i]);
            long dg = Color.green(a) - Color.green(ACCENTS[i]);
            long db = Color.blue(a) - Color.blue(ACCENTS[i]);
            long d = dr * dr + dg * dg + db * db;
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }
    private static int oldAccentIdx(SharedPreferences p) { return clamp(p.getInt("accentIdx", 0), ACCENTS.length); }
    private static int oldBgIdx(SharedPreferences p)     { return clamp(p.getInt("bgIdx", 0), BGS.length); }
    static int radiusIdx(SharedPreferences p) { return clamp(p.getInt("radiusIdx", 2), RADIUS_DP.length); }
    /** Widget background opacity, 0 to 100. */
    static int opacity(SharedPreferences p)   { return Math.max(0, Math.min(100, p.getInt("opacity", 100))); }

    /** Widget accent: the slider's color, or the old preset if the slider was never moved. */
    static int accent(SharedPreferences p) { return p.getInt("w_accent", ACCENTS[oldAccentIdx(p)]); }
    static int bg(SharedPreferences p)     { return p.getInt("w_bg", BGS[oldBgIdx(p)]); }

    static void reset(SharedPreferences p) {
        p.edit().remove("accentIdx").remove("bgIdx").remove("w_accent").remove("w_bg")
                .remove("radiusIdx").remove("opacity").apply();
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
