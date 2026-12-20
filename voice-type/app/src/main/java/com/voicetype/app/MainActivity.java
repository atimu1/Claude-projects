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
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Setup screen: Groq key, microphone, turning the bubble on, and a box to try it in. */
public class MainActivity extends Activity {
    private static final int INK = 0xFFF4F4F5, MUTED = 0xFFA1A1AA, ACCENT = 0xFFE53935,
            CARD = 0xFF1C1C21, OK = 0xFF34D399;

    private Prefs prefs;
    private LinearLayout col;
    private TextView keyStatus, micStatus, svcStatus, updateText;
    private Button micBtn, svcBtn;
    private EditText keyField;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF111113);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(28), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);

        TextView title = text("Voice Type", 30, INK, true);
        col.addView(title);
        TextView sub = text("Tap the bubble on the right edge whenever your keyboard is open, "
                + "talk, then tap again. Your words get typed into the box you're in.", 15, MUTED, false);
        sub.setPadding(0, dp(6), 0, 0);
        col.addView(sub);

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
        keyField.setHintTextColor(0xFF71717A);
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

        // Try it
        section("Try it");
        EditText test = new EditText(this);
        test.setHint("Tap here, then tap the bubble on the right and talk");
        test.setMinLines(3);
        test.setGravity(Gravity.TOP | Gravity.START);
        test.setTextColor(INK);
        test.setHintTextColor(0xFF71717A);
        col.addView(test);

        // Options
        section("Options");
        col.addView(toggle("Show the bubble when the keyboard is open", prefs.bubbleOn(),
                prefs::setBubbleOn));
        col.addView(toggle("I'm speaking English (more accurate; turn off for other languages)",
                prefs.englishOnly(), prefs::setEnglishOnly));
        TextView vl = text("Names and words to spell your way (comma separated)", 14, MUTED, false);
        vl.setPadding(0, dp(12), 0, 0);
        col.addView(vl);
        EditText vocab = new EditText(this);
        vocab.setHint("e.g. Essington, Tinicum, DREAMSTONE");
        vocab.setText(prefs.vocabulary());
        vocab.setTextColor(INK);
        vocab.setHintTextColor(0xFF71717A);
        vocab.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { prefs.setVocabulary(e.toString()); }
        });
        col.addView(vocab);

        // Updates
        section("App");
        updateText = text("Version " + Updater.versionName(this) + " · check for update", 15, INK, false);
        updateText.setPadding(0, dp(6), 0, dp(6));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);
        TextView foot = text("Speech is turned into text by Groq (Whisper Large v3 Turbo). "
                + "The free plan covers about 2,000 recordings or 8 hours of talking a day.", 13, MUTED, false);
        foot.setPadding(0, dp(10), 0, 0);
        col.addView(foot);

        check(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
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

    // ---- updates (same flow as the other apps)

    private void check(boolean userAsked) {
        if (busy) return;
        if (userAsked) updateText.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest > mine) {
                    updateText.setText("Update available · install now");
                    updateText.setTextColor(ACCENT);
                    updateText.setOnClickListener(v -> install());
                } else if (userAsked) {
                    updateText.setText(latest < 0 ? "Couldn't reach GitHub · try again"
                            : "Version " + Updater.versionName(this) + " · up to date");
                }
            });
        }).start();
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Voice Type to install updates, then tap again");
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
