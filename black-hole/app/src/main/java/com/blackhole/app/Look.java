package com.blackhole.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings: one file for the button, the black hole, the widget and the app's colors. */
final class Look {
    static final int BG = 0xFF101014, ACCENT = 0xFF8B5CF6, HOT = 0xFFFF9E40, COOL = 0xFF7B2FF7, W_BG = 0xFF0E0E14, W_INK = 0xFFFFFFFF;

    private Look() { }

    static SharedPreferences get(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    static String key(Context c) { return get(c).getString("key", "").trim(); }

    static int alpha(int color, int percent) {
        return Math.round(Math.max(0, Math.min(100, percent)) * 2.55f) << 24 | (color & 0xFFFFFF);
    }

    static boolean light(int c) {
        return 0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255) > 150;
    }

    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF4F4F5; }
    static int muted(int bg) { return light(bg) ? 0xFF5B6670 : 0xFFA1A1AA; }
}
