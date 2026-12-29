package com.voicetype.app;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Setup screen: Groq key, microphone, turning the bubble on, and a box to try it in. */
public class MainActivity extends Activity {
    private static final int OK = 0xFF34D399;
    private int INK, MUTED, ACCENT, CARD, FIELD_HINT;

    private Prefs prefs;
    private Look look;
    private ScrollView scroll;
    private LinearLayout col;
    private static final int PAGE_MAIN = 0, PAGE_MODE = 1, PAGE_FX = 2, PAGE_HISTORY = 3, PAGE_SETTINGS = 5;
    private int page;
    private LinearLayout root;
    private TextView pageTitle, status;
    private View dot;
    private final TextView[] tabLabels = new TextView[6];
    private final View[] tabLines = new View[6];
    private History history;
    private boolean updateReady;
    private TextView keyStatus, micStatus, svcStatus;
    private Button micBtn, svcBtn;
    private EditText keyField;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        look = new Look(this);
        int bg = look.appBg();
        INK = Look.ink(bg);
        MUTED = Look.muted(bg);
        ACCENT = look.accent();
        CARD = Look.light(bg) ? 0x14000000 : 0x22FFFFFF;
        FIELD_HINT = Look.light(bg) ? 0x88000000 : 0x88FFFFFF;
        paintWindow();

        history = new History(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(topBar());
        status = text("", 14, INK, true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(10), dp(16), dp(10));
        status.setBackgroundColor(Look.withAlpha(ACCENT, 30));
        status.setVisibility(View.GONE);
        root.addView(status);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(8), dp(20), dp(40));
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        paintWindow();

