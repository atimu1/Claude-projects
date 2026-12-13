package com.staypayout.app;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

public class MainActivity extends Activity {
    private SharedPreferences p;
    private EditText rate, nights, fee, clean;
    private TextView net, detail;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        p = Calc.prefs(this);

        rate = findViewById(R.id.rate);
        nights = findViewById(R.id.nights);
        fee = findViewById(R.id.fee);
        clean = findViewById(R.id.clean);
        net = findViewById(R.id.net);
        detail = findViewById(R.id.detail);

        rate.setText(Calc.plain(Calc.rate(p)));
        nights.setText(String.valueOf(Calc.nights(p)));
        fee.setText(Calc.plain(Calc.fee(p)));
        clean.setText(Calc.plain(Calc.clean(p)));

        TextWatcher w = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { save(); }
        };
        rate.addTextChangedListener(w);
        nights.addTextChangedListener(w);
        fee.addTextChangedListener(w);
        clean.addTextChangedListener(w);

        int[] chipIds = {R.id.c7, R.id.c14, R.id.c28, R.id.c30, R.id.c31};
        for (int k = 0; k < chipIds.length; k++) {
            final int n = Calc.PRESET_NIGHTS[k];
            findViewById(chipIds[k]).setOnClickListener(v -> nights.setText(String.valueOf(n)));
        }

        findViewById(R.id.reset_fee).setOnClickListener(v -> fee.setText(Calc.plain(Calc.DEFAULT_FEE)));

        Button pin = findViewById(R.id.pin);
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported()) {
            pin.setOnClickListener(v -> m.requestPinAppWidget(
                    new ComponentName(this, PayoutWidget.class), null, null));
        } else {
            pin.setVisibility(View.GONE);
        }

        refresh();
    }

    private void save() {
        int n = (int) Calc.parse(nights.getText().toString(), 0);
        p.edit()
                .putFloat("rate", Calc.parse(rate.getText().toString(), 0))
                .putInt("nights", n)
                .putFloat("fee", Math.min(100f, Calc.parse(fee.getText().toString(), 0)))
                .putFloat("clean", Calc.parse(clean.getText().toString(), 0))
                .apply();
        refresh();
        PayoutWidget.updateAll(this);
    }

    private void refresh() {
        int n = Calc.nights(p);
        net.setText(Calc.money(Calc.net(p)));
        detail.setText("Guest pays " + Calc.money(Calc.gross(p))
                + "  ·  Airbnb fee −" + Calc.money(Calc.feeAmount(p))
                + "\n" + n + (n == 1 ? " night" : " nights"));
    }
}
