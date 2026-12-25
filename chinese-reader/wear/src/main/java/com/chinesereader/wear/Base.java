package com.chinesereader.wear;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;

import java.util.ArrayList;

/** Shared bits for the watch screens: voice input and bezel scrolling. */
abstract class Base extends Activity {
    static final int REQ_EN = 41, REQ_ZH = 42;
    Store st;

    @Override
    protected void onCreate(android.os.Bundle b) {
        super.onCreate(b);
        st = new Store(this);
        Dict.load(this);
        Voice.init(this);
    }

    /** Opens the watch's voice input: "en" for English, "zh" for Mandarin. */
    void listen(String lang) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        String tag = "zh".equals(lang) ? "zh-CN" : "en-US";
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "zh".equals(lang) ? "说中文…" : "Say it in English…");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(i, "zh".equals(lang) ? REQ_ZH : REQ_EN);
        } catch (ActivityNotFoundException e) {
            onNoVoiceInput();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EN && req != REQ_ZH) return;
        String text = null;
        if (res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) text = r.get(0);
        }
        onHeard(text, req == REQ_ZH ? "zh" : "en");
    }

    /** text is null when nothing was heard or voice input was cancelled. */
    abstract void onHeard(String text, String lang);

    void onNoVoiceInput() { }

    /** Lets the bezel scroll a ScrollView. */
    static void bezelScroll(ScrollView sv) {
        sv.setFocusable(true);
        sv.setFocusableInTouchMode(true);
        sv.setOnGenericMotionListener((View v, MotionEvent ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
                float d = -ev.getAxisValue(MotionEvent.AXIS_SCROLL);
                sv.smoothScrollBy(0, Math.round(d * 80 * v.getResources().getDisplayMetrics().density));
                return true;
            }
            return false;
        });
        sv.post(sv::requestFocus);
    }
}
