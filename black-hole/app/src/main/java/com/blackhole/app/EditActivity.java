package com.blackhole.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.drawable.GradientDrawable;

/** A small box over whatever you're doing, to fix or remove one point. */
public class EditActivity extends Activity {
    private int level;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra("id");
        Tasks.Task t = null;
        for (Tasks.Task x : Tasks.all(this)) if (x.id.equals(id)) t = x;
        if (t == null) { finish(); return; }
        level = b == null ? t.p : b.getInt("level", t.p);
        int bg = Look.get(this).getInt("app_bg", Look.BG) | 0xFF000000, ink = Look.ink(bg), accent = Look.get(this).getInt("accent", Look.ACCENT);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(14));
        box.setBackground(round(bg, 22));
        EditText e = new EditText(this);
        e.setText(b == null ? t.text : b.getString("text", t.text));
        e.setSelection(e.length());
        e.setTextSize(18);
        e.setTextColor(ink);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setMaxLines(6);
        e.setId(View.generateViewId());
        box.addView(e);
        field = e;

        LinearLayout lv = new LinearLayout(this);
        lv.setPadding(0, dp(10), 0, dp(10));
        TextView[] pills = new TextView[4];
        for (int i = 0; i < 4; i++) {
            int n = i;
            pills[i] = label(Tasks.NAMES[i], 13, ink);
            pills[i].setOnClickListener(v -> { level = n; paint(pills, ink); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            lv.addView(pills[i], lp);
        }
        paint(pills, ink);
        box.addView(lv);

        LinearLayout row = new LinearLayout(this);
        TextView del = label("Delete", 15, 0xFFFF6B6B), cancel = label("Cancel", 15, ink), save = label("Save", 15, Look.ink(accent));
        save.setBackground(round(accent, 12));
        del.setOnClickListener(v -> { Tasks.delete(this, id); finish(); });
        cancel.setOnClickListener(v -> finish());
        save.setOnClickListener(v -> {
            String s = e.getText().toString().trim().replaceAll("\\s*\\n\\s*", " ");
            Tasks.edit(this, id, x -> { if (!s.isEmpty()) x.text = s; x.p = level; });
            finish();
        });
        for (TextView v : new TextView[]{del, cancel, save}) row.addView(v, new LinearLayout.LayoutParams(0, dp(46), 1));
        box.addView(row);
        setContentView(box);
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(460));
        getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.CENTER);
        e.requestFocus();
    }

    private EditText field;

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putInt("level", level);
        if (field != null) o.putString("text", field.getText().toString());
    }

    private void paint(TextView[] pills, int ink) {
        for (int i = 0; i < 4; i++) {
            int c = Tasks.color(this, i);
            pills[i].setBackground(round(i == level ? c : Look.alpha(c, 22), 10));
            pills[i].setTextColor(i == level ? Look.ink(c) : ink);
        }
    }

    private TextView label(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private GradientDrawable round(int c, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
