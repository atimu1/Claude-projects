package com.chinesereader.wear;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;

/** "What is this in Chinese?": instant offline dictionary results, with Gemini for whole sentences. */
public class LookupActivity extends Base {
    private LinearLayout list;
    private ScrollView sv;
    private String lang = "en";
    private int run;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        list.setPadding(pad, Ui.dp(this, 26), pad, Ui.dp(this, 40));
        sv.addView(list);
        setContentView(sv);
        bezelScroll(sv);

        String q = getIntent().getStringExtra("q");
        if (getIntent().getStringExtra("lang") != null) lang = getIntent().getStringExtra("lang");
        if (getIntent().getBooleanExtra("type", false)) showTyping();
        else if (q == null) listen(lang);
        else show(q);
    }

    @Override
    void onHeard(String text, String l) {
        if (text == null || text.trim().isEmpty()) {
            if (list.getChildCount() == 0) finish();
            return;
        }
        lang = l;
        show(text);
    }

    @Override
    void onNoVoiceInput() { showTyping(); }

    private void showTyping() {
        list.removeAllViews();
        list.addView(Ui.text(this, "Voice input isn't available. Type a word:", 13, Ui.MUT, false));
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setTextColor(Ui.INK);
        e.setOnEditorActionListener((v, id, ev) -> {
            String t = v.getText().toString().trim();
            if (!t.isEmpty()) show(t);
            return true;
        });
        list.addView(e, Ui.wrap(this, 6));
        e.requestFocus();
    }

    private void show(String q) {
        final int my = ++run;
        list.removeAllViews();
        list.addView(Ui.text(this, "“" + q + "”", 13, Ui.MUT, false));
        TextView wait = Ui.text(this, "Looking up…", 14, Ui.INK, false);
        list.addView(wait, Ui.wrap(this, 8));
        new Thread(() -> {
            List<Dict.Hit> hits = Dict.search(q, 5);
            runOnUiThread(() -> {
                if (my != run) return;
                list.removeView(wait);
                for (int i = 0; i < hits.size(); i++) addHit(hits.get(i), i == 0);
                boolean sentence = q.trim().split("\\s+").length >= 3 || (Dict.isChinese(q) && hits.size() > 1);
                if (!st.key().isEmpty() && (hits.isEmpty() || sentence)) ai(q, my);
                else if (hits.isEmpty()) {
                    list.addView(Ui.text(this, "No match in the offline dictionary."
                            + (st.key().isEmpty() ? " Add a Gemini key in the phone app to translate whole sentences." : ""),
                            14, Ui.INK, false), Ui.wrap(this, 8));
                }
                addControls();
            });
        }).start();
    }

    private void addHit(Dict.Hit h, boolean top) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 8));
        box.setBackground(Ui.round(Ui.withAlpha(Ui.CARD, st.cardOpacity()), 18, this));
        box.addView(Ui.text(this, h.h, Ui.size(st, top ? 38 : 26), st.accent(), true));
        box.addView(Ui.text(this, Ui.pinyin(h.p), Ui.size(st, top ? 16 : 14), Ui.INK, true));
        TextView d = Ui.text(this, h.shortDef(), Ui.size(st, 12), Ui.MUT, false);
        d.setMaxLines(top ? 4 : 2);
        box.addView(d);
        box.setOnClickListener(v -> speak(h.h));
        box.setOnLongClickListener(v -> { save(h.h, h.p, h.shortDef()); return true; });
        list.addView(box, Ui.wrap(this, top ? 6 : 8));
        if (top) {
            speak(h.h);
            list.addView(actions(h.h, h.p, h.shortDef()), Ui.wrap(this, 6));
        }
    }

    private LinearLayout actions(String w, String p, String e) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        Button save = Ui.button(this, "＋ Save", st.accent(), 13);
        save.setOnClickListener(v -> save(w, p, e));
        Button talk = Ui.button(this, "💬 Talk", Ui.CARD, 13);
        talk.setOnClickListener(v -> startActivity(new Intent(this, ChatActivity.class)
                .putExtra("topicW", w).putExtra("topicE", e)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 3);
        row.addView(save, lp);
        row.addView(talk, new LinearLayout.LayoutParams(lp));
        return row;
    }

    private void ai(String q, int my) {
        TextView wait = Ui.text(this, "✨ Asking Gemini…", 13, Ui.MUT, false);
        list.addView(wait, 0 < list.getChildCount() ? 1 : 0, Ui.wrap(this, 8));
        String sys = "You are a concise Chinese-English dictionary for an adult learner at HSK " + st.level()
                + " level. Translate what the learner says into natural, everyday Simplified Chinese (or, if they said Chinese,"
                + " explain it in English). Reply ONLY with JSON: {\"zh\":\"Chinese\",\"py\":\"pinyin with tone marks\","
                + "\"en\":\"short English meaning\",\"tip\":\"one short usage tip in English, or empty\"}";
        new Thread(() -> {
            String err = null;
            JSONObject o = null;
            try { o = Gemini.ask(st, sys, Gemini.list(new Gemini.Turn("user", q))); }
            catch (Gemini.Err e) { err = e.getMessage(); }
            final JSONObject r = o;
            final String error = err;
            runOnUiThread(() -> {
                if (my != run) return;
                int at = list.indexOfChild(wait);
                list.removeView(wait);
                if (r == null) {
                    list.addView(Ui.text(this, error, 13, Ui.FIX, false), at, Ui.wrap(this, 8));
                    return;
                }
                String zh = r.optString("zh"), py = r.optString("py"), en = r.optString("en"), tip = r.optString("tip");
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(Gravity.CENTER_HORIZONTAL);
                box.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 8));
                box.setBackground(Ui.round(Ui.withAlpha(Ui.CARD, st.cardOpacity()), 18, this));
                box.addView(Ui.text(this, "✨", 12, Ui.MUT, false));
                box.addView(Ui.text(this, zh, Ui.size(st, zh.length() > 6 ? 22 : 32), st.accent(), true));
                box.addView(Ui.text(this, Ui.pinyin(py), Ui.size(st, 14), Ui.INK, true));
                box.addView(Ui.text(this, en, Ui.size(st, 12), Ui.MUT, false));
                if (!tip.isEmpty()) box.addView(Ui.text(this, tip, Ui.size(st, 11), Ui.MUT, false));
                box.setOnClickListener(v -> speak(zh));
                list.addView(box, at, Ui.wrap(this, 6));
                list.addView(actions(zh, py, en), at + 1, Ui.wrap(this, 6));
                speak(zh);
            });
        }).start();
    }

    private void addControls() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        Button en = Ui.button(this, "🎤 Again", Ui.CARD, 13);
        en.setOnClickListener(v -> listen("en"));
        Button zh = Ui.button(this, "🎤 中文", Ui.CARD, 13);
        zh.setOnClickListener(v -> listen("zh"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 3);
        row.addView(en, lp);
        row.addView(zh, new LinearLayout.LayoutParams(lp));
        list.addView(row, Ui.wrap(this, 12));
    }

    private void speak(String s) {
        if (!Voice.say(this, s) && Voice.state() != 0) {
            Toast.makeText(this, "No Chinese voice on the watch (Settings → Test voice)", Toast.LENGTH_SHORT).show();
        }
    }

    private void save(String w, String p, String e) {
        boolean added = st.addWord(w, p, e);
        Toast.makeText(this, added ? "Saved " + w : w + " is already in your words", Toast.LENGTH_SHORT).show();
        Reminders.schedule(this);
    }

}
