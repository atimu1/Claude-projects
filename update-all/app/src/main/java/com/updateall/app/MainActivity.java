package com.updateall.app;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    static final String UPDATE_ALL = "com.updateall.app.UPDATE_ALL";
    private static final int GREEN = 0xFF3FA36B, RED = 0xFFD9534F;

    private Look look;
    private int ink, muted, card, accent;
    private LinearLayout col, rows, setupBox;
    private TextView status, note, selfUpdate;
    private Button mainButton;

    private final Shizuku.OnRequestPermissionResultListener permListener = (code, result) ->
            runOnUiThread(this::reloadSetup);

    static Intent updateAllIntent(Context c) {
        return new Intent(c, MainActivity.class).setAction(UPDATE_ALL)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        look = new Look(this);
        int bg = look.appBg();
        boolean seeThrough = look.appOpacity() < 70;
        ink = seeThrough ? 0xFFFFFFFF : Look.ink(bg);
        muted = seeThrough ? 0xFFE6E9EC : Look.muted(bg);
        card = (ink & 0x00FFFFFF) | 0x22000000;
        accent = look.accent();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(look.appBgWithAlpha());
        scroll.setFitsSystemWindows(true);
        getWindow().setStatusBarColor(look.appBgWithAlpha());
        getWindow().setNavigationBarColor(look.appBgWithAlpha());
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);

        col.addView(text("Update All", 26, ink, true));
        status = text("", 18, ink, true);
        status.setPadding(0, dp(14), 0, 0);
        col.addView(status);
        note = text("", 13, muted, false);
        note.setPadding(0, dp(4), 0, 0);
        col.addView(note);
        mainButton = new Button(this);
        mainButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        mainButton.setAllCaps(false);
        mainButton.setTextColor(Look.ink(accent));
        mainButton.setBackground(round(accent, 14));
        mainButton.setOnClickListener(v -> start(true, null));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(60));
        lp.topMargin = dp(12);
        col.addView(mainButton, lp);

        section("Your apps");
        rows = box();

        section("Automatic");
        Switch auto = new Switch(this);
        auto.setText("Update by itself while the phone is idle");
        auto.setTextColor(ink);
        auto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        auto.setChecked(Apps.auto(this));
        auto.setOnCheckedChangeListener((v, on) -> {
            Apps.prefs(this).edit().putBoolean("auto", on).commit();
            UpdateJob.schedule(this);
        });
        col.addView(auto, new LinearLayout.LayoutParams(-1, dp(48)));

        section("Setup");
        setupBox = box();

        section("Colors");
        col.addView(text("App background", 14, ink, true));
        col.addView(colorSlider("app_bg", look.appBg()));
        col.addView(slider("App see-through", "app_opacity", look.appOpacity(), true));
        col.addView(text("Accent", 14, ink, true));
        col.addView(colorSlider("accent", look.accent()));
        col.addView(text("Widget background", 14, ink, true));
        col.addView(colorSlider("widget_bg", look.widgetBg()));
        col.addView(slider("Widget see-through", "widget_opacity", look.widgetOpacity(), false));

        section("Add to Home screen");
        col.addView(button("Add widget to Home screen", v -> pinWidget()));
        col.addView(button("Add Update all shortcut to Home screen", v -> pinShortcut()));

        section("This app");
        PackageInfo me = Apps.info(this, getPackageName());
        col.addView(text("Installed: version " + me.versionName + " (build " + me.getLongVersionCode() + ")",
                13, muted, false));
        selfUpdate = text("", 15, accent, true);
        selfUpdate.setPadding(0, dp(10), 0, dp(10));
        selfUpdate.setOnClickListener(v -> start(Apps.hasUpdate(this, getPackageName()), getPackageName()));
        col.addView(selfUpdate);

        Shizuku.addRequestPermissionResultListener(permListener);
        UpdateJob.schedule(this);
        if (Build.VERSION.SDK_INT >= 33 && b == null
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 5);
        }
        // Not again when only the colors changed and the screen was redrawn.
        if (b == null) start(UPDATE_ALL.equals(getIntent().getAction()), null);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (UPDATE_ALL.equals(i.getAction())) start(true, null);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Engine.screen = this;
        Engine.listener = () -> runOnUiThread(this::show);
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
        reloadSetup();
    }

    @Override
    protected void onStop() {
        if (Engine.screen == this) { Engine.screen = null; Engine.listener = null; }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener);
        super.onDestroy();
    }

    private void start(boolean install, String only) {
        if (Engine.running()) return;
        new Thread(() -> Engine.run(this, install, only, true)).start();
    }

    private void show() {
        if (isFinishing()) return;
        boolean running = Engine.running();
        int n = Apps.updates(this);
        long at = Apps.checked(this);
        status.setText(running ? Engine.status : at == 0 ? "Not checked yet"
                : n == 0 ? "All up to date" : n == 1 ? "1 update ready" : n + " updates ready");
        status.setTextColor(n > 0 || running ? accent : ink);
        note.setText(Apps.prefs(this).getBoolean("offline", false) ? "Couldn't reach GitHub"
                : at == 0 ? "" : "Checked " + DateUtils.getRelativeTimeSpanString(at,
                        System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        mainButton.setEnabled(!running);
        mainButton.setAlpha(running ? 0.5f : 1f);
        mainButton.setText(running ? "Working…" : n == 0 ? "Check again" : n == 1 ? "Update 1 app" : "Update all " + n);

        rows.removeAllViews();
        for (Apps.App a : Apps.list(this)) rows.addView(row(a));
        selfUpdate.setText(running ? "Checking…" : Apps.hasUpdate(this, getPackageName())
                ? "Update available · install now" : "Check for update");
    }

    private View row(Apps.App a) {
        PackageInfo i = Apps.info(this, a.pkg);
        boolean update = Apps.hasUpdate(this, a.pkg);
        String problem = Apps.problem(this, a.pkg);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(14), dp(11), dp(14), dp(11));
        r.setBackground(round(card, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        r.setLayoutParams(lp);
        r.addView(text(Apps.label(this, a), 16, i == null ? muted : ink, true));
        r.addView(text(i == null ? "Not on this phone · tap to install"
                        : "Version " + i.versionName + (update ? " · update ready" : ""),
                13, update ? accent : muted, false));
        if (!problem.isEmpty() && (update || i == null)) r.addView(text(problem, 13, RED, false));
        if (update || i == null) r.setOnClickListener(v -> start(true, a.pkg));
        return r;
    }

    private void reloadSetup() {
        new Thread(() -> {
            Shell.State st = Shell.state(this, 1500);
            runOnUiThread(() -> { if (!isFinishing()) showSetup(st); });
        }).start();
    }

    private void showSetup(Shell.State st) {
        setupBox.removeAllViews();
        switch (st) {
            case NOT_INSTALLED:
                setupBox.addView(text("Install Shizuku (free) so updates never need a confirmation.", 14, ink, false));
                setupBox.addView(button("Get Shizuku", v -> open("market://details?id=" + Shell.PKG,
                        "https://play.google.com/store/apps/details?id=" + Shell.PKG)));
                break;
            case NOT_RUNNING:
                setupBox.addView(text("Shizuku isn't running (it stops after a restart). Without it, "
                        + "Android may ask you to confirm an app.", 14, ink, false));
                setupBox.addView(button("Open Shizuku", v -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage(Shell.PKG);
                    if (i != null) startActivity(i);
                }));
                break;
            case NO_PERMISSION:
                setupBox.addView(text("Shizuku is running. Let Update All use it:", 14, ink, false));
                setupBox.addView(button("Allow in Shizuku", v -> {
                    try { Shizuku.requestPermission(1); } catch (RuntimeException e) { reloadSetup(); }
                }));
                break;
            default:
                setupBox.addView(text("✓ Shizuku is running and allowed", 15, GREEN, true));
        }
        if (getPackageManager().canRequestPackageInstalls()) {
            setupBox.addView(text("✓ Allowed to install apps", 15, GREEN, true));
        } else {
            setupBox.addView(button("Allow installs (backup for when Shizuku is off)", v ->
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())))));
        }
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
            setupBox.addView(text("✓ Allowed to work in the background", 15, GREEN, true));
        } else {
            setupBox.addView(button("Allow background work", v -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }));
        }
    }

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported()
                || !m.requestPinAppWidget(new ComponentName(this, UpdateWidget.class), null, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Long-press the Home screen → "
                    + "Widgets → Update All", Toast.LENGTH_LONG).show();
        }
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "update-pinned")
                .setShortLabel("Update all")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(updateAllIntent(this))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Long-press the app icon → "
                    + "Update all", Toast.LENGTH_LONG).show();
        }
    }

    private void open(String first, String fallback) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(first)));
        } catch (RuntimeException e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback)));
        }
    }

    // ---- colors

    /** One slider for the whole color range (no color circles); saves when the finger lifts. */
    private View colorSlider(String key, int current) {
        int[] picked = {current};
        SeekBar sb = ColorSlider.make(this, current, c -> picked[0] = c, () -> {
            look.set(key, picked[0]);
            UpdateWidget.updateAll(this);
            recreate();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        lp.setMargins(0, dp(8), 0, dp(14));
        sb.setLayoutParams(lp);
        return sb;
    }

    private View slider(String label, String key, int value, boolean app) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, dp(14));
        TextView t = text("", 14, ink, false);
        box.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(100 - value);
        t.setText(label + ": " + (100 - value) + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                t.setText(label + ": " + v + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                // Keep the app at least a little solid so it stays usable.
                look.set(key, Math.max(app ? 15 : 0, 100 - s.getProgress()));
                UpdateWidget.updateAll(MainActivity.this);
                if (app) recreate();
            }
        });
        box.addView(sb);
        return box;
    }

    // ---- small view helpers

    private LinearLayout box() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        col.addView(l);
        return l;
    }

    private void section(String title) {
        TextView t = text(title, 13, accent, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(8));
        col.addView(t);
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackground(round(card, 12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (look.appOpacity() < 70) t.setShadowLayer(4, 0, 1, 0xAA000000);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
