package com.staypayout.app;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private SharedPreferences p;
    private EditText rate, nights, fee, clean;
    private TextView net, detail, tabCalc, tabLook, opacityVal;
    private TextView[] chips;
    private View root, pageCalc, pageLook;
    private LinearLayout accentRow, bgRow, radiusRow;
    private FrameLayout previewBox;
    private SeekBar opacity;
    private boolean loading;
    private boolean lookTab;
    private TextView updateBar, versionText, checkUpdate;
    private boolean checkedThisOpen, busy;
    private float lastRecorded;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Counts the rate as "used" once you stop typing for a moment. */
    private final Runnable recordRate = () -> {
        float r = Calc.rate(p);
        if (r > 0 && r != lastRecorded) {
            lastRecorded = r;
            Rates.use(this, r);
            refresh();
            PayoutWidget.updateAll(this);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        p = Calc.prefs(this);

        root = findViewById(R.id.root);
        rate = findViewById(R.id.rate);
        nights = findViewById(R.id.nights);
        fee = findViewById(R.id.fee);
        clean = findViewById(R.id.clean);
        net = findViewById(R.id.net);
        detail = findViewById(R.id.detail);
        tabCalc = findViewById(R.id.tab_calc);
        tabLook = findViewById(R.id.tab_look);
        pageCalc = findViewById(R.id.page_calc);
        pageLook = findViewById(R.id.page_look);
        accentRow = findViewById(R.id.accent_row);
        bgRow = findViewById(R.id.bg_row);
        radiusRow = findViewById(R.id.radius_row);
        previewBox = findViewById(R.id.preview_box);
        opacity = findViewById(R.id.opacity);
        opacityVal = findViewById(R.id.opacity_val);
        chips = new TextView[]{
                findViewById(R.id.a0), findViewById(R.id.a1), findViewById(R.id.a2),
                findViewById(R.id.a3), findViewById(R.id.a4), findViewById(R.id.a5)
        };

        TextWatcher w = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) { if (!loading) save(); }
        };
        rate.addTextChangedListener(w);
        rate.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (loading) return;
                handler.removeCallbacks(recordRate);
                handler.postDelayed(recordRate, 1200);
            }
        });
        nights.addTextChangedListener(w);
        fee.addTextChangedListener(w);
        clean.addTextChangedListener(w);

        findViewById(R.id.reset_fee).setOnClickListener(v -> fee.setText(Calc.plain(Calc.DEFAULT_FEE)));

        View pin = findViewById(R.id.pin);
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported()) {
            pin.setOnClickListener(v -> m.requestPinAppWidget(
                    new ComponentName(this, PayoutWidget.class), null, null));
        } else {
            pin.setVisibility(View.GONE);
        }

        tabCalc.setOnClickListener(v -> showTab(false));
        tabLook.setOnClickListener(v -> showTab(true));

        updateBar = findViewById(R.id.update_bar);
        versionText = findViewById(R.id.version_text);
        checkUpdate = findViewById(R.id.check_update);
        versionText.setText("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")");
        updateBar.setOnClickListener(v -> install());
        checkUpdate.setOnClickListener(v -> check(true));

        buildLookControls();
        applyLook();
        showTab(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The widget may have changed the numbers while the app was away.
        loading = true;
        rate.setText(Calc.plain(Calc.rate(p)));
        nights.setText(String.valueOf(Calc.nights(p)));
        fee.setText(Calc.plain(Calc.fee(p)));
        clean.setText(Calc.plain(Calc.clean(p)));
        loading = false;
        lastRecorded = Calc.rate(p);
        refresh();
        updatePreview();
        if (!checkedThisOpen) { checkedThisOpen = true; check(false); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Leaving mid-typing still counts the rate.
        handler.removeCallbacks(recordRate);
        recordRate.run();
    }

    // ---- Updates ----

    /** Look for a newer build. Quietly shows the banner, or reports on the button when asked. */
    private void check(boolean userAsked) {
        if (busy) return;
        busy = true;
        if (userAsked) checkUpdate.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                busy = false;
                if (latest > mine) {
                    updateBar.setVisibility(View.VISIBLE);
                    checkUpdate.setText("Update available · install now");
                    checkUpdate.setOnClickListener(v -> install());
                } else {
                    updateBar.setVisibility(View.GONE);
                    if (userAsked) {
                        checkUpdate.setText(latest < 0 ? "Couldn't reach GitHub · try again"
                                : "You're up to date · check again");
                    }
                }
            });
        }).start();
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            say("Allow Stay Payout to install updates, then come back and tap again");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> say(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; say("Download failed · tap to try again"); });
            }
        }).start();
    }

    private void say(String msg) {
        updateBar.setVisibility(View.VISIBLE);
        updateBar.setText(msg);
        checkUpdate.setText(msg);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            say("Install didn't finish · tap to try again");
        }
    }

    private void showTab(boolean look) {
        lookTab = look;
        pageCalc.setVisibility(look ? View.GONE : View.VISIBLE);
        pageLook.setVisibility(look ? View.VISIBLE : View.GONE);
        styleTabs();
        if (look) updatePreview();
    }

    private void save() {
        p.edit()
                .putFloat("rate", Calc.parse(rate.getText().toString(), 0))
                .putInt("nights", (int) Calc.parse(nights.getText().toString(), 0))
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
        Ui.rateChips(chips, this, p, Calc.rate(p), picked -> rate.setText(Calc.plain(picked)));
    }

    // ---- Look tab ----

    private void buildLookControls() {
        int size = Ui.dp(this, 38);
        int gap = Ui.dp(this, 10);
        for (int i = 0; i < Look.ACCENTS.length; i++) {
            final int idx = i;
            View s = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            s.setOnClickListener(v -> { p.edit().putInt("accentIdx", idx).apply(); lookChanged(); });
            accentRow.addView(s, lp);
        }
        for (int i = 0; i < Look.BGS.length; i++) {
            final int idx = i;
            View s = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            s.setOnClickListener(v -> { p.edit().putInt("bgIdx", idx).apply(); lookChanged(); });
            bgRow.addView(s, lp);
        }
        for (int i = 0; i < Look.RADIUS_NAMES.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(Look.RADIUS_NAMES[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 6));
            t.setOnClickListener(v -> { p.edit().putInt("radiusIdx", idx).apply(); lookChanged(); });
            radiusRow.addView(t, lp);
        }

        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF4C2A85, 0xFF1E3A8A, 0xFF0F172A});
        wall.setCornerRadius(Ui.dp(this, 16));
        previewBox.setBackground(wall);

        opacity.setProgress(Look.opacity(p));
        opacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                opacityVal.setText(v + "%");
                if (!fromUser) return;
                p.edit().putInt("opacity", v).apply();
                updatePreview();
                PayoutWidget.updateAll(MainActivity.this);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        findViewById(R.id.reset_look).setOnClickListener(v -> {
            Look.reset(p);
            opacity.setProgress(Look.opacity(p));
            lookChanged();
        });
    }

    private void lookChanged() {
        applyLook();
        PayoutWidget.updateAll(this);
    }

    private void applyLook() {
        int bg = Look.bg(p);
        int ink = Look.ink(bg);
        int acc = Look.accentOn(Look.accent(p), bg);
        root.setBackgroundColor(bg);
        Ui.window(this, bg);
        Ui.style(root, this, p);
        styleTabs();

        for (int i = 0; i < accentRow.getChildCount(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Look.ACCENTS[i]);
            if (i == Look.accentIdx(p)) g.setStroke(Ui.dp(this, 3), ink);
            accentRow.getChildAt(i).setBackground(g);
        }
        for (int i = 0; i < bgRow.getChildCount(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Look.BGS[i]);
            boolean on = i == Look.bgIdx(p);
            g.setStroke(Ui.dp(this, on ? 3 : 1), on ? acc : Look.line(bg));
            bgRow.getChildAt(i).setBackground(g);
        }
        for (int i = 0; i < radiusRow.getChildCount(); i++) {
            TextView t = (TextView) radiusRow.getChildAt(i);
            Ui.chip(t, this, p, i == Look.radiusIdx(p));
        }
        ColorStateList tint = ColorStateList.valueOf(acc);
        opacity.setProgressTintList(tint);
        opacity.setThumbTintList(tint);
        opacityVal.setText(Look.opacity(p) + "%");

        refresh();
        updatePreview();
    }

    private void styleTabs() {
        int bg = Look.bg(p);
        for (TextView t : new TextView[]{tabCalc, tabLook}) {
            boolean on = (t == tabLook) == lookTab;
            t.setBackground(on ? Ui.round(this, Look.chip(bg), 22, 0) : null);
            t.setTextColor(on ? Look.ink(bg) : Look.mute(bg));
            t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void updatePreview() {
        if (previewBox == null) return;
        previewBox.removeAllViews();
        try {
            View w = PayoutWidget.build(this).apply(this, previewBox);
            previewBox.addView(w, new FrameLayout.LayoutParams(
                    Ui.dp(this, 220), Ui.dp(this, 170), Gravity.CENTER));
            View shield = new View(this); // the preview is for looking, not tapping
            shield.setClickable(true);
            previewBox.addView(shield, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException e) {
            // A preview problem must never take the app down.
        }
    }
}
