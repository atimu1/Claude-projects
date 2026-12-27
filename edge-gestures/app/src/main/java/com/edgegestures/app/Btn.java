package com.edgegestures.app;

import java.util.ArrayList;
import java.util.List;

/** Everything in Button Mapping that can start an action. Each has a "screen on" and/or "screen off" action. */
final class Btn {
    static final int G_DOWN = 1, G_UP = 2, G_COMBO = 3, G_POWER = 4, G_BACK = 5, G_MOTION = 6, G_SCREEN = 7, G_OTHER = 8;

    final String id, label, note;
    final int group;
    final boolean on, off;
    /** Only works with the screen off through Shizuku. */
    final boolean shizuku;

    private Btn(String id, int group, String label, boolean on, boolean off, boolean shizuku, String note) {
        this.id = id;
        this.group = group;
        this.label = label;
        this.on = on;
        this.off = off;
        this.shizuku = shizuku;
        this.note = note;
    }

    static final Btn[] ALL = {
            new Btn("D_", G_DOWN, "Hold volume down", true, true, true,
                    "Hard to do by accident: a pocket makes quick bumps, not a long steady press."),
            new Btn("DD", G_DOWN, "Double-press volume down", true, true, true,
                    "Honor has its own version of this with the screen off. If you use it here, turn Honor's off (Settings → search \"Quick launch\")."),
            new Btn("DDD", G_DOWN, "Triple-press volume down", true, true, true, null),
            new Btn("U_", G_UP, "Hold volume up", true, true, true, null),
            new Btn("UU", G_UP, "Double-press volume up", true, true, true, null),
            new Btn("UUU", G_UP, "Triple-press volume up", true, true, true, null),
            new Btn("B_", G_COMBO, "Hold both volume buttons", true, true, true, "The safest of all: both buttons down together for the full hold time."),
            new Btn("UD", G_COMBO, "Volume up, then down", true, true, true, "Two quick presses in that order."),
            new Btn("DU", G_COMBO, "Volume down, then up", true, true, true, null),
            new Btn("P3", G_POWER, "Press power 3 times fast", true, true, false,
                    "Screen on/off here means how it was when you started. If the camera opens instead, turn off Honor's double-press power camera shortcut. Don't press 5 times: that can start an emergency call."),
            new Btn("PH", G_POWER, "Hold power (as your assistant)", true, false, false,
                    "Only works if you make Enigmanifesicate the phone's assistant app, which replaces Gemini on that button. Honor may keep the button for itself."),
            new Btn("BT2", G_BACK, "Double-tap the back", true, true, false, "Two firm taps with a fingertip."),
            new Btn("BT3", G_BACK, "Triple-tap the back", true, true, false, "Much harder to set off by accident than a double tap."),
            new Btn("SH", G_MOTION, "Shake", true, true, false, "Back and forth a few times, quickly."),
            new Btn("TW", G_MOTION, "Twist your wrist twice", true, true, false, "Like turning a doorknob back and forth."),
            new Btn("FD", G_MOTION, "Turn it face down", true, true, false, "From face up to flat on its screen."),
            new Btn("WV", G_MOTION, "Wave over the top twice", true, true, false, "Pass your hand over the top of the screen two times."),
            new Btn("S2", G_SCREEN, "Double-tap the tap spot", true, false, false, "The tap spot is a small area you place anywhere below. It also works on the lock screen. Single taps go through it."),
            new Btn("S_", G_SCREEN, "Hold the tap spot", true, false, false, null),
            new Btn("C143", G_SCREEN, "Double-tap the dark screen", false, true, true,
                    "Needs Honor's Double-tap to wake turned on, and only works if your phone tells apps about it. The screen lights up too."),
    };

    static Btn learned(int scan) {
        return new Btn("C" + scan, G_OTHER, name(scan), true, true, true, null);
    }

    private static String name(int scan) {
        switch (scan) {
            case 226: return "Headset button";
            case 164: return "Play/pause button";
            case 163: return "Next track button";
            case 165: return "Previous track button";
            case 212: return "Camera button";
            case 143: return "Wake-up signal";
            case 217: case 582: return "Assistant button";
            default: return "Button or gesture #" + scan;
        }
    }

    static List<Btn> all(Store s) {
        List<Btn> out = new ArrayList<>();
        for (Btn b : ALL) out.add(b);
        for (int c : s.learned()) if (c != 143) out.add(learned(c));
        return out;
    }

    static List<Btn> group(Store s, int g) {
        List<Btn> out = new ArrayList<>();
        for (Btn b : all(s)) if (b.group == g) out.add(b);
        return out;
    }
}
