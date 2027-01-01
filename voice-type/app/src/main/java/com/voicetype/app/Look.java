package com.voicetype.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Colors, see-through amounts and size of the bubble and the app, chosen on the main screen. */
final class Look {
    static final String FILE = "look";

    // Default colors (changed with the color sliders).
    static final int DEF_IDLE = 0xFF3A3A3F;
    static final int DEF_LISTEN = 0xFFE53935;
    static final int DEF_WORK = 0xFFF59E0B;
    static final int DEF_CURVE1 = 0xFF7B2FF7;   // violet
    static final int DEF_CURVE2 = 0xFF00C2C7;   // teal
    static final int DEF_BARS = 0xFFFFFFFF;
    static final int DEF_PANEL = 0xFF000000;
    static final int DEF_APP_BG = 0xFF111113;
    static final int DEF_ACCENT = 0xFFE53935;

    private final SharedPreferences p;

    Look(Context c) {
        p = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    SharedPreferences prefs() { return p; }

    int idle() { return p.getInt("idle", DEF_IDLE); }
    /** The bell curve's gradient: top color and bottom color. */
    int curve1() { return p.getInt("curve1", DEF_CURVE1); }
    int curve2() { return p.getInt("curve2", DEF_CURVE2); }
    /** Dark glow: dark red, purple, black, gray and silver flowing by themselves. Off = the two colors above. */
    boolean darkGlow() { return p.getInt("dark_glow", 1) == 1; }
    int glow() { return clamp(p.getInt("glow", 70), 100); }
    int wave() { return Math.max(1, clamp(p.getInt("wave", 4), 10)); }
    int listen() { return p.getInt("listen", DEF_LISTEN); }
    int work() { return p.getInt("work", DEF_WORK); }
    int bars() { return p.getInt("bars", DEF_BARS); }
    /** Bubble background: 0 = fully see-through, 100 = solid. The bars stay solid. */
    int bubbleOpacity() { return p.getInt("bubble_opacity", 90); }
    /** The mic bars (the icon itself): 0 = invisible, 100 = solid. */
    int barsOpacity() { return p.getInt("bars_opacity", 100); }
    /** Bubble size in percent of normal (70..150). */
    int bubbleSize() { return p.getInt("bubble_size", 100); }
    /** Which design: see BubbleView.SHAPES. */
    int shape() { return clamp(p.getInt("shape", 0), BubbleView.SHAPES.length - 1); }
    /** What's drawn inside it: see BubbleView.ICONS. */
    int icon() { return clamp(p.getInt("icon", 0), BubbleView.ICONS.length - 1); }
    /** Animation while on screen but not in use, and its speed (1 = slowest … 10 = fastest). */
    int idleAnim() { return clamp(p.getInt("idle_anim", p.getInt("idle_pulse", 2) == 0 ? 0 : 1), BubbleView.IDLE_ANIMS.length - 1); }
    int idleSpeed() { return Math.max(1, clamp(p.getInt("idle_speed", 3), 10)); }
    /** Animation while listening and typing, and its speed. */
    int talkAnim() { return clamp(p.getInt("talk_anim", 3), BubbleView.TALK_ANIMS.length - 1); }
    int talkSpeed() { return Math.max(1, clamp(p.getInt("talk_speed", 5), 10)); }

    /** Press area compared with the bubble's body, in dp: below 0 is smaller, above 0 bigger (-20 … 40). */
    int touchPad() { return Math.max(-20, Math.min(40, p.getInt("touch_pad", 0))); }
    /** Press-area width and height on screen, each compared with the bubble (-20 … 40 dp). */
    int touchW() { return Math.max(-20, Math.min(40, p.getInt("touch_w", touchPad()))); }
    int touchH() { return Math.max(-20, Math.min(40, p.getInt("touch_h", touchPad()))); }
    /** Draw the press area on the real bubble while testing. */
    boolean showTouch() { return p.getInt("show_touch", 0) == 1; }

    private static int clamp(int v, int max) { return Math.max(0, Math.min(max, v)); }
    /** Slow breathing while idle on screen: 0 = off, 1 = slowest … 10 = fastest. */
    int idlePulse() { return Math.max(0, Math.min(10, p.getInt("idle_pulse", 2))); }
    /** The pop-out panel with the mode button and stop button. */
    int panel() { return p.getInt("panel", DEF_PANEL); }
    int panelOpacity() { return p.getInt("panel_opacity", 92); }
    int appBg() { return p.getInt("app_bg", DEF_APP_BG); }
    /** 0 = wallpaper shows fully, 100 = solid. */
    int appOpacity() { return p.getInt("app_opacity", 100); }
    int accent() { return p.getInt("accent", DEF_ACCENT); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }

    void reset() { p.edit().clear().apply(); }

    static int withAlpha(int color, int percent) {
        int a = Math.round(percent * 255 / 100f);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    int appBgWithAlpha() { return withAlpha(appBg(), appOpacity()); }

    static boolean light(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /** Text color that reads on this background. */
    static int ink(int bg) { return light(bg) ? 0xFF1F2933 : 0xFFF4F4F5; }

    /** Quieter text color for the same background. */
    static int muted(int bg) { return light(bg) ? 0xFF5B6670 : 0xFFA1A1AA; }
}