        showPage(b != null ? b.getInt("page", PAGE_MAIN) : PAGE_MAIN);
        if (b != null) {   // come back to the same spot after a color change redraws the screen
            int y = b.getInt("scrollY", 0);
            scroll.post(() -> scroll.scrollTo(0, y));
        }
        check(false);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", page);
        out.putInt("scrollY", scroll.getScrollY());
    }

    // ---- title and tabs along the top: Main · Modes · FX · History · Update

    private View topBar() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        pageTitle = text("Voice Type", 24, INK, true);
        pageTitle.setPadding(dp(20), dp(16), dp(20), dp(4));
        box.addView(pageTitle);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(8), 0, dp(8), 0);
        String[] names = {"Main", "Modes", "FX", "History", "Update", "⚙"};
        for (int i = 0; i < names.length; i++) {
            int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            android.widget.FrameLayout labelBox = new android.widget.FrameLayout(this);
            TextView label = text(names[i], 13, MUTED, true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(12), 0, dp(10));
            labelBox.addView(label, new android.widget.FrameLayout.LayoutParams(-1, -2));
            if (idx == 4) {   // a dot on Update when a new version is out
                dot = new View(this);
                GradientDrawable dg = new GradientDrawable();
                dg.setShape(GradientDrawable.OVAL);
                dg.setColor(ACCENT);
                dot.setBackground(dg);
                android.widget.FrameLayout.LayoutParams dlp =
                        new android.widget.FrameLayout.LayoutParams(dp(7), dp(7));
                dlp.gravity = Gravity.TOP | Gravity.END;
                dlp.setMargins(0, dp(9), dp(2), 0);
                labelBox.addView(dot, dlp);
                dot.setVisibility(View.GONE);
            }
            tab.addView(labelBox, new LinearLayout.LayoutParams(-1, -2));
            View line = new View(this);
            GradientDrawable lg = new GradientDrawable();
            lg.setCornerRadius(dp(2));
            lg.setColor(ACCENT);
            line.setBackground(lg);
            tab.addView(line, new LinearLayout.LayoutParams(dp(28), dp(3)));
            tabLabels[i] = label;
            tabLines[i] = line;
            tab.setOnClickListener(v -> {
                if (idx == 4) updateNow();
                else showPage(idx);
            });
            tabs.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(tabs);
        View divider = new View(this);
        divider.setBackgroundColor(Look.withAlpha(INK, 12));
        box.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        return box;
    }

    private void markTabs() {
        for (int i = 0; i < tabLabels.length; i++) {
            boolean on = i == page;
            tabLabels[i].setTextColor(on ? INK : MUTED);
            tabLines[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void showPage(int p) {
        page = p;
        col.removeAllViews();
        keyStatus = micStatus = svcStatus = null;
        historyList = null;
        if (p == PAGE_HISTORY) {
            buildHistory();
        } else if (p == PAGE_MODE) {
            buildModes();
        } else if (p == PAGE_FX) {
            buildAppearance();
        } else if (p == PAGE_SETTINGS) {
            buildSettings();
            refresh();
        } else {
            page = PAGE_MAIN;
            buildMain();
            refresh();
        }
        markTabs();
        scroll.scrollTo(0, 0);
    }

    private static String pulseName(int v) {
        if (v == 0) return "Off";
        if (v <= 2) return "Very slow";
        if (v <= 5) return "Slow";
        if (v <= 8) return "Medium";
        return "Fast";
    }

    private void buildModes() {
        col.addView(text("What happens to your words. You can also switch right from the bubble: "
                + "tap the icon on the pop-out, or hold the bubble.", 14, MUTED, false));
        col.addView(modeChooser());
    }

    /** ⚙ tab: the one-time setup (Groq key, microphone, Accessibility). */
    private void buildSettings() {
        col.addView(text("One-time setup. Once all three show a ✓ you won't need this page much.",
                15, MUTED, false));

        // 1. Groq key
        section("1 · Groq key (free)");
        keyStatus = text("", 14, MUTED, false);
        col.addView(keyStatus);
        keyField = new EditText(this);
        keyField.setHint("Paste key (starts with gsk_)");
        keyField.setText(prefs.apiKey());
        keyField.setSingleLine(true);
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyField.setTextColor(INK);
        keyField.setHintTextColor(FIELD_HINT);
        col.addView(keyField);
        LinearLayout keyRow = row();
        keyRow.addView(button("Save key", true, v -> {
            prefs.setApiKey(keyField.getText().toString());
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            refresh();
        }), weight());
        keyRow.addView(button("Get a free key", false, v -> open("https://console.groq.com/keys")), weight());
        col.addView(keyRow);

        // 2. Microphone
        section("2 · Microphone");
        micStatus = text("", 14, MUTED, false);
        col.addView(micStatus);
        micBtn = button("Allow microphone", true, v -> askMic());
        col.addView(micBtn);

        // 3. Bubble
        section("3 · Turn on the bubble");
        svcStatus = text("", 14, MUTED, false);
        col.addView(svcStatus);
        svcBtn = button("Open Accessibility settings", true,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(svcBtn);
        TextView hint = text("Find Voice Type under Installed apps and turn it on. If it's greyed out "
                + "(\"Restricted setting\"), tap the button below, then ⋮ in the top corner → "
                + "Allow restricted settings, and try again.", 13, MUTED, false);
        hint.setPadding(0, dp(8), 0, dp(4));
        col.addView(hint);
        col.addView(button("Open Voice Type app info", false, v -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))));

    }

    private void buildMain() {


        // Try it
        section("Try it");
        EditText test = new EditText(this);
        test.setHint("Tap here, then tap the bubble on the right and talk");
        test.setMinLines(3);
        test.setGravity(Gravity.TOP | Gravity.START);
        test.setTextColor(INK);
        test.setHintTextColor(FIELD_HINT);
        col.addView(test);

        // Options
        section("Options");
        col.addView(toggle("Show the bubble when the keyboard is open", prefs.bubbleOn(),
                prefs::setBubbleOn));
        col.addView(toggle("Keep the bubble on screen even without a keyboard (for voice memos anytime)",
                prefs.alwaysShow(), prefs::setAlwaysShow));
        col.addView(toggle("Put the bubble at the bottom, lying flat under the keyboard (instead of on the side). "
                + "Drag it left or right there.", prefs.bubbleBottom(), prefs::setBubbleBottom));
        col.addView(button("Put the bubble back above the text box", false, v -> {
            prefs.resetBubblePlace();
            prefs.setBubbleBottom(false);
            Toast.makeText(this, "The bubble will sit on the right, above the text box, again",
                    Toast.LENGTH_LONG).show();
            showPage(PAGE_MAIN);
        }));
        col.addView(toggle("🔒 Lock the bubble's position (no dragging or moving; it stays exactly where it is now)",
                prefs.locked(), prefs::setLocked));
        sub("Snap to the middle");
        LinearLayout snap = row();
        snap.addView(button("◧ Left", false, v -> snapTo(0)), weight());
        snap.addView(button("⬓ Bottom", false, v -> snapTo(1)), weight());
        snap.addView(button("◨ Right", false, v -> snapTo(2)), weight());
        col.addView(snap);
        col.addView(text("Centers the bubble exactly on that edge. To fine-tune without dragging, hold "
                + "the bubble and tap ✥ Move: arrows nudge it, so your phone's swipe gestures "
                + "don't get in the way.", 13, MUTED, false));
        // Activation area: how far around the bubble a press still counts
        section("Activation area");
        TextView wL = text("", 15, INK, false);
        sub("Width");
        col.addView(wL);
        wL.setText(padName(look.touchW()));
        col.addView(slider(30, (look.touchW() + 20) / 2, v -> {
            look.set("touch_w", v * 2 - 20);
            wL.setText(padName(v * 2 - 20));
        }, false));
        TextView hL = text("", 15, INK, false);
        sub("Height");
        col.addView(hL);
        hL.setText(padName(look.touchH()));
        col.addView(slider(30, (look.touchH() + 20) / 2, v -> {
            look.set("touch_h", v * 2 - 20);
            hL.setText(padName(v * 2 - 20));
        }, false));
        col.addView(toggle("Show the activation area on the bubble (for testing)", look.showTouch(),
                on -> look.set("show_touch", on ? 1 : 0)));
        col.addView(text("Slide left to shrink the press area (fewer accidental taps), right to make it "
                + "easier to hit. Width and height are separate. Turn on the outline, tap the test box "
                + "above and try it; it changes right away. Turn the outline off when it feels right; "
                + "the size you picked stays.", 13, MUTED, false));

        col.addView(toggle("I'm speaking English (more accurate; turn off for other languages)",
                prefs.englishOnly(), prefs::setEnglishOnly));
        col.addView(toggle("Show my words in the text box while I talk (then tidy them when I stop)",
                prefs.liveText(), prefs::setLiveText));
        TextView vl = text("Names and words to spell your way (comma separated)", 14, MUTED, false);
        vl.setPadding(0, dp(12), 0, 0);
        col.addView(vl);
        EditText vocab = new EditText(this);
        vocab.setHint("e.g. Essington, Tinicum, DREAMSTONE");
        vocab.setText(prefs.vocabulary());
        vocab.setTextColor(INK);
        vocab.setHintTextColor(FIELD_HINT);
        vocab.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { prefs.setVocabulary(e.toString()); }
        });
        col.addView(vocab);

        TextView foot = text("Speech is turned into text by Groq (Whisper Large v3 Turbo). "
                + "The free plan covers about 2,000 recordings or 8 hours of talking a day.", 13, MUTED, false);
        foot.setPadding(0, dp(10), 0, 0);
        col.addView(foot);

        section("Home screen");
        col.addView(button("Add Home screen shortcut", false, v -> pinShortcut()));
    }

    private void pinShortcut() {
        android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
        android.content.pm.ShortcutInfo s = new android.content.pm.ShortcutInfo.Builder(this, "open-pinned")
                .setShortLabel("Voice Type")
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(new Intent(Intent.ACTION_MAIN).setClass(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Drag Voice Type from the app "
                    + "drawer instead.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        if (page == PAGE_HISTORY) loadHistory();
    }

    private void refresh() {
        if (keyStatus == null) return;
        boolean key = !prefs.apiKey().isEmpty();
        keyStatus.setText(key ? "✓ Key saved" : "Make a free account at Groq, create an API key, paste it here.");
        keyStatus.setTextColor(key ? OK : MUTED);

        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        micStatus.setText(mic ? "✓ Microphone allowed" : "Needed to hear you.");
        micStatus.setTextColor(mic ? OK : MUTED);
        micBtn.setVisibility(mic ? View.GONE : View.VISIBLE);

        boolean svc = serviceOn();
        svcStatus.setText(svc ? "✓ Bubble is on" : "Voice Type needs Accessibility access to show the "
                + "bubble over other apps and type into text boxes.");
        svcStatus.setTextColor(svc ? OK : MUTED);
        svcBtn.setText(svc ? "Accessibility settings" : "Open Accessibility settings");
    }

    private boolean serviceOn() {
        String on = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        ComponentName me = new ComponentName(this, DictateService.class);
        for (String s : on.split(":")) {
            ComponentName c = ComponentName.unflattenFromString(s);
            if (me.equals(c)) return true;
        }
        return false;
    }

    private void askMic() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        refresh();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Toast.makeText(this, "Allow Microphone in App info → Permissions", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    // ---- updates: one press on the Update tab

    /** Quiet check on launch: puts a dot on the Update tab when a new version is out. */
    private void check(boolean userAsked) {
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                updateReady = latest > mine;
                dot.setVisibility(updateReady ? View.VISIBLE : View.GONE);
            });
        }).start();
    }

    private void updateNow() {
        if (busy) return;
        busy = true;
        showStatus("Checking for update…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest > mine) {
                    busy = false;
                    install();
                } else {
                    busy = false;
                    showStatus(latest < 0 ? "Couldn't reach GitHub. Try again."
                            : "You're on the latest version (" + Updater.versionName(this) + ")");
                    status.postDelayed(() -> { if (!busy) status.setVisibility(View.GONE); }, 3000);
                }
            });
        }).start();
    }

    private void showStatus(String msg) {
        status.setText(msg);
        status.setVisibility(View.VISIBLE);
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            showStatus("Allow Voice Type to install updates, then tap Update again");
            return;
        }
        busy = true;
        showStatus("Downloading…");
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> showStatus(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; showStatus("Download failed. Tap Update to try again."); });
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
            showStatus("Install didn't finish. Tap Update to try again.");
        }
    }

    // ---- modes

    private View modeChooser() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        View[] rows = new View[Modes.COUNT];
        String[] about = {
                "Typed exactly as you said it, with punctuation.",
                "Cleaned up for a text: no ums, fixes your corrections.",
                "Turned into an email with a greeting, paragraphs and sign-off.",
                "Organized into headings, bullets and a to-do list.",
                "Keeps the recording as an audio file (plus a searchable transcript in History)."};
        for (int i = 0; i < Modes.COUNT; i++) {
            int m = i;
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(12), dp(10), dp(12), dp(10));
            android.widget.ImageView ic = new android.widget.ImageView(this);
            ic.setImageResource(Modes.ICON[i]);
            ic.setImageTintList(android.content.res.ColorStateList.valueOf(INK));
            r.addView(ic, new LinearLayout.LayoutParams(dp(22), dp(22)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(dp(12), 0, 0, 0);
            words.addView(text(Modes.LABEL[i], 15, INK, true));
            words.addView(text(about[i], 13, MUTED, false));
            r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(3), 0, dp(3));
            r.setLayoutParams(lp);
            rows[i] = r;
            r.setOnClickListener(v -> {
                prefs.setMode(m);
                for (int j = 0; j < rows.length; j++) markMode(rows[j], j == m);
            });
            markMode(r, i == prefs.mode());
            box.addView(r);
        }
        return box;
    }

    private void markMode(View r, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(on ? Look.withAlpha(ACCENT, 28) : CARD);
        if (on) g.setStroke(dp(2), ACCENT);
        r.setBackground(g);
    }

    // ---- voice memo playback

    private android.media.MediaPlayer player;
    private long playingId = -1;
    private TextView playingBtn;

    private static String memoFile(History.Entry e) {
        if (e.audio == null) return null;
        return e.audio.split("\n")[0];
    }

    private static String memoShared(History.Entry e) {
        if (e.audio == null) return null;
        String[] parts = e.audio.split("\n");
        return parts.length > 1 ? parts[1] : null;
    }

    private void togglePlay(History.Entry e, TextView btn) {
        if (playingId == e.id) { stopPlayer(); return; }
        stopPlayer();
        String path = memoFile(e);
        if (path == null || !new java.io.File(path).exists()) {
            Toast.makeText(this, "The audio file is gone", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            player = new android.media.MediaPlayer();
            player.setDataSource(path);
            player.setOnCompletionListener(mp -> stopPlayer());
            player.prepare();
            player.start();
            playingId = e.id;
            playingBtn = btn;
            btn.setText("❚❚  Pause");
        } catch (Exception ex) {
            stopPlayer();
            Toast.makeText(this, "Couldn't play this memo", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopPlayer() {
        if (player != null) {
            try { player.release(); } catch (RuntimeException ignored) { }
            player = null;
        }
        if (playingBtn != null) playingBtn.setText("▶  Play");
        playingBtn = null;
        playingId = -1;
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPlayer();
    }

    private static String duration(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void deleteEntry(History.Entry e) {
        if (e.isMemo()) {
            if (playingId == e.id) stopPlayer();
            String path = memoFile(e);
            if (path != null) new java.io.File(path).delete();
            String shared = memoShared(e);
            if (shared != null) {
                try { getContentResolver().delete(Uri.parse(shared), null, null); } catch (Exception ignored) { }
            }
        }
        history.delete(e.id);
        loadHistory();
    }

    // ---- history

    private static final int HISTORY_LIMIT = 300;
    private LinearLayout historyList;
    private TextView historyCount;
    private String historyQuery = "";

    private void buildHistory() {
        EditText search = new EditText(this);
        search.setHint("Search what you said, or an app name");
        search.setSingleLine(true);
        search.setText(historyQuery);
        search.setTextColor(INK);
        search.setHintTextColor(FIELD_HINT);
        GradientDrawable sb = new GradientDrawable();
        sb.setCornerRadius(dp(12));
        sb.setColor(CARD);
        search.setBackground(sb);
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { historyQuery = e.toString(); loadHistory(); }
        });
        col.addView(search);

        historyCount = text("", 13, MUTED, false);
        historyCount.setPadding(0, dp(10), 0, dp(4));
        col.addView(historyCount);

        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        col.addView(historyList);

        col.addView(button("Copy everything shown", false, v -> {
            StringBuilder all = new StringBuilder();
            for (History.Entry e : history.search(historyQuery, HISTORY_LIMIT)) {
                if (all.length() > 0) all.append("\n\n");
                all.append(e.text);
            }
            copy(all.toString(), "Copied");
        }));
        col.addView(button("Delete all history", false, v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Delete all history?")
                .setMessage("Everything you've said, and all voice memos, will be removed from this phone. "
                        + "This can't be undone.")
                .setPositiveButton("Delete all", (d, w) -> {
                    for (History.Entry e : history.search("", Integer.MAX_VALUE)) {
                        if (e.isMemo()) deleteEntry(e);
                    }
                    history.clear();
                    loadHistory();
                })
                .setNegativeButton("Cancel", null)
                .show()));
        TextView note = text("History stays on this phone only. Tap an entry to copy it; "
                + "long-press for more (share, copy as spoken, delete). Search \"memo\" to see voice memos.",
                13, MUTED, false);
        note.setPadding(0, dp(10), 0, 0);
        col.addView(note);
        loadHistory();
    }

    private void loadHistory() {
        if (historyList == null) return;
        historyList.removeAllViews();
        java.util.List<History.Entry> list = history.search(historyQuery, HISTORY_LIMIT);
        int total = history.count();
        boolean searching = !historyQuery.trim().isEmpty();
        if (total == 0) historyCount.setText("Nothing yet. What you dictate will show up here.");
        else if (searching) historyCount.setText(list.size() + (list.size() == HISTORY_LIMIT ? "+" : "")
                + " match" + (list.size() == 1 ? "" : "es") + " of " + total);
        else historyCount.setText(total + " entr" + (total == 1 ? "y" : "ies")
                + (total > HISTORY_LIMIT ? " · showing newest " + HISTORY_LIMIT + ", search to find older" : ""));

        String lastDay = null;
        java.text.DateFormat day = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM);
        java.text.DateFormat time = android.text.format.DateFormat.getTimeFormat(this);
        for (History.Entry e : list) {
            java.util.Date d = new java.util.Date(e.time);
            String dayName = day.format(d);
            if (!dayName.equals(lastDay)) {
                lastDay = dayName;
                TextView h = text(android.text.format.DateUtils.isToday(e.time) ? "Today" : dayName,
                        13, ACCENT, true);
                h.setPadding(0, dp(14), 0, dp(4));
                historyList.addView(h);
            }
            historyList.addView(entryView(e, time.format(d)));
        }
    }

    private View entryView(History.Entry e, String when) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(CARD);
        card.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        card.setLayoutParams(lp);

        int mi = Modes.byKey(e.mode);
        boolean memo = e.isMemo();
        String shown = memo && "Voice memo".equals(e.text) ? "Voice memo (no transcript yet)" : e.text;
        TextView t = text(shown, 16, INK, false);
        t.setTextIsSelectable(false);
        card.addView(t);
        if (memo) {
            TextView play = text(playingId == e.id ? "❚❚  Pause" : "▶  Play", 14, ACCENT, true);
            play.setPadding(0, dp(10), dp(16), dp(2));
            play.setOnClickListener(v -> togglePlay(e, play));
            card.addView(play);
            if (playingId == e.id) playingBtn = play;
        }
        String meta = when + " · " + Modes.LABEL[mi] + (memo && e.duration > 0 ? " " + duration(e.duration) : "")
                + (e.app == null || e.app.isEmpty() ? "" : " · " + e.app);
        TextView m = text(meta, 12, MUTED, false);
        m.setPadding(0, dp(6), 0, 0);
        card.addView(m);

        card.setOnClickListener(v -> copy(e.text, "Copied"));
        card.setOnLongClickListener(v -> {
            android.widget.PopupMenu pm = new android.widget.PopupMenu(this, v, Gravity.END);
            pm.getMenu().add(0, 1, 0, "Copy");
            pm.getMenu().add(0, 2, 1, "Share text");
            if (memo && memoShared(e) != null) pm.getMenu().add(0, 4, 2, "Share audio");
            if (e.raw != null && !e.raw.isEmpty()) pm.getMenu().add(0, 5, 3, "Copy as spoken");
            pm.getMenu().add(0, 3, 4, "Delete");
            pm.setOnMenuItemClickListener(item -> {
                int id = item.getItemId();
                if (id == 1) copy(e.text, "Copied");
                else if (id == 2) {
                    Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, e.text);
                    startActivity(Intent.createChooser(share, "Share"));
                } else if (id == 4) {
                    Intent share = new Intent(Intent.ACTION_SEND).setType("audio/mp4")
                            .putExtra(Intent.EXTRA_STREAM, Uri.parse(memoShared(e)))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(share, "Share voice memo"));
                } else if (id == 5) copy(e.raw, "Copied as spoken");
                else new android.app.AlertDialog.Builder(this)
                        .setTitle(memo ? "Delete this voice memo?" : "Delete this entry?")
                        .setMessage(memo ? "The recording is deleted too, including the copy in Recordings."
                                : "It will be removed from History.")
                        .setPositiveButton("Delete", (dd, w) -> deleteEntry(e))
                        .setNegativeButton("Cancel", null)
                        .show();
                return true;
            });
            pm.show();
            return true;
        });
        return card;
    }

    private void copy(String text, String toast) {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Voice Type", text));
        Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
    }

    // ---- appearance (same style as Feed Guard)

    private void paintWindow() {
        int c = look.appBgWithAlpha();
        if (root != null) root.setBackgroundColor(c);
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(c);
    }

    private BubbleView[] previews;

    private void buildAppearance() {
        TextView pl = text("Preview: idle · listening · typing", 14, MUTED, false);
        col.addView(pl);
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.HORIZONTAL);
        stage.setPadding(0, dp(4), 0, 0);
        previews = new BubbleView[3];
        int[] states = {BubbleView.IDLE, BubbleView.LISTENING, BubbleView.WORKING};
        for (int i = 0; i < 3; i++) {
            // Each state on its own busy background, stuck to the right edge like on screen.
            LinearLayout cell = new LinearLayout(this);
            cell.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            GradientDrawable sbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF6D5DFC, 0xFFFF6FB5, 0xFFFFC36B});
            sbg.setCornerRadius(dp(14));
            cell.setBackground(sbg);
            cell.setClipToOutline(true);
            cell.setPadding(0, dp(10), 0, dp(10));
            BubbleView b = new BubbleView(this);
            b.setState(states[i]);
            b.setDemo(true);
            previews[i] = b;
            cell.addView(b, new LinearLayout.LayoutParams(1, 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1);
            clp.setMargins(i == 0 ? 0 : dp(4), 0, i == 2 ? 0 : dp(4), 0);
            stage.addView(cell, clp);
        }
        sizePreviews();
        col.addView(stage);
        TextView note = text("The busy backgrounds show how see-through it is.", 13, MUTED, false);
        note.setPadding(0, dp(4), 0, 0);
        col.addView(note);

        // Design: shape and icon
        choice("Shape", BubbleView.SHAPES, look.shape(), "shape");
        choice("Icon inside", BubbleView.ICONS, look.icon(), "icon");

        // Animations
        section("Animations");
        choice("While waiting on screen", BubbleView.IDLE_ANIMS, look.idleAnim(), "idle_anim");
        speed("Waiting speed", look.idleSpeed(), "idle_speed");
        choice("While talking", BubbleView.TALK_ANIMS, look.talkAnim(), "talk_anim");
        speed("Talking speed", look.talkSpeed(), "talk_speed");
        col.addView(text("The previews above play the animations live. \"Pulse with voice\", "
                + "\"Glow with voice\" and the icons react to how loud you talk.", 13, MUTED, false));

        section("Colors");
        // Where the bubble's colors come from: one of three
        Switch[] src = new Switch[3];
        String[] srcNames = {"My colors (the sliders below)",
                "Match the screen: takes on the main colors of whatever's on screen, live",
                "Match the keyboard: takes after your keyboard's colors"};
        boolean[] busySwitch = new boolean[1];
        for (int i = 0; i < 3; i++) {
            int which = i;
            src[i] = toggle(srcNames[i], look.colorSource() == i, on -> {
                if (busySwitch[0]) return;
                busySwitch[0] = true;
                int pick = on ? which : 0;            // turning one off goes back to your colors
                look.set("color_source", pick);
                for (int j = 0; j < 3; j++) src[j].setChecked(j == pick);
                busySwitch[0] = false;
            });
            col.addView(src[i]);
        }
        col.addView(text("Matching needs Android 11 or newer. The app looks at the screen every 1.5 seconds "
                + "only while the bubble is showing; nothing is saved or sent anywhere. The previews here "
                + "always show your own colors. If matching doesn't kick in after updating, turn Voice Type "
                + "off and on again in Accessibility.", 13, MUTED, false));
        sub("Bubble color · top");
        col.addView(colorSlider(look.curve1(), c -> { look.set("curve1", c); redrawPreviews(); }, false));
        sub("Bubble color · bottom");
        col.addView(colorSlider(look.curve2(), c -> { look.set("curve2", c); redrawPreviews(); }, false));
        col.addView(text("The two colors blend into a smooth gradient across the curve.", 13, MUTED, false));

        sub("While listening");
        col.addView(colorSlider(look.listen(), c -> { look.set("listen", c); redrawPreviews(); }, false));

        sub("While typing");
        col.addView(colorSlider(look.work(), c -> { look.set("work", c); redrawPreviews(); }, false));

        sub("Mic bars color");
        col.addView(colorSlider(look.bars(), c -> { look.set("bars", c); redrawPreviews(); }, false));

        TextView bo = text("", 15, INK, false);
        sub("Mic bars see-through");
        col.addView(bo);
        labelOpacity(bo, look.barsOpacity(), "Invisible (0%)");
        col.addView(slider(20, look.barsOpacity() / 5, v -> {
            look.set("bars_opacity", v * 5);
            labelOpacity(bo, v * 5, "Invisible (0%)");
            redrawPreviews();
        }, false));
        col.addView(text("The icon itself. Set both this and the background below low "
                + "for a barely-there bubble. It still works when you tap it.", 13, MUTED, false));

        TextView op = text("", 15, INK, false);
        sub("Bubble see-through");
        col.addView(op);
        labelOpacity(op, look.bubbleOpacity(), "Invisible background (0%)");
        col.addView(slider(20, look.bubbleOpacity() / 5, v -> {
            look.set("bubble_opacity", v * 5);
            labelOpacity(op, v * 5, "Invisible background (0%)");
            redrawPreviews();
        }, false));
        col.addView(text("The curve behind the bars. Lower lets the app behind show through.",
                13, MUTED, false));

        TextView sz = text("", 15, INK, false);
        sub("Bubble size");
        col.addView(sz);
        sz.setText(look.bubbleSize() + "%");
        col.addView(slider(16, (look.bubbleSize() - 70) / 5, v -> {
            look.set("bubble_size", 70 + v * 5);
            sz.setText((70 + v * 5) + "%");
            sizePreviews();
        }, false));

        sub("Pop-out panel");
        col.addView(colorSlider(look.panel(), c -> look.set("panel", c), false));
        TextView po = text("", 15, INK, false);
        sub("Panel see-through");
        col.addView(po);
        labelOpacity(po, look.panelOpacity(), "Invisible background (0%)");
        col.addView(slider(20, look.panelOpacity() / 5, v -> {
            look.set("panel_opacity", v * 5);
            labelOpacity(po, v * 5, "Invisible background (0%)");
        }, false));
        col.addView(text("The panel with the mode, dots and stop button. Its buttons stay solid.",
                13, MUTED, false));

        sub("App background");
        col.addView(colorSlider(look.appBg(), c -> look.set("app_bg", c), true));

        TextView ao = text("", 15, INK, false);
        sub("App see-through");
        col.addView(ao);
        labelOpacity(ao, look.appOpacity(), "Fully see-through (0%)");
        col.addView(slider(20, look.appOpacity() / 5, v -> {
            look.set("app_opacity", v * 5);
            labelOpacity(ao, v * 5, "Fully see-through (0%)");
            paintWindow();
        }, false));
        col.addView(text("Lower lets your wallpaper show through this screen.", 13, MUTED, false));

        sub("App accent");
        col.addView(colorSlider(look.accent(), c -> look.set("accent", c), true));

        col.addView(button("Reset to default colors", false, v -> { look.reset(); recreate(); }));
    }

    private void redrawPreviews() {
        for (BubbleView b : previews) b.invalidate();
    }

    private void sizePreviews() {
        int w = Math.round(dp(BubbleView.W_DP) * look.bubbleSize() / 100f);
        int h = Math.round(dp(BubbleView.H_DP) * look.bubbleSize() / 100f);
        for (BubbleView b : previews) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.width = w;
            lp.height = h;
            b.setLayoutParams(lp);
        }
    }

    private void labelOpacity(TextView t, int o, String zero) {
        t.setText(o == 100 ? "Solid" : o == 0 ? zero : o + "% solid");
    }

    interface Step { void step(int v); }

    private SeekBar slider(int max, int progress, Step step, boolean recreateWhenDone) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user) step.step(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { if (recreateWhenDone) recreate(); }
        });
        sb.setPadding(dp(8), dp(10), dp(8), dp(10));
        return sb;
    }

    /** One slider for the whole color range (no color circles). */
    private View colorSlider(int current, ColorSlider.Pick pick, boolean recreateWhenDone) {
        SeekBar sb = ColorSlider.make(this, current, pick, recreateWhenDone ? this::recreate : null);
        sb.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(32)));
        return sb;
    }

    /** A slider that steps through named options, with the current name shown above it. */
    private void choice(String title, String[] names, int current, String key) {
        TextView label = text("", 15, INK, false);
        sub(title);
        col.addView(label);
        label.setText(names[current] + "   (" + (current + 1) + " of " + names.length + ")");
        col.addView(slider(names.length - 1, current, v -> {
            look.set(key, v);
            label.setText(names[v] + "   (" + (v + 1) + " of " + names.length + ")");
            redrawPreviews();
        }, false));
    }

    private void speed(String title, int current, String key) {
        TextView label = text("", 15, INK, false);
        sub(title);
        col.addView(label);
        label.setText(speedName(current));
        col.addView(slider(9, current - 1, v -> {
            look.set(key, v + 1);
            label.setText(speedName(v + 1));
            redrawPreviews();
        }, false));
    }

    /** 0 = middle of the left edge, 1 = middle of the bottom, 2 = middle of the right edge. */
    private void snapTo(int where) {
        if (where == 1) {
            prefs.setBottomX(0);
            prefs.setBubbleBottom(true);
        } else {
            prefs.setBubbleBottom(false);
            prefs.setBubblePlace(Prefs.CENTERED, where == 0);
        }
        Toast.makeText(this, where == 1 ? "Centered at the bottom" : where == 0
                ? "Centered on the left edge" : "Centered on the right edge", Toast.LENGTH_SHORT).show();
        showPage(PAGE_MAIN);
    }

    private static String padName(int dp) {
        String mm = String.format(java.util.Locale.US, "%.1f", Math.abs(dp) * 0.16f);
        if (dp == 0) return "Same as the bubble";
        if (dp < 0) return "Smaller: " + dp + " dp (" + mm + " mm)";
        return "Bigger: +" + dp + " dp (" + mm + " mm)";
    }

    private static String speedName(int v) {
        return String.format(java.util.Locale.US, "%.1f×", v / 5.0)
                + (v <= 2 ? " · very slow" : v <= 4 ? " · slow" : v <= 6 ? " · normal" : v <= 8 ? " · fast" : " · very fast");
    }

    private void sub(String title) {
        TextView t = text(title, 15, INK, true);
        t.setPadding(0, dp(16), 0, dp(4));
        col.addView(t);
    }

    // ---- small view helpers

    interface OnToggle { void set(boolean on); }

    private Switch toggle(String label, boolean on, OnToggle cb) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        s.setTextColor(INK);
        s.setChecked(on);
        s.setPadding(0, dp(10), 0, dp(10));
        s.setOnCheckedChangeListener((v, c) -> cb.set(c));
        return s;
    }

    private void section(String title) {
        TextView t = text(title, 13, ACCENT, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(6));
        col.addView(t);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String label, boolean primary, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTextColor(primary ? 0xFFFFFFFF : INK);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(primary ? ACCENT : CARD);
        btn.setBackground(bg);
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(6), 0, dp(2));
        btn.setLayoutParams(lp);
        return btn;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.setMargins(dp(3), dp(6), dp(3), dp(2));
        return lp;
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (RuntimeException ignored) { }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
