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
    private TextView keyStatus, micStatus, svcStatus, updateText;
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

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(28), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);
        paintWindow();

        TextView title = text("Voice Type", 30, INK, true);
        col.addView(title);
        TextView sub = text("Tap the bubble on the right edge whenever your keyboard is open, "
                + "talk, then tap again. Your words get typed into the box you're in.", 15, MUTED, false);
        sub.setPadding(0, dp(6), 0, 0);
        col.addView(sub);

        // Update button, always at the top.
        updateText = text("Version " + Updater.versionName(this) + " · Check for update", 15, INK, true);
        updateText.setGravity(Gravity.CENTER);
        GradientDrawable ub = new GradientDrawable();
        ub.setCornerRadius(dp(12));
        ub.setColor(CARD);
        ub.setStroke(dp(1), ACCENT);
        updateText.setBackground(ub);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, dp(46));
        ulp.setMargins(0, dp(14), 0, 0);
        updateText.setLayoutParams(ulp);
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);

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
        col.addView(toggle("I'm speaking English (more accurate; turn off for other languages)",
                prefs.englishOnly(), prefs::setEnglishOnly));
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

        buildAppearance();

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
                            : "Version " + Updater.versionName(this) + " · Up to date");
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

    // ---- appearance (same style as Feed Guard)

    private void paintWindow() {
        int c = look.appBgWithAlpha();
        if (scroll != null) scroll.setBackgroundColor(c);
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(c);
    }

    private BubbleView[] previews;

    private void buildAppearance() {
        section("Appearance");
        TextView pl = text("Preview: idle · listening · typing", 14, MUTED, false);
        col.addView(pl);
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setGravity(Gravity.END);
        stage.setPadding(0, dp(8), 0, dp(8));
        GradientDrawable sbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF6D5DFC, 0xFFFF6FB5, 0xFFFFC36B});
        sbg.setCornerRadius(dp(14));
        stage.setBackground(sbg);
        stage.setClipToOutline(true);
        previews = new BubbleView[3];
        int[] states = {BubbleView.IDLE, BubbleView.LISTENING, BubbleView.WORKING};
        for (int i = 0; i < 3; i++) {
            BubbleView b = new BubbleView(this);
            b.setState(states[i]);
            b.setDemo(true);
            previews[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(1, 1);
            lp.setMargins(0, dp(6), 0, dp(6));
            stage.addView(b, lp);
        }
        sizePreviews();
        col.addView(stage);
        TextView note = text("The busy background shows how see-through the bubble is.", 13, MUTED, false);
        note.setPadding(0, dp(4), 0, 0);
        col.addView(note);

        sub("Bubble color");
        col.addView(swatches(Look.IDLE, look.idle(), c -> { look.set("idle", c); redrawPreviews(); }));
        col.addView(hueSlider("idle_hue", c -> { look.set("idle", c); redrawPreviews(); }, false));

        sub("While listening");
        col.addView(swatches(Look.LISTEN, look.listen(), c -> { look.set("listen", c); redrawPreviews(); }));
        col.addView(hueSlider("listen_hue", c -> { look.set("listen", c); redrawPreviews(); }, false));

        sub("While typing");
        col.addView(swatches(Look.WORK, look.work(), c -> { look.set("work", c); redrawPreviews(); }));
        col.addView(hueSlider("work_hue", c -> { look.set("work", c); redrawPreviews(); }, false));

        sub("Mic bars");
        col.addView(swatches(Look.BARS, look.bars(), c -> { look.set("bars", c); redrawPreviews(); }));

        TextView op = text("", 15, INK, false);
        sub("Bubble see-through");
        col.addView(op);
        labelOpacity(op, look.bubbleOpacity(), "Invisible background (0%)");
        col.addView(slider(20, look.bubbleOpacity() / 5, v -> {
            look.set("bubble_opacity", v * 5);
            labelOpacity(op, v * 5, "Invisible background (0%)");
            redrawPreviews();
        }, false));
        col.addView(text("Lower lets the app behind show through. The mic bars stay solid.", 13, MUTED, false));

        TextView sz = text("", 15, INK, false);
        sub("Bubble size");
        col.addView(sz);
        sz.setText(look.bubbleSize() + "%");
        col.addView(slider(16, (look.bubbleSize() - 70) / 5, v -> {
            look.set("bubble_size", 70 + v * 5);
            sz.setText((70 + v * 5) + "%");
            sizePreviews();
        }, false));

        sub("App background");
        col.addView(swatches(Look.APP_BG, look.appBg(), c -> { look.set("app_bg", c); recreate(); }));
        col.addView(hueSlider("app_hue", c -> look.set("app_bg", c), true));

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
        col.addView(swatches(Look.ACCENT, look.accent(), c -> { look.set("accent", c); recreate(); }));
        col.addView(hueSlider("accent_hue", c -> look.set("accent", c), true));

        col.addView(button("Reset to default colors", false, v -> { look.reset(); recreate(); }));
    }

    private void redrawPreviews() {
        for (BubbleView b : previews) b.invalidate();
    }

    private void sizePreviews() {
        int w = Math.round(dp(46) * look.bubbleSize() / 100f);
        int h = Math.round(dp(50) * look.bubbleSize() / 100f);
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

    interface Pick { void pick(int color); }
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

    /** Rows of round color buttons; the current one has a ring. */
    private LinearLayout swatches(int[] colors, int current, Pick pick) {
        View[] dots = new View[colors.length];
        for (int i = 0; i < colors.length; i++) {
            int c = colors[i];
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            d.setLayoutParams(lp);
            dots[i] = d;
            d.setOnClickListener(v -> {
                for (int j = 0; j < dots.length; j++) ring(dots[j], colors[j], colors[j] == c);
                pick.pick(c);
            });
            ring(d, c, c == current);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < dots.length; i++) {
            if (i % 8 == 0) {
                row = new LinearLayout(this);
                row.setPadding(0, dp(4), 0, dp(4));
                box.addView(row);
            }
            row.addView(dots[i]);
        }
        return box;
    }

    /** A rainbow slider for any color outside the swatches. */
    private View hueSlider(String key, Pick pick, boolean recreateWhenDone) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("Custom color", 13, MUTED, false));
        SeekBar sb = new SeekBar(this);
        sb.setMax(360);
        sb.setProgress(look.hue(key));
        int[] rainbow = new int[7];
        for (int i = 0; i < 7; i++) rainbow[i] = Look.fromHue(i * 60);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, rainbow);
        g.setCornerRadius(dp(8));
        sb.setProgressDrawable(g);
        sb.setMinimumHeight(dp(16));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                look.set(key, v);
                pick.pick(Look.fromHue(v));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                if (recreateWhenDone) recreate();
            }
        });
        box.addView(sb, new LinearLayout.LayoutParams(-1, dp(32)));
        return box;
    }

    private void ring(View d, int c, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(c);
        g.setStroke(dp(on ? 3 : 1), on ? ACCENT : (Look.light(look.appBg()) ? 0x33000000 : 0x55FFFFFF));
        d.setBackground(g);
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
