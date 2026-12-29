package com.chinesereader.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.text.InputType;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Home screen app for the Chinese story reader. The reader itself is the live web app on
 * claude.ai, opened in a Chrome tab, so every change to it shows up here right away.
 * This screen adds the app icon, auto-open, and an Update button for the Android app itself.
 */
public class MainActivity extends Activity {
    static final String READER_URL = "https://claude.ai/artifact/EXEmVW6cpRBsFUimoDkgeb";
    static final int BAND = 0xFF24206E, ACC = 0xFF3A35D8, HI = 0xFFFFB000, INK = 0xFF15161C, MUT = 0xFF636678, CARD = 0xFFF4F4F8;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView status, versionText;
    private Button updateBtn;
    private boolean busy, opened;
    private Runnable pendingOpen;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("reader", MODE_PRIVATE);
        getWindow().setStatusBarColor(BAND);
        build();
        boolean fresh = saved == null && Intent.ACTION_MAIN.equals(getIntent().getAction());
        if (fresh && prefs.getBoolean("auto", true)) {
            // Give the update check a moment; open the reader unless an update turns up.
            say("Opening the reader…");
            pendingOpen = () -> { pendingOpen = null; openReader(); };
            ui.postDelayed(pendingOpen, 2500);
        }
        check(false);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(fg);
        b.setBackground(round(bg, 14));
        b.setMinHeight(dp(56));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        rootView = root;

