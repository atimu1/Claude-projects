package com.voicetype.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved settings. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("voice", Context.MODE_PRIVATE);
    }

    SharedPreferences raw() { return p; }

    String apiKey() { return p.getString("key", "").trim(); }
    void setApiKey(String k) { p.edit().putString("key", k == null ? "" : k.trim()).apply(); }

    /** Tell the model you speak English, which avoids it guessing the wrong language on short clips. */
    boolean englishOnly() { return p.getBoolean("english", true); }
    /** Type words into the box while you're still talking, then tidy them when you stop. */
    boolean liveText() { return p.getBoolean("live_text", true); }
    void setLiveText(boolean on) { p.edit().putBoolean("live_text", on).apply(); }
    void setEnglishOnly(boolean b) { p.edit().putBoolean("english", b).apply(); }

    /** Words the model should spell your way (names, places), comma separated. */
    String vocabulary() { return p.getString("vocab", ""); }
    void setVocabulary(String v) { p.edit().putString("vocab", v == null ? "" : v).apply(); }

    int mode() { return Modes.byKey(p.getString("mode", "plain")); }
    void setMode(int m) { p.edit().putString("mode", Modes.KEY[m]).apply(); }

    /** bubbleY() value meaning "the middle of the screen edge". */
    static final int CENTERED = -2;

    /** Where you dragged the bubble (pixels from the top), -1 to sit above the text box, or CENTERED. */
    int bubbleY() { return p.getInt("bubble_y", -1); }
    boolean bubbleLeft() { return p.getBoolean("bubble_left", false); }
    void setBubblePlace(int y, boolean left) {
        p.edit().putInt("bubble_y", y).putBoolean("bubble_left", left).apply();
    }
    void resetBubblePlace() { p.edit().remove("bubble_y").remove("bubble_left").apply(); }

    /** Keep the bubble on screen even without a keyboard (handy for voice memos). */
    /** true = a horizontal bubble at the bottom, under the keyboard; false = on the side. */
    boolean bubbleBottom() { return p.getBoolean("bubble_bottom", false); }
    void setBubbleBottom(boolean b) { p.edit().putBoolean("bubble_bottom", b).apply(); }
    /** Sideways offset of the bottom bubble from the middle, in pixels. */
    int bottomX() { return p.getInt("bottom_x", 0); }
    void setBottomX(int x) { p.edit().putInt("bottom_x", x).apply(); }

    /** Position locked: no dragging, no ✥ Move, and it stops following the text box. */
    boolean locked() { return p.getBoolean("locked", false); }
    void setLocked(boolean b) { p.edit().putBoolean("locked", b).apply(); }

    boolean alwaysShow() { return p.getBoolean("always", false); }
    void setAlwaysShow(boolean b) { p.edit().putBoolean("always", b).apply(); }

    boolean bubbleOn() { return p.getBoolean("bubble", true); }
    void setBubbleOn(boolean b) { p.edit().putBoolean("bubble", b).apply(); }
}
