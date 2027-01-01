package com.wristclaude.app;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.function.IntFunction;

public class MainActivity extends Activity {
    private static final String[] TABS = {"Home", "Answers", "FX", "Setup"};
    private static final int RED = 0xFFFF8A80;
    /** Static: survives the redraw after a color change. */
    private static boolean updating;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable changed = () -> ui.post(this::show);
    private final Runnable push = () -> Watch.send(this, null);
    private Look look;
    private int ink, muted, accent, tab;
    private Boolean near;
    private LinearLayout col;
    private ScrollView scroll;
    private TextView status, wakeNote, lastQ, lastA, updateText;
    private Switch wake;
    private boolean setting;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Updated.quiet(this);   // in case the phone held back the update notice
        look = new Look(this);
        tab = b != null ? b.getInt("tab") : look.str("claude_key").isEmpty() ? 3 : 0;
        build();
    }

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putInt("tab", tab);
    }

    private void build() {
        int bg = look.appBg();
        boolean clear = look.appOpacity() < 70;
        ink = clear ? 0xFFFFFFFF : Look.ink(bg);
        muted = clear ? 0xFFEDE8E4 : Look.muted(bg);
        accent = look.accent();
        int at = scroll == null ? 0 : scroll.getScrollY();
        status = wakeNote = lastQ = lastA = updateText = null;
        wake = null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        getWindow().getDecorView().setBackgroundColor(Look.alpha(bg, look.appOpacity() / 100f));
        TextView title = text("Wrist Claude", 26, ink, true);
        title.setPadding(dp(18), dp(20), dp(18), dp(10));
        root.addView(title);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(10), 0, dp(10), 0);
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            TextView t = text(TABS[i], 14, i == tab ? Look.ink(accent) : ink, true);
            t.setGravity(Gravity.CENTER);
            t.setSelected(i == tab);
            if (i == tab) { t.setBackground(round(accent, 22)); t.setShadowLayer(0, 0, 0, 0); }
            t.setOnClickListener(v -> { if (tab != n) { tab = n; scroll = null; build(); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabs.addView(t, lp);
        }
        root.addView(tabs);
        scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(12), dp(18), dp(40));
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        if (tab == 0) home(); else if (tab == 1) answers(); else if (tab == 2) fx(); else setup();
        show();
        if (at > 0) scroll.post(() -> scroll.scrollTo(0, at));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Watch.listeners.add(changed);
        Watch.hello(this, any -> { near = any; show(); });
        show();
    }

    @Override
    protected void onPause() {
        Watch.listeners.remove(changed);
        if (ui.hasCallbacks(push)) { ui.removeCallbacks(push); push.run(); }
        super.onPause();
    }

    /** Settings go to the watch a moment after the last change. */
    private void later() { ui.removeCallbacks(push); ui.postDelayed(push, 700); }

    // ---- Home

    private void home() {
        status = text("", 14, muted, false);
        col.addView(status);
        wake = toggle("Listen for \"Hey Claude\"", false, on -> { if (!setting) Watch.setWake(this, on); });
        wake.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        wakeNote = text("", 14, muted, false);
        col.addView(wakeNote);

        section("Last question");
        lastQ = text("", 14, muted, false);
        col.addView(lastQ);
        lastA = text("", 16, ink, false);
        lastA.setPadding(0, dp(6), 0, 0);
        lastA.setTextIsSelectable(true);
        col.addView(lastA);

        section("Add to Home screen");
        col.addView(button("Add widget to Home screen", v -> pinWidget()));
        col.addView(button("Add \"Hey Claude\" on/off shortcut", v -> pinShortcut()));

        section("Updates");
        col.addView(text("Phone: build " + Updater.currentVersion(this) + (look.num("w_build", 0) > 0 ? "   Watch: build " + look.num("w_build", 0) : ""), 14, muted, false));
        updateText = text("Check for update", 16, accent, true);
        updateText.setPadding(0, dp(12), 0, dp(12));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);
        col.addView(text("The watch app has its own update button: open it and scroll down.", 14, muted, false));
        check(false);
    }

    private void show() {
        if (isFinishing() || isDestroyed() || status == null) return;
        long at = look.time("w_at");
        String problem = look.str("w_problem");
        String s = look.str("claude_key").isEmpty() ? "Add your Claude key in Setup first."
                : at == 0 ? (Boolean.FALSE.equals(near) ? "No watch in reach." : "Waiting for the watch app. Install it from Setup, then open it once.")
                : !problem.isEmpty() ? problem
                : !look.flag("w_mic", false) ? "Open Wrist Claude on the watch and allow the microphone."
                : !look.flag("w_key", false) ? "Sending your key to the watch…"
                : Boolean.FALSE.equals(near) ? "The watch is out of reach right now." : "Watch connected.";
        status.setText(s);
        status.setTextColor(problem.isEmpty() ? muted : RED);
        setting = true;
        wake.setChecked(Watch.wake(this));
        setting = false;
        long until = look.time("w_until");
        wakeNote.setText(Watch.waiting(this) ? "Waiting for the watch to answer…"
                : !Watch.wake(this) ? "Off. The button on the watch still works."
                : until > 0 ? "On until " + DateFormat.getTimeFormat(this).format(new Date(until)) + ". This uses noticeably more watch battery."
                : "On until you turn it off. This uses noticeably more watch battery.");
        String q = look.str("w_q");
        lastQ.setText(q.isEmpty() ? "Nothing asked yet." : q + "  ·  " + DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        lastA.setText(look.str("w_a"));
    }

    // ---- Answers

    private void answers() {
        section("Which Claude");
        String[] ids = {Watch.HAIKU, Watch.SONNET, Watch.OPUS};
        String[] names = {"Haiku: fastest and cheapest", "Sonnet: smarter, about 20 times the price", "Opus: smartest, about 40 times the price"};
        String now = look.str("model", Watch.HAIKU);
        for (int i = 0; i < ids.length; i++) {
            String id = ids[i];
            boolean on = id.equals(now);
            Button b = button(names[i], v -> { look.set("model", id); later(); build(); });
            if (on) { b.setBackground(round(accent, 14)); b.setTextColor(Look.ink(accent)); }
            col.addView(b);
        }
        section("How it answers");
        toggle("Read answers out loud", look.flag("speak", true), on -> { look.set("speak", on); later(); });
        toggle("Look up current things on the web (about 1 cent per search)", look.flag("search", true), on -> { look.set("search", on); later(); });
        col.addView(slider("Talking speed", "rate", 45, 100, v -> v + "%", null));
        col.addView(slider("Keep listening for a follow-up", "follow", 6, 15, v -> v == 0 ? "off" : v + " seconds", null));

        section("Hey Claude");
        col.addView(slider("How easily it wakes", "sens", 50, 100, v -> v + "%", null));
        col.addView(text("Higher hears you better in noise but wakes by mistake more often.", 14, muted, false));
        col.addView(slider("Turn itself off after", "wake_hours", 3, 16, v -> v == 0 ? "never" : v == 1 ? "1 hour" : v + " hours", null));

        section("What Claude should know");
        col.addView(field("About you: work, family, how you like answers", "about", true, false));
        col.addView(field("Names and words it should spell right", "words", true, false));
    }

    // ---- FX

    private void fx() {
        section("Watch");
        col.addView(slider("Picture size", "fx_size", 50, 100, v -> v + "%", null));
        col.addView(slider("Movement", "fx_motion", 60, 100, v -> v + "%", null));
        col.addView(slider("Glow", "fx_glow", 60, 100, v -> v + "%", null));
        col.addView(slider("Text size", "fx_text", 40, 100, v -> v + "%", null));
        col.addView(slider("Vibration", "fx_buzz", 60, 100, v -> v + "%", null));
        col.addView(text("Watch background", 14, ink, true));
        col.addView(colorSlider("watch_bg", look.watchBg()));
        col.addView(through("Watch see-through", "watch_opacity", look.watchOpacity(), 0));
        section("Everywhere");
        col.addView(text("Main color", 14, ink, true));
        col.addView(colorSlider("accent", accent));
        section("Phone app");
        col.addView(text("App background", 14, ink, true));
        col.addView(colorSlider("app_bg", look.appBg()));
        col.addView(through("App see-through", "app_opacity", look.appOpacity(), 15));
        section("Widget");
        col.addView(text("Widget background", 14, ink, true));
        col.addView(colorSlider("widget_bg", look.widgetBg()));
        col.addView(through("Widget see-through", "widget_opacity", look.widgetOpacity(), 0));
    }

    // ---- Setup

    private void setup() {
        section("1. Keys");
        col.addView(text("Your Claude key pays for the answers, separately from a Claude subscription. Make one, add a little credit, and set a monthly limit there.", 15, ink, false));
        col.addView(button("Get a Claude key", v -> open("https://platform.claude.com/settings/keys")));
        col.addView(field("Claude key (starts with sk-ant-)", "claude_key", false, true));
        col.addView(text("Groq turns your speech into text, free. It's the same kind of key Voice Type uses. Without it the watch uses its own speech recognition, which is weaker.", 15, ink, false));
        col.addView(button("Get a Groq key", v -> open("https://console.groq.com/keys")));
        col.addView(field("Groq key (starts with gsk_)", "groq_key", false, true));
        col.addView(text("Keys stay on this phone and your watch.", 14, muted, false));

        section("2. Put the app on your watch");
        col.addView(text("Only needed once. It uses Termux, a free command app, on this phone. Phone and watch must be on the same Wi-Fi.", 15, ink, false));
        col.addView(button("Get Termux", v -> open("https://f-droid.org/packages/com.termux/")));
        col.addView(button("Copy the first command", v -> copy(first())));
        col.addView(text("Paste it in Termux and let it finish.\n\nOn the watch: Settings › About watch › Software information, tap Software version 7 times. Then Settings › Developer options, turn on ADB debugging and Wireless debugging. "
                + "The Wireless debugging page shows an address like 192.168.1.20:41234. Tap Pair new device there to see a second address and a 6-digit code.", 15, ink, false));
        EditText main = plain("Address on the Wireless debugging page"), pair = plain("Address on the Pair page"), code = plain("6-digit code");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        Switch as = toggle("Also open it by holding the Home button (replaces Gemini or Bixby there)", true, on -> { });
        col.addView(button("Copy the install command", v -> {
            String a = main.getText().toString().trim(), p = pair.getText().toString().trim(), k = code.getText().toString().trim();
            String shape = "\\d{1,3}(\\.\\d{1,3}){3}:\\d{2,5}";
            if (!a.matches(shape) || !p.matches(shape)) { toast("Addresses look like 192.168.1.20:41234"); return; }
            if (!k.matches("\\d{6}")) { toast("The code has 6 digits"); return; }
            copy(second(a, p, k, as.isChecked()));
        }));
        col.addView(text("Paste that in Termux while the code is still on the watch. When it says DONE, open Wrist Claude on the watch, then turn Wireless debugging off again.", 15, ink, false));

        section("3. The button");
        col.addView(text("On the watch: Settings › Buttons and gestures (or Advanced features › Customize keys) › Double press › Wrist Claude. From then on, two presses and talk.", 15, ink, false));
        col.addView(button("Send settings to the watch again", v -> Watch.send(this, ok -> toast(ok ? "Sent" : "Couldn't reach the watch connection. Is Galaxy Wearable set up on this phone?"))));
    }

    private static final String PKG = "com.wristclaude.app";

    private static String first() {
        return "pkg install -y android-tools curl && curl -fL -o ~/wrist.apk " + Updater.BASE + "WristClaudeWatch.apk && echo READY";
    }

    /** The two permissions here are the ones the watch has no easy screen for. */
    private static String second(String main, String pair, String code, boolean assistant) {
        String w = "adb -s " + main + " ";
        return "adb pair " + pair + " " + code + " && adb connect " + main + " && " + w + "install -r ~/wrist.apk && "
                + w + "shell appops set " + PKG + " REQUEST_INSTALL_PACKAGES allow && "
                + w + "shell pm grant " + PKG + " android.permission.RECORD_AUDIO"
                + (assistant ? " && " + w + "shell cmd role add-role-holder android.app.role.ASSISTANT " + PKG : "") + " && echo DONE";
    }

    // ---- Home Screen

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this, WakeWidget.class), null, null))
            toast("Your Home screen doesn't allow this. Long-press the Home screen › Widgets › Wrist Claude");
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "flip")
                .setShortLabel("Hey Claude")
                .setLongLabel("\"Hey Claude\" on / off")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(new Intent(this, FlipActivity.class).setAction(Intent.ACTION_VIEW))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) toast("Your Home screen doesn't allow adding shortcuts");
    }

    // ---- updates

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // Only while this app is really installing: other apps can open this screen too.
        if (i == null || !updating || !Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            say("Install didn't finish · tap to try again");
        }
    }

    private void say(String s) { if (updateText != null) updateText.setText(s); }

    private void check(boolean asked) {
        if (updating) return;
        if (asked) say("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion(), mine = Updater.currentVersion(this);
            ui.post(() -> {
                if (updateText == null) return;
                if (latest > mine) {
                    say("Update available · install now");
                    updateText.setOnClickListener(v -> install());
                } else if (asked) say(latest < 0 ? "Couldn't reach GitHub · try again" : "You're up to date · check again");
            });
        }).start();
    }

    private void install() {
        if (updating) return;
        if (!Updater.ensurePermission(this)) { say("Allow Wrist Claude to install updates, then tap again"); return; }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> ui.post(() -> say(msg)));
            } catch (Exception e) {
                ui.post(() -> { updating = false; say("Download failed · tap to try again"); });
            }
        }).start();
    }

    // ---- sliders and small view helpers

    /** One slider for the whole color range (no color circles); saves when the finger lifts. */
    private View colorSlider(String key, int current) {
        int[] picked = {current};
        SeekBar sb = ColorSlider.make(this, current, c -> picked[0] = c, () -> { look.set(key, picked[0]); after(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        lp.setMargins(0, dp(8), 0, dp(14));
        sb.setLayoutParams(lp);
        return sb;
    }

    private void after() { WakeWidget.redraw(this); later(); build(); }

    /** Kept as how solid it is, shown as how see-through. least: never less solid than this. */
    private View through(String label, String key, int solid, int least) {
        return bar(label, 100 - solid, 100, v -> v + "%", v -> { look.set(key, Math.max(least, 100 - v)); after(); });
    }

    private View slider(String label, String key, int def, int max, IntFunction<String> words, Runnable then) {
        return bar(label, look.num(key, def), max, words, v -> { look.set(key, v); later(); if (then != null) then.run(); });
    }

    private interface Num { void take(int v); }

    private View bar(String label, int now, int max, IntFunction<String> words, Num done) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(0, dp(4), 0, dp(12));
        TextView t = text(label + ": " + words.apply(now), 14, ink, false);
        b.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(now);
        sb.setContentDescription(label);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { t.setText(label + ": " + words.apply(v)); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { done.take(s.getProgress()); }
        });
        b.addView(sb);
        return b;
    }

    private interface Flip { void to(boolean on); }

    private Switch toggle(String label, boolean on, Flip f) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(ink);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        s.setMinHeight(dp(48));
        s.setSwitchPadding(dp(12));
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, yes) -> f.to(yes));
        col.addView(s, new LinearLayout.LayoutParams(-1, -2));
        return s;
    }

    private EditText plain(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(ink);
        e.setHintTextColor(muted);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private View field(String hint, String key, boolean lines, boolean secret) {
        EditText e = plain(hint);
        col.removeView(e);
        if (lines) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setContentDescription(hint);
        e.setText(look.str(key));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable q) { look.set(key, secret ? q.toString().trim() : q.toString()); later(); }
        });
        return e;
    }

    private void section(String title) {
        TextView t = text(title, 17, accent, true);
        t.setPadding(0, dp(24), 0, dp(8));
        col.addView(t);
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackground(round(Look.alpha(ink, 0.13f), 14));
        b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); l.onClick(v); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        b.setMinHeight(dp(50));
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (look.appOpacity() < 70) t.setShadowLayer(4, 0, 1, 0xAA000000);
        return t;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (RuntimeException e) { toast("No browser found"); }
    }

    private void copy(String s) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("command", s));
        toast("Copied. Paste it in Termux.");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
