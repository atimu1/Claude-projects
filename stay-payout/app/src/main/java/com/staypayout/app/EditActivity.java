package com.staypayout.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

/** Small popup over the home screen, opened from the widget, to type rate and nights. */
public class EditActivity extends Activity {
    static final String EXTRA_FOCUS = "focus";
    private static final int[] PRESETS = {7, 14, 28, 30, 31};

    private SharedPreferences p;
    private EditText rate, nights;
    private TextView net;
    private TextView[] chips;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_edit);
        p = Calc.prefs(this);

        int bg = Look.bg(p);
        getWindow().setBackgroundDrawable(Ui.round(this, bg, 24, 0));
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32), Ui.dp(this, 420));
        getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        Ui.style(findViewById(R.id.edit_root), this, p);

        rate = findViewById(R.id.e_rate);
        nights = findViewById(R.id.e_nights);
        net = findViewById(R.id.e_net);
        chips = new TextView[]{
                findViewById(R.id.e_c7), findViewById(R.id.e_c14), findViewById(R.id.e_c28),
                findViewById(R.id.e_c30), findViewById(R.id.e_c31)
        };

        rate.setText(Calc.plain(Calc.rate(p)));
        nights.setText(String.valueOf(Calc.nights(p)));

        TextWatcher w2 = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) { preview(); }
        };
        rate.addTextChangedListener(w2);
        nights.addTextChangedListener(w2);

        for (int k = 0; k < chips.length; k++) {
            final int n = PRESETS[k];
            chips[k].setOnClickListener(v -> {
                nights.setText(String.valueOf(n));
                nights.setSelection(nights.getText().length());
            });
        }

        nights.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_DONE) {
                save();
                return true;
            }
            return false;
        });
        findViewById(R.id.e_save).setOnClickListener(v -> save());
        findViewById(R.id.e_cancel).setOnClickListener(v -> finish());

        EditText target = "nights".equals(getIntent().getStringExtra(EXTRA_FOCUS)) ? nights : rate;
        target.requestFocus();
        target.selectAll();
        preview();
    }

    private void preview() {
        float r = Calc.parse(rate.getText().toString(), 0);
        int n = (int) Calc.parse(nights.getText().toString(), 0);
        double gross = (double) r * n + Calc.clean(p);
        double result = gross * (1 - Math.min(100f, Calc.fee(p)) / 100.0);
        net.setText(Calc.money(result));
        for (int k = 0; k < chips.length; k++) Ui.chip(chips[k], this, p, PRESETS[k] == n);
    }

    private void save() {
        p.edit()
                .putFloat("rate", Calc.parse(rate.getText().toString(), Calc.rate(p)))
                .putInt("nights", (int) Calc.parse(nights.getText().toString(), Calc.nights(p)))
                .apply();
        PayoutWidget.updateAll(this);
        finish();
    }
}
