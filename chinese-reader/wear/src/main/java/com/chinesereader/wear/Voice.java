package com.chinesereader.wear;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** Reads Chinese aloud with the watch's own text-to-speech voice. */
final class Voice {
    private static TextToSpeech tts;
    private static int state; // 0 = starting, 1 = ready, -1 = no Chinese voice, -2 = no engine
    private static String pending;

    private Voice() { }

    static synchronized void init(Context c) {
        if (tts != null) return;
        Context app = c.getApplicationContext();
        tts = new TextToSpeech(app, status -> {
            synchronized (Voice.class) {
                if (status != TextToSpeech.SUCCESS) { state = -2; return; }
                int r = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    r = tts.setLanguage(Locale.CHINESE);
                }
                state = (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) ? -1 : 1;
                if (state == 1 && pending != null) { say(app, pending); pending = null; }
            }
        });
    }

    /** Speaks the text; returns false when the watch has no Chinese voice. */
    static synchronized boolean say(Context c, String text) {
        init(c);
        if (state == 0) { pending = text; return true; }
        if (state != 1) return false;
        tts.setSpeechRate(new Store(c).speed() / 100f);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cr");
        return true;
    }

    static synchronized void stop() { if (tts != null) tts.stop(); }

    /** 1 ready, 0 starting, -1 no Chinese voice installed, -2 no speech engine. */
    static synchronized int state() { return state; }
}
