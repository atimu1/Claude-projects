package com.voicetype.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors, see-through amounts and size of the bubble and the app, chosen under Appearance. */
final class Look {
    static final String FILE = "look";

    // First row: calm. Second row: vibrant.
    static final int[] IDLE = {0xFF3A3A3F, 0xFF000000, 0xFFFFFFFF, 0xFF5B6670,
            0xFF1E3A5F, 0xFF0B3D2E, 0xFF2D1B4E, 0xFF7A1F1F,
            0xFFFF2D95, 0xFF0066FF, 0xFF7B2FF7, 0xFFFF6B00,
            0xFF00C2C7, 0xFFFFD400, 0xFFFF1744, 0xFF00C853};
    static final int[] LISTEN = {0xFFE53935, 0xFFD81B60, 0xFF8E44AD, 0xFF1E6FD9,
            0xFF2E7D4F, 0xFF009688, 0xFFF2B705, 0xFF000000,
            0xFFFF1744, 0xFFFF4081, 0xFFD500F9, 0xFF00B0FF,
            0xFF00E676, 0xFF1DE9B6, 0xFFFFEA00, 0xFFFF3D00};
    static final int[] WORK = {0xFFF59E0B, 0xFFE4572E, 0xFF2E7D4F, 0xFF1E6FD9,
            0xFF8E44AD, 0xFF009688, 0xFF5B6670, 0xFF000000,
            0xFFFFD400, 0xFFFF6B00, 0xFF00E676, 0xFF00B0FF,
            0xFFD500F9, 0xFF1DE9B6, 0xFFFF4081, 0xFF651FFF};
    static final int[] BARS = {0xFFFFFFFF, 0xFFDDDDE2, 0xFF000000, 0xFF1F2933,
            0xFFE53935, 0xFFFFD400, 0xFF00E676, 0xFF00B0FF};
    static final int[] PANEL = {0xFF000000, 0xFF18181B, 0xFF3A3A3F, 0xFFFFFFFF,
            0xFF1E3A5F, 0xFF0B3D2E, 0xFF2D1B4E, 0xFF7A1F1F};
    static final int[] APP_BG = {0xFF111113, 0xFF000000, 0xFF1F2933, 0xFF2D1B4E,
            0xFFF5F1E8, 0xFFFFFFFF, 0xFFE8F0FE, 0xFFFDE2E4,
            0xFFFF2D95, 0xFF0066FF, 0xFF7B2FF7, 0xFFFF6B00,
            0xFF00C2C7, 0xFFFFD400, 0xFFFF1744, 0xFF00C853};
    static final int[] ACCENT = {0xFFE53935, 0xFF2E7D4F, 0xFF1E6FD9, 0xFF8E44AD,
            0xFFD81B60, 0xFFF2B705, 0xFF009688, 0xFF5B6670,
            0xFF00E676, 0xFFFF4081, 0xFF00B0FF, 0xFFD500F9,
            0xFFFFEA00, 0xFFFF3D00, 0xFF1DE9B6, 0xFF651FFF};

    private final SharedPreferences p;

    Look(Context c) {
        p = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    SharedPreferences prefs() { return p; }

    int idle() { return p.getInt("idle", IDLE[0]); }
    int listen() { return p.getInt("listen", LISTEN[0]); }
    int work() { return p.getInt("work", WORK[0]); }
    int bars() { return p.getInt("bars", BARS[0]); }
    /** Bubble background: 0 = fully see-through, 100 = solid. The bars stay solid. */
    int bubbleOpacity() { return p.getInt("bubble_opacity", 90); }
    /** The mic bars (the icon itself): 0 = invisible, 100 = solid. */
    int barsOpacity() { return p.getInt("bars_opacity", 100); }
    /** Bubble size in percent of normal (70..150). */
    int bubbleSize() { return p.getInt("bubble_size", 100); }
    /** The pop-out panel with the mode button and stop button. */
    int panel() { return p.getInt("panel", PANEL[0]); }
    int panelOpacity() { return p.getInt("panel_opacity", 92); }
    int appBg() { return p.getInt("app_bg", APP_BG[0]); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    int accent() { return p.getInt("accent", ACCENT[0]); }

    int hue(String key) { return p.getInt(key, 0); }
    void set(String key, int v) { p.edit().putInt(key, v).apply(); }

    void reset() { p.edit().clear().apply(); }

    static int withAlpha(int color, int percent) {
        int a = Math.round(percent * 255 / 100f);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    int appBgWithAlpha() { return withAlpha(appBg(), appOpacity()); }

    /** A vivid color from a 0-360 hue, for the custom color sliders. */
    static int fromHue(int hue) {
        return Color.HSVToColor(new float[]{hue, 0.9f, 1f});
    }

    static boolean light(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /** Text color that reads on this background. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF4F4F5; }

    /** Quieter text color for the same background. */
    static int muted(int bg) { return light(bg) ? 0xFF5B6670 : 0xFFA1A1AA; }
}
