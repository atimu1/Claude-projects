package com.overlayswitch.app;

import android.Manifest;
import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Set;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int INK = 0xFFF2F4F5, MUTED = 0xFF9AA5AE, ACCENT = 0xFF4FB3A9,
            CARD = 0xFF222830, RED = 0xFFD9534F, GREEN = 0xFF3FA36B;

    private LinearLayout col, setupBox, appsBox;
    private TextView status, updateText;
    private Button mainButton;
    private boolean busy, updating;

    private final Shizuku.OnRequestPermissionResultListener permListener = (code, result) ->
            runOnUiThread(this::reload);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(36), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);

        TextView title = text("Overlay Switch", 26, INK, true);
        col.addView(title);
        TextView sub = text("Pauses every app that draws over the screen, so Chrome and other apps "
                + "accept your taps on permission prompts. Tap again to put them all back.", 14, MUTED, false);
        sub.setPadding(0, dp(6), 0, dp(18));
        col.addView(sub);

        status = text("", 18, INK, true);
        col.addView(status);
        mainButton = new Button(this);
        mainButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        mainButton.setAllCaps(false);
        mainButton.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(60));
        lp.topMargin = dp(12);
        col.addView(mainButton, lp);
        mainButton.setOnClickListener(v -> flip());

        section("Setup");
        setupBox = new LinearLayout(this);
        setupBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(setupBox);

        section("Quick ways to flip it");
        col.addView(text("• Quick Settings tile \"Overlays\" (button below, or edit your tiles)\n"
                + "• Home Screen widget: long-press the Home Screen → Widgets → Overlay Switch\n"
                + "• Long-press this app's icon → Toggle overlays\n"
                + "• While overlays are off, the notification turns them back on", 14, MUTED, false));
        if (Build.VERSION.SDK_INT >= 33) {
            col.addView(button("Add tile to Quick Settings", v -> addTile()));
        }

        section("Apps that can draw over the screen");
        col.addView(text("Unticked apps are never touched.", 13, MUTED, false));
        appsBox = new LinearLayout(this);
        appsBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(appsBox);

        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")", 13, MUTED, false));
        updateText = text("Check for update", 15, ACCENT, true);
        updateText.setPadding(0, dp(10), 0, dp(10));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);

        Shizuku.addRequestPermissionResultListener(permListener);
        if (Ovl.needsNotificationPermission(this)) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 5);
        }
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
        mainButton.setText("Working…");
        new Thread(() -> {
            String msg = Ovl.toggle(this);
            runOnUiThread(() -> {
                busy = false;
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                reload();
            });
        }).start();
    }

    private void showMain() {
        boolean off = Ovl.isOff(this);
        int n = Ovl.pausedCount(this);
        status.setText(off ? "Overlays are OFF (" + n + (n == 1 ? " app" : " apps") + " paused)"
                : "Overlays are ON (normal)");
        status.setTextColor(off ? RED : INK);
        mainButton.setText(off ? "Turn overlays back on" : "Turn overlays off");
        mainButton.setBackground(round(off ? GREEN : RED, 14));
    }

    /** Re-reads Shizuku's state and the app list. */
    private void reload() {
        showMain();
        new Thread(() -> {
            Ovl.State st = Ovl.state(this, 1500);
            List<Ovl.Entry> apps = Ovl.requesters(this);
            boolean modes = false;
            if (st == Ovl.State.READY) {
                try { Ovl.readModes(apps); modes = true; } catch (Exception ignored) { }
            }
            final boolean haveModes = modes;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                showMain();
                showSetup(st);
                showApps(apps, haveModes);
            });
        }).start();
    }

    private void showSetup(Ovl.State st) {
        setupBox.removeAllViews();
        switch (st) {
            case NOT_INSTALLED:
                setupBox.addView(text("1. Install Shizuku (free). It lets this app use the same "
                        + "command a computer would send over USB debugging.", 14, INK, false));
                setupBox.addView(button("Get Shizuku", v -> open(
                        "market://details?id=" + Ovl.SHIZUKU_PKG,
                        "https://play.google.com/store/apps/details?id=" + Ovl.SHIZUKU_PKG)));
                break;
            case NOT_RUNNING:
                setupBox.addView(text("Shizuku isn't running. Open it and tap Start under "
                        + "\"Start via Wireless debugging\" (first time: pair it, as Shizuku shows). "
                        + "You need to start it again after each restart of the phone.", 14, INK, false));
                setupBox.addView(button("Open Shizuku", v -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage(Ovl.SHIZUKU_PKG);
                    if (i != null) startActivity(i);
                }));
                break;
            case NO_PERMISSION:
                setupBox.addView(text("Shizuku is running. Let Overlay Switch use it:", 14, INK, false));
                setupBox.addView(button("Allow in Shizuku", v -> {
                    try { Shizuku.requestPermission(1); } catch (RuntimeException e) { reload(); }
                }));
                break;
            default:
                TextView ok = text("✓ Shizuku is running and allowed", 15, GREEN, true);
                setupBox.addView(ok);
        }
    }

    private void showApps(List<Ovl.Entry> apps, boolean haveModes) {
        appsBox.removeAllViews();
        if (apps.isEmpty()) {
            appsBox.addView(text("No apps ask for this.", 14, MUTED, false));
            return;
        }
        Set<String> skip = Ovl.skipped(this);
        boolean off = Ovl.isOff(this);
        for (Ovl.Entry e : apps) {
            CheckBox cb = new CheckBox(this);
            String state = !haveModes ? "" : e.allowed() ? "  · allowed" : off ? "  · off" : "  · not allowed";
            cb.setText(e.label + state + "\n" + e.pkg);
            cb.setTextColor(haveModes && e.allowed() ? INK : MUTED);
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            cb.setPadding(dp(6), dp(8), 0, dp(8));
            cb.setChecked(!skip.contains(e.pkg));
            cb.setOnCheckedChangeListener((v, on) -> Ovl.setSkipped(this, e.pkg, !on));
            appsBox.addView(cb);
        }
    }

    private void addTile() {
        StatusBarManager sbm = getSystemService(StatusBarManager.class);
        sbm.requestAddTileService(new ComponentName(this, OverlayTile.class), "Overlays",
                Icon.createWithResource(this, R.drawable.ic_tile), getMainExecutor(), r -> { });
    }

    private void open(String first, String fallback) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(first)));
        } catch (RuntimeException e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback)));
        }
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
            updateText.setText("Allow Overlay Switch to install updates, then tap again");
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
        TextView t = text(title, 13, ACCENT, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(8));
        col.addView(t);
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(INK);
        b.setBackground(round(CARD, 12));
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