        LinearLayout band = new LinearLayout(this);
        band.setOrientation(LinearLayout.VERTICAL);
        band.setBackgroundColor(BAND);
        band.setPadding(dp(20), dp(28), dp(20), dp(26));
        TextView big = text("读读", 48, Color.WHITE, true);
        band.addView(big);
        band.addView(text("Chinese Reader", 24, Color.WHITE, true));
        TextView sub = text("Stories, words, quizzes and speaking practice", 15, 0xDDFFFFFF, false);
        sub.setPadding(0, dp(4), 0, 0);
        band.addView(sub);
        root.addView(band);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(12), dp(20), dp(28));

        Button open = button("▶  Open the reader", ACC, Color.WHITE);
        accentButtons.add(open);
        open.setOnClickListener(v -> openReader());
        body.addView(open);

        status = text("", 15, INK, false);
        status.setPadding(0, dp(14), 0, 0);
        body.addView(status);

        updateBtn = button("Update the app", HI, INK);
        updateBtn.setVisibility(View.GONE);
        updateBtn.setOnClickListener(v -> install());
        body.addView(updateBtn);

        Button checkBtn = button("Check for updates", CARD, INK);
        checkBtn.setOnClickListener(v -> check(true));
        body.addView(checkBtn);

        versionText = text("", 13, MUT, false);
        versionText.setPadding(0, dp(8), 0, 0);
        versionText.setText("Installed: version " + Updater.versionName(this) + " (build " + Updater.currentVersion(this) + ")");
        body.addView(versionText);

        Switch auto = new Switch(this);
        auto.setText("Open the reader as soon as the app starts");
        auto.setTextSize(15);
        auto.setTextColor(INK);
        auto.setChecked(prefs.getBoolean("auto", true));
        auto.setPadding(0, dp(18), 0, dp(6));
        auto.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("auto", on).apply());
        body.addView(auto);

        TextView note = text("The reader itself is always the newest version: changes to it show up the next time you open it. "
                + "The Update button is for this Android app.\n\n"
                + "First time? The reader opens in Chrome. Sign in to claude.ai there once and it stays signed in.", 14, MUT, false);
        note.setPadding(dp(14), dp(12), dp(14), dp(12));
        note.setBackground(round(CARD, 14));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(16);
        note.setLayoutParams(nlp);
        body.addView(note);

        watchSection(body);
        lookSection(body);

        Button shortcut = button("➕  Add home screen shortcut", CARD, INK);
        shortcut.setOnClickListener(v -> pinShortcut());
        body.addView(shortcut);

        root.addView(body);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
        applyLook();
    }

    // ---------------- Galaxy Watch ----------------
    private EditText keyIn, wordsIn;
    private TextView watchStatus;
    private LinearLayout rootView;

    private TextView header(String s) {
        TextView t = text(s, 20, INK, true);
        t.setPadding(0, dp(26), 0, dp(2));
        return t;
    }

    private EditText field(String hint, boolean secret, int lines) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(INK);
        e.setHintTextColor(MUT);
        e.setBackground(round(CARD, 12));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else { e.setMinLines(lines); e.setGravity(Gravity.TOP | Gravity.START); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private void watchSection(LinearLayout body) {
        body.addView(header("Galaxy Watch"));
        body.addView(text("Word reminders, a word tile, instant offline lookups and spoken conversation practice on your watch.", 14, MUT, false));
        keyIn = field(prefs.getString("gkey", "").isEmpty() ? "Gemini API key (from aistudio.google.com)" : "Gemini key saved ✓ (type to replace)", true, 1);
        body.addView(keyIn);
        wordsIn = field("Words to learn: paste from the reader (Words → Copy for watch), or one word per line", false, 4);
        body.addView(wordsIn);
        Button send = button("⌚  Send to watch", ACC, Color.WHITE);
        accentButtons.add(send);
        send.setOnClickListener(v -> sendToWatch());
        body.addView(send);
        watchStatus = text("", 14, INK, false);
        watchStatus.setPadding(0, dp(8), 0, 0);
        body.addView(watchStatus);
        Button get = button("Get the watch app", CARD, INK);
        get.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.BASE + "ChineseReaderWatch.apk"))); }
            catch (ActivityNotFoundException e) { watchStatus.setText("No browser found."); }
            watchStatus.setText("Don't tap the downloaded file on your phone: it's for the watch. First install: use the free Wear Installer 2 app (Play Store) with Wireless debugging turned on "
                    + "in the watch's Developer options, and pick the downloaded ChineseReaderWatch.apk. After that, "
                    + "the watch app updates itself from its Settings screen.");
        });
        body.addView(get);
    }

    private void sendToWatch() {
        String key = keyIn.getText().toString().trim();
        if (!key.isEmpty()) prefs.edit().putString("gkey", key).apply();
        key = prefs.getString("gkey", "");
        org.json.JSONArray words = Wear.parseWords(wordsIn.getText().toString());
        watchStatus.setText("Sending…");
        final String k = key;
        new Thread(() -> {
            String msg = Wear.send(this, k, words);
            runOnUiThread(() -> {
                watchStatus.setText(msg);
                if (msg.startsWith("Sent")) { keyIn.setText(""); keyIn.setHint("Gemini key saved ✓ (type to replace)"); wordsIn.setText(""); }
            });
        }).start();
    }

    // ---------------- Look (sliders only) ----------------
    private void lookSection(LinearLayout body) {
        body.addView(header("Colors"));
        TextView a = text("Accent", 14, MUT, false);
        a.setPadding(0, dp(8), 0, dp(4));
        body.addView(a);
        body.addView(ColorSlider.make(this, prefs.getInt("acc", ACC), c -> { prefs.edit().putInt("acc", c).apply(); applyLook(); }, null));
        TextView o = text("See-through background", 14, MUT, false);
        o.setPadding(0, dp(14), 0, dp(4));
        body.addView(o);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(100 - prefs.getInt("bgop", 100));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean u) { if (u) { prefs.edit().putInt("bgop", 100 - v).apply(); applyLook(); } }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        body.addView(sb);
    }

    private final java.util.List<Button> accentButtons = new java.util.ArrayList<>();

    private void applyLook() {
        int op = prefs.getInt("bgop", 100);
        int a = Math.round(op * 255 / 100f);
        if (rootView != null) rootView.setBackgroundColor((a << 24) | 0xFFFFFF);
        int acc = prefs.getInt("acc", ACC);
        for (Button b : accentButtons) b.setBackground(round(acc, 14));
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { say("Your home screen doesn't support adding shortcuts."); return; }
        Intent open = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
        ShortcutInfo info = new ShortcutInfo.Builder(this, "reader")
                .setShortLabel("Chinese Reader")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(open)
                .build();
        sm.requestPinShortcut(info, null);
    }

    private void say(String s) { status.setText(s); }

    private void cancelAutoOpen() {
        if (pendingOpen != null) { ui.removeCallbacks(pendingOpen); pendingOpen = null; }
    }

    /** Opens the live web app in a Chrome Custom Tab (Chrome keeps the claude.ai sign-in). */
    private void openReader() {
        cancelAutoOpen();
        Uri uri = Uri.parse(READER_URL);
        Intent i = new Intent(Intent.ACTION_VIEW, uri);
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        i.putExtras(extras);
        i.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", BAND);
        i.putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true);
        i.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        if (installed("com.android.chrome")) i.setPackage("com.android.chrome");
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
            catch (ActivityNotFoundException e2) { say("No browser found to open the reader"); return; }
        }
        opened = true;
        if (updateBtn.getVisibility() != View.VISIBLE) say("");
    }

    private boolean installed(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private void check(boolean manual) {
        if (busy) return;
        busy = true;
        if (manual) say("Checking for updates…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                busy = false;
                if (latest > mine) {
                    cancelAutoOpen();
                    updateBtn.setVisibility(View.VISIBLE);
                    updateBtn.setText("Update the app (build " + latest + ")");
                    say("A new version of the app is ready.");
                } else if (latest < 0) {
                    if (manual) say("Couldn't reach the update server. Check your connection.");
                } else {
                    updateBtn.setVisibility(View.GONE);
                    if (manual) say("You have the latest version.");
                    if (pendingOpen != null) { cancelAutoOpen(); openReader(); }
                }
            });
        }).start();
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            say("Allow Chinese Reader to install updates, then come back and tap Update again.");
            return;
        }
        busy = true;
        say("Downloading…");
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> say(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; say("Download failed. Tap Update to try again."); });
            }
        }).start();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @SuppressWarnings("deprecation")
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            say("Update didn't install. Tap Update to try again.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (opened && !busy) check(false);
    }

    @Override
    protected void onDestroy() {
        cancelAutoOpen();
        super.onDestroy();
    }
}
