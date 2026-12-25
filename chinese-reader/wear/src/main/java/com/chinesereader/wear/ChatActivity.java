package com.chinesereader.wear;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Short spoken conversation practice through Gemini, with corrections. */
public class ChatActivity extends Base {
    private LinearLayout list, controls;
    private ScrollView sv;
    private final List<Gemini.Turn> history = new ArrayList<>();
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        list.setPadding(pad, Ui.dp(this, 26), pad, Ui.dp(this, 44));
        sv.addView(list);
        setContentView(sv);
        bezelScroll(sv);

        controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        Button en = Ui.button(this, "🎤 EN", Ui.CARD, 13);
        en.setOnClickListener(v -> { if (!busy) listen("en"); });
        Button zh = Ui.button(this, "🎤 中文", st.accent(), 13);
        zh.setOnClickListener(v -> { if (!busy) listen("zh"); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 3);
        controls.addView(en, lp);
        controls.addView(zh, new LinearLayout.LayoutParams(lp));
        list.addView(controls, Ui.wrap(this, 10));

        if (st.key().isEmpty()) {
            note("Add your Gemini key in the phone app (Chinese Reader → Galaxy Watch) to talk.", Ui.FIX);
            return;
        }
        String w = getIntent().getStringExtra("topicW"), e = getIntent().getStringExtra("topicE");
        String opener = w != null
                ? "(The learner just looked up " + w + " — " + e + ". Start a short, simple conversation about it.)"
                : "(Start a friendly, simple conversation: ask about their day, where they are, or what they see.)";
        send(opener, null);
    }

    private String system() {
        StringBuilder words = new StringBuilder();
        for (Store.Word w : st.learning()) {
            if (words.length() > 0) words.append("、");
            words.append(w.w);
            if (words.length() > 60) break;
        }
        return "You are a warm, upbeat Mandarin conversation partner on a smartwatch for an adult learner at HSK "
                + st.level() + " level. The learner talks through speech-to-text in Chinese, English or a mix (Chinglish);"
                + " a wrong but similar-sounding character may mean a wrong tone, so mention a probable tone mistake when it seems likely."
                + " Reply in simple Simplified Chinese: 1-2 short sentences, ending with a question. Words they are learning"
                + " (use some when natural): " + (words.length() == 0 ? "none yet" : words)
                + ". Reply ONLY with JSON: {\"zh\":\"Chinese reply\",\"py\":\"pinyin with tone marks\",\"en\":\"English translation\","
                + "\"fix\":null} or, when their message had a mistake or was English/Chinglish, \"fix\":{\"better\":\"natural correct Chinese"
                + " for what they meant\",\"py\":\"its pinyin\",\"why\":\"one short English explanation\"}.";
    }

    @Override
    void onHeard(String text, String lang) {
        if (text == null || text.trim().isEmpty()) return;
        bubble(text, true);
        send(text, text);
    }

    private void send(String userText, String shown) {
        busy = true;
        history.add(new Gemini.Turn("user", userText));
        TextView wait = Ui.text(this, "…", 18, Ui.MUT, true);
        addBeforeControls(wait, 6);
        new Thread(() -> {
            JSONObject r = null;
            String err = null;
            List<Gemini.Turn> h = new ArrayList<>(history.subList(Math.max(0, history.size() - 12), history.size()));
            try { r = Gemini.ask(st, system(), h); } catch (Gemini.Err e) { err = e.getMessage(); }
            final JSONObject o = r;
            final String error = err;
            runOnUiThread(() -> {
                busy = false;
                list.removeView(wait);
                if (o == null) {
                    history.remove(history.size() - 1);
                    note(error, Ui.FIX);
                    return;
                }
                history.add(new Gemini.Turn("model", o.toString()));
                JSONObject fix = o.optJSONObject("fix");
                if (fix != null && shown != null && !fix.optString("better").isEmpty()) fixCard(fix);
                String zh = o.optString("zh");
                reply(zh, o.optString("py"), o.optString("en"));
                Voice.say(this, zh);
            });
        }).start();
    }

    private void bubble(String text, boolean me) {
        TextView t = Ui.text(this, text, Ui.size(st, 14), me ? 0xFFFFFFFF : Ui.INK, false);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        t.setBackground(Ui.round(me ? Ui.withAlpha(st.accent(), 85) : Ui.withAlpha(Ui.CARD, st.cardOpacity()), 16, this));
        addBeforeControls(t, 6);
    }

    private void reply(String zh, String py, String en) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8));
        box.setBackground(Ui.round(Ui.withAlpha(Ui.CARD, st.cardOpacity()), 16, this));
        box.addView(Ui.text(this, zh, Ui.size(st, 19), Ui.INK, false));
        box.addView(Ui.text(this, Ui.pinyin(py), Ui.size(st, 12), Ui.INK, true));
        box.addView(Ui.text(this, en, Ui.size(st, 11), Ui.MUT, false));
        box.setOnClickListener(v -> Voice.say(this, zh));
        addBeforeControls(box, 6);
    }

    private void fixCard(JSONObject f) {
        String better = f.optString("better");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8));
        android.graphics.drawable.GradientDrawable g = Ui.round(0xFF000000, 16, this);
        g.setStroke(Ui.dp(this, 2), Ui.FIX);
        box.setBackground(g);
        box.addView(Ui.text(this, "Better:", 11, Ui.FIX, true));
        box.addView(Ui.text(this, better, Ui.size(st, 17), Ui.INK, false));
        box.addView(Ui.text(this, Ui.pinyin(f.optString("py")), Ui.size(st, 12), Ui.INK, true));
        box.addView(Ui.text(this, f.optString("why"), Ui.size(st, 11), Ui.MUT, false));
        box.setOnClickListener(v -> Voice.say(this, better));
        addBeforeControls(box, 6);
    }

    private void note(String s, int color) { addBeforeControls(Ui.text(this, s, 13, color, false), 8); }

    private void addBeforeControls(android.view.View v, int top) {
        list.addView(v, list.indexOfChild(controls), Ui.wrap(this, top));
        sv.post(() -> sv.fullScroll(ScrollView.FOCUS_DOWN));
    }
}
