package com.fivegswitch.app;

import android.app.Activity;
import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int GREEN = 0xFF3FA36B, RED = 0xFFD9534F;

    private Look look;
    private int ink, muted, card, accent;
    private LinearLayout col, setupBox;
    private TextView status, note, updateText;
    private Button mainButton;
    private boolean busy, updating;

    private final Shizuku.OnRequestPermissionResultListener permListener = (code, result) ->
            runOnUiThread(this::reload);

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
        getWindow().setStatusBarColor(look.appBgWithAlpha());
        getWindow().setNavigationBarColor(look.appBgWithAlpha());
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(36), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);

        col.addView(text("5G Switch", 26, ink, true));
        TextView sub = text("One tap switches mobile data between 5G and 4G LTE.", 14, muted, false);
        sub.setPadding(0, dp(6), 0, dp(18));
        col.addView(sub);

        status = text("", 20, ink, true);
        col.addView(status);
        note = text("", 13, muted, false);
        note.setPadding(0, dp(4), 0, 0);
        note.setTextIsSelectable(true);
        col.addView(note);
        mainButton = new Button(this);
        mainButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        mainButton.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(60));
        lp.topMargin = dp(12);
        col.addView(mainButton, lp);
        mainButton.setOnClickListener(v -> flip());

        section("Setup");
        setupBox = new LinearLayout(this);
        setupBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(setupBox);

        section("Quick ways to switch");
        col.addView(text("• Quick Settings tile \"5G\" (or edit your tiles)\n"
                + "• Home Screen widget: long-press the Home Screen → Widgets → 5G Switch\n"
                + "• Long-press this app's icon → Switch 5G / 4G\n"
                + "• Buttons to add the tile, widget and shortcut are under Add to Home screen",
                14, muted, false));
        col.addView(button("Open the phone's mobile network settings", v -> openNetworkSettings()));
        TextView honor = text("This switch and Honor's own \"Enable 5G\" setting both have to allow 5G. "
                + "If the tile says \"Blocked elsewhere\", turn Enable 5G on in Settings.", 13, muted, false);
        honor.setPadding(0, dp(10), 0, 0);
        col.addView(honor);

        section("Appearance");
        col.addView(text("App background", 14, ink, true));
        col.addView(swatches("app_bg", Look.BG, look.appBg()));
        col.addView(slider("App see-through", "app_opacity", look.appOpacity(), true));
        col.addView(text("Accent", 14, ink, true));
        col.addView(swatches("accent", Look.ACCENT, look.accent()));
        col.addView(text("Widget background", 14, ink, true));
        col.addView(swatches("widget_bg", Look.BG, look.widgetBg()));
        col.addView(slider("Widget see-through", "widget_opacity", look.widgetOpacity(), false));

        section("Add to Home screen");
        col.addView(button("Add 5G / 4G widget to Home screen", v -> pinWidget()));
        col.addView(button("Add 5G / 4G shortcut to Home screen", v -> pinShortcut()));
        if (Build.VERSION.SDK_INT >= 33) {
            col.addView(button("Add tile to swipe-down menu", v -> addTile()));
        }

        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")", 13, muted, false));
        updateText = text("Check for update", 15, accent, true);
        updateText.setPadding(0, dp(10), 0, dp(10));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);

        Shizuku.addRequestPermissionResultListener(permListener);
        onNewIntent(getIntent());
        check(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener);
        super.onDestroy();
    }

    private void flip() {
        if (busy) return;
        busy = true;
        mainButton.setText("Switching…");
        new Thread(() -> {
            String msg = Net.toggle(this);
            runOnUiThread(() -> {
                busy = false;
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                reload();
            });
        }).start();
    }

    private void showMain(String problem) {
        String mode = Net.mode(this);
        boolean on = "5g".equals(mode);
        status.setText(mode.isEmpty() ? "Not read yet" : on ? "5G is ON" : "4G only (5G off)");
        status.setTextColor(on ? accent : ink);
        if (problem == null && !Net.lastError(this).isEmpty()) problem = Net.lastError(this);
        if (problem != null) {
            note.setText(problem);
            note.setTextColor(RED);
        } else if (on && Net.blocked(this)) {
            note.setText("Allowed here, but blocked by another setting (check Enable 5G in Settings)");
            note.setTextColor(RED);
        } else {
            note.setText("For the SIM used for mobile data");
            note.setTextColor(muted);
        }
        if (!busy) mainButton.setText(mode.isEmpty() ? "Switch 5G / 4G" : on ? "Switch to 4G" : "Switch to 5G");
        mainButton.setTextColor(Look.ink(accent));
        mainButton.setBackground(round(accent, 14));
    }

    /** Re-reads Shizuku's state and the current setting. */
    private void reload() {
        showMain(null);
        new Thread(() -> {
            Net.State st = Net.state(this, 1500);
            String problem = st == Net.State.READY ? Net.read(this, 0) : null;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                showMain(problem);
                showSetup(st);
            });
        }).start();
    }

    private void showSetup(Net.State st) {
        setupBox.removeAllViews();
        switch (st) {
            case NOT_INSTALLED:
                setupBox.addView(text("Install Shizuku (free). It lets this app change a setting "
                        + "Android keeps for system apps.", 14, ink, false));
                setupBox.addView(button("Get Shizuku", v -> open(
                        "market://details?id=" + Net.SHIZUKU_PKG,
                        "https://play.google.com/store/apps/details?id=" + Net.SHIZUKU_PKG)));
                break;
            case NOT_RUNNING:
                setupBox.addView(text("Shizuku isn't running. Open it and start it with Wireless "
                        + "debugging. It needs starting again after each restart.", 14, ink, false));
                setupBox.addView(button("Open Shizuku", v -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage(Net.SHIZUKU_PKG);
                    if (i != null) startActivity(i);
                }));
                break;
            case NO_PERMISSION:
                setupBox.addView(text("Shizuku is running. Let 5G Switch use it:", 14, ink, false));
                setupBox.addView(button("Allow in Shizuku", v -> {
                    try { Shizuku.requestPermission(1); } catch (RuntimeException e) { reload(); }
                }));
                break;
            default:
                setupBox.addView(text("✓ Shizuku is running and allowed", 15, GREEN, true));
        }
    }

    private void addTile() {
        StatusBarManager sbm = getSystemService(StatusBarManager.class);
        sbm.requestAddTileService(new ComponentName(this, NetTile.class), "5G",
                Icon.createWithResource(this, R.drawable.ic_tile), getMainExecutor(), r -> { });
    }

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported()
                || !m.requestPinAppWidget(new ComponentName(this, NetWidget.class), null, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Long-press the Home screen → "
                    + "Widgets → 5G Switch", Toast.LENGTH_LONG).show();
        }
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "toggle-pinned")
                .setShortLabel("5G / 4G")
                .setLongLabel("Switch 5G / 4G")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(Net.toggleIntent(this))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Long-press the app icon → "
                    + "Switch 5G / 4G", Toast.LENGTH_LONG).show();
        }
    }

    private void openNetworkSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private void open(String first, String fallback) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(first)));
        } catch (RuntimeException e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback)));
        }
    }

    // ---- appearance

    private View swatches(String key, int[] colors, int current) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(8), 0, dp(14));
        for (int c : colors) {
            View s = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            g.setStroke(dp(c == current ? 3 : 1), c == current ? ink : (muted & 0x00FFFFFF) | 0x66000000);
            s.setBackground(g);
            s.setContentDescription(c == current ? "Selected color" : "Color");
            s.setOnClickListener(v -> {
                look.set(key, c);
                Net.refresh(this);
                recreate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
            lp.rightMargin = dp(10);
            row.addView(s, lp);
        }
        hs.addView(row);
        return hs;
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
                Net.refresh(MainActivity.this);
                if (app) recreate();
            }
        });
        box.addView(sb);
        return box;
    }

    // ---- updates (same flow as the other apps)

    private void check(boolean userAsked) {
        if (updating) return;
        if (userAsked) updateText.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest > mine) {
                    updateText.setText("Update available · install now");
                    updateText.setOnClickListener(v -> install());
                } else if (userAsked) {
                    updateText.setText(latest < 0 ? "Couldn't reach GitHub · try again"
                            : "You're up to date · check again");
                }
            });
        }).start();
    }

    private void install() {
        if (updating) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow 5G Switch to install updates, then tap again");
            return;
        }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> updateText.setText(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { updating = false; updateText.setText("Download failed · tap to try again"); });
            }
        }).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i == null || !Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            updateText.setText("Install didn't finish · tap to try again");
        }
    }

    // ---- small view helpers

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
