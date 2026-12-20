package com.voicetype.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved settings. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("voice", Context.MODE_PRIVATE);
    }

    String apiKey() { return p.getString("key", "").trim(); }
    void setApiKey(String k) { p.edit().putString("key", k == null ? "" : k.trim()).apply(); }

    /** Tell the model you speak English, which avoids it guessing the wrong language on short clips. */
    boolean englishOnly() { return p.getBoolean("english", true); }
    void setEnglishOnly(boolean b) { p.edit().putBoolean("english", b).apply(); }

    /** Words the model should spell your way (names, places), comma separated. */
    String vocabulary() { return p.getString("vocab", ""); }
    void setVocabulary(String v) { p.edit().putString("vocab", v == null ? "" : v).apply(); }

    boolean bubbleOn() { return p.getBoolean("bubble", true); }
    void setBubbleOn(boolean b) { p.edit().putBoolean("bubble", b).apply(); }
}
