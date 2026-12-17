package com.feedguard.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Setup and settings: turn the guard on, set the story limit, choose what to hide. */
public class MainActivity extends Activity {
    private static final int INK = 0xFF1F2933, PAPER = 0xFFF5F1E8, MUTED = 0xFF5B6670, ACCENT = 0xFFE4572E;

    private Prefs prefs;
    private LinearLayout col;
    private TextView status, limitValue, watched, updateText;
    private Button turnOn;
    private boolean checkedThisOpen, busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        getWindow().setStatusBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(PAPER);
        sv.setFitsSystemWindows(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(40));
        sv.addView(col);
        setContentView(sv);

        TextView h = text("Feed Guard", 28, INK, true);
        col.addView(h);
        col.addView(text("Hides the Instagram and Facebook feeds and stops stories after your daily limit.",
                15, MUTED, false));

        // ---- On / off
        status = text("", 17, INK, true);
        status.setPadding(0, dp(20), 0, dp(4));
        col.addView(status);
        turnOn = button("Turn on in Accessibility settings", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(turnOn);
        col.addView(text("In that list, tap Feed Guard (it may be under \"Downloaded apps\" or "
                + "\"Installed apps\") and switch it on. If the switch is greyed out, tap the button "
                + "below, then the ⋮ menu at the top right, then \"Allow restricted settings\", and try again.",
                13, MUTED, false));
        col.addView(button("Open Feed Guard's App info", v -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        // ---- Stories
        section("Stories");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = text("Stories per day", 16, INK, false);
        row.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(small("−", v -> { prefs.setLimit(prefs.limit() - 1); refresh(); }));
        limitValue = text("", 20, INK, true);
        limitValue.setGravity(Gravity.CENTER);
        row.addView(limitValue, new LinearLayout.LayoutParams(dp(52), -2));
        row.addView(small("+", v -> { prefs.setLimit(prefs.limit() + 1); refresh(); }));
        col.addView(row);
        watched = text("", 14, MUTED, false);
        col.addView(watched);
        col.addView(text("A story here means one person's or page's story, however many slides it has. "
                + "Ads don't count. Rewatching someone you already saw today doesn't count again. "
                + "Resets at midnight.", 13, MUTED, false));

        // ---- What to hide
        section("Instagram");
        toggle("Home feed (the stories row stays visible)", Prefs.IG_HOME);
        toggle("Reels", Prefs.IG_REELS);
        toggle("Explore (search still works)", Prefs.IG_EXPLORE);
        toggle("Let a reel sent to me in messages play", Prefs.IG_DM_REELS);
        section("Facebook");
        toggle("Home feed (the stories row stays visible)", Prefs.FB_HOME);
        toggle("Video / Reels tab", Prefs.FB_VIDEO);

        // ---- Screen report
        section("If something isn't hidden right");
        col.addView(text("Instagram and Facebook change their screens often. Open the screen that's wrong, "
                + "come back here, copy its report and send it to Claude to fix the rules. The report "
                + "includes names and text that were on that screen.", 13, MUTED, false));
        col.addView(button("Copy last Instagram screen report", v -> copyReport(GuardService.lastIg,
                GuardService.lastIgVerdict, "Instagram")));
        col.addView(button("Copy last Facebook screen report", v -> copyReport(GuardService.lastFb,
                GuardService.lastFbVerdict, "Facebook")));

        // ---- Updates
        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")", 13, MUTED, false));
        Button upd = button("Check for update", v -> check(true));
        updateText = upd;
        col.addView(upd);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (!checkedThisOpen) { checkedThisOpen = true; check(false); }
    }

    private void refresh() {
        boolean on = serviceEnabled();
        status.setText(on ? "● Guard is on" : "● Guard is off");
        status.setTextColor(on ? 0xFF2E7D4F : ACCENT);
        turnOn.setText(on ? "Accessibility settings" : "Turn on in Accessibility settings");
        limitValue.setText(String.valueOf(prefs.limit()));
        watched.setText("Watched today: " + prefs.watchedToday() + " · left: " + prefs.leftToday());
    }

    private boolean serviceEnabled() {
        String list = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName me = new ComponentName(this, GuardService.class);
        TextUtils.SimpleStringSplitter sp = new TextUtils.SimpleStringSplitter(':');
        sp.setString(list);
        for (String s : sp) {
            ComponentName c = ComponentName.unflattenFromString(s);
            if (me.equals(c)) return true;
        }
        return false;
    }

    private void copyReport(Snap s, String verdict, String app) {
        if (s == null) {
            Toast.makeText(this, "Nothing yet: open " + app + " with the guard on first", Toast.LENGTH_LONG).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Feed Guard report", s.report(verdict)));
        Toast.makeText(this, app + " report copied", Toast.LENGTH_SHORT).show();
    }

    // ---- updates (same flow as Stay Payout)

    private void check(boolean userAsked) {
        if (busy) return;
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
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Feed Guard to install updates, then tap again");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> updateText.setText(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; updateText.setText("Download failed · tap to try again"); });
            }
        }).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            updateText.setText("Install didn't finish · tap to try again");
        }
    }

    // ---- small view helpers

    private void section(String title) {
        TextView t = text(title, 13, ACCENT, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(6));
        col.addView(t);
    }

    private void toggle(String label, String key) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        s.setTextColor(INK);
        s.setChecked(prefs.on(key));
        s.setPadding(0, dp(10), 0, dp(10));
        s.setOnCheckedChangeListener((v, on) -> prefs.set(key, on));
        col.addView(s);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(PAPER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(INK);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.setMargins(0, dp(8), 0, dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private Button small(String label, View.OnClickListener l) {
        Button b = button(label, l);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
