package com.tuesdaysaver.app;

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
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.util.List;

public class MainActivity extends Activity {
    private static final int RED = 0xFFFF7B72;
    /** Static: survives the redraw after a color change. */
    private static boolean updating;
    private static boolean asked;
    private static MainActivity shown;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Look look;
    private Store store;
    private int ink, muted, accent;
    private LinearLayout col, setup, lines, older;
    private TextView status, updateText;
    private Button run, again;
    private ConfettiView confetti;

    static void refresh() { if (shown != null) { if (tab == FX) shown.show(); else shown.open(tab); } }

    static final int PERKS = 0, CHOICES = 1, SHOTS = 2, FX = 3;
    private static final String[] TABS = {"Perks", "Choices", "Screenshots", "FX"};
    /** Static: a color change redraws the screen, and you stay where you were. */
    private static int tab;
    private FrameLayout holder;
    private LinearLayout bar;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        look = new Look(this);
        store = new Store(this);
        if (b == null) tab = getIntent().getIntExtra("tab", PERKS);
        int bg = look.appBg();
        boolean clear = look.appOpacity() < 70;
        ink = clear ? 0xFFFFFFFF : Look.ink(bg);
        muted = clear ? 0xFFE6E9EC : Look.muted(bg);
        accent = look.accent();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Look.alpha(bg, look.appOpacity() / 100f));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(18), dp(16), dp(18), dp(6));
        top.addView(text("Tuesday Saver", 26, ink, true));
        status = text("", 14, muted, false);
        status.setPadding(0, dp(4), 0, dp(10));
        top.addView(status);
        bar = new LinearLayout(this);
        top.addView(bar);
        page.addView(top);
        holder = new FrameLayout(this);
        page.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page);
        confetti = new ConfettiView(this, accent, look.fx("fx_confetti", 70));
        root.addView(confetti, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        open(tab);
        android.content.Context app = getApplicationContext();
        new Thread(() -> { if (Link.poll(app) | News.refresh(app, false)) { TuesdayWidget.redraw(app); ui.post(this::show); } }).start();
    }

    private void open(int t) {
        tab = t;
        bar.removeAllViews();
        boolean ask = false;
        for (Choice c : store.choices()) ask |= c.waiting;
        for (Choice c : far()) ask |= c.waiting;
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            boolean mark = i == CHOICES && ask || i == SHOTS && !Shots.snags(this).isEmpty();
            TextView x = text(TABS[i], 14, i == t ? Look.ink(accent) : mark ? RED : ink, true);
            x.setGravity(android.view.Gravity.CENTER);
            x.setSingleLine(true);
            if (i == t) { x.setBackground(round(accent, 20)); x.setShadowLayer(0, 0, 0, 0); }
            x.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); open(n); });
            bar.addView(x, new LinearLayout.LayoutParams(0, dp(44), i == SHOTS ? 1.5f : i == FX ? 0.7f : 1.05f));
        }
        holder.removeAllViews();
        setup = lines = older = null;
        run = again = null;
        updateText = null;
        if (t == SHOTS) {
            holder.addView(ShotsPanel.view(this, ink, muted, accent, () -> open(SHOTS)));
        } else {
            ScrollView scroll = new ScrollView(this);
            scroll.setId(android.R.id.list);   // keeps its place when the screen is redrawn
            col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(18), dp(6), dp(18), dp(40));
            scroll.addView(col);
            holder.addView(scroll);
            if (t == PERKS) perksTab(); else if (t == CHOICES) choicesTab(); else fxTab();
        }
        show();
    }

    private void perksTab() {
        setup = box();
        run = button("Save perks now", v -> { if (Saver.on != null) Saver.on.go(); });
        run.setBackground(round(accent, 14));
        run.setTextColor(Look.ink(accent));
        col.addView(run);
        lines = box();
        older = box();

        section("When it runs");
        toggle("Run by itself every Tuesday", store.auto(), yes -> { store.auto(yes); Saver.plan(this); show(); });
        hour();
        col.addView(text("If Tuesday gets missed, it runs the next day. It counts down 8 seconds first, so you can tap Not now. It waits if you're on a call, driving or watching something sideways. "
                + "Android won't let any app get past your PIN or fingerprint, so it starts when you unlock. Perks it already saved this week are skipped.", 13, muted, false));
        toggle("Spare phone: wake up and run with nobody there (only works with no PIN or pattern)", store.wake(), yes -> {
            store.wake(yes);
            Saver.plan(this);
            if (yes && getSystemService(android.app.KeyguardManager.class).isDeviceSecure()) toast("This phone has a PIN, so it will still wait for you to unlock it");
        });

        section("What it leaves to you");
        col.addView(text("Shell is the only perk it redeems. It never redeems anything else, because some codes run out minutes later, and it doesn't enter prize drawings. "
                + "T-Mobile's terms restrict robots and automatic tools, so it could object to this app.", 14, ink, false));
        again = button("Let it try Shell again", v -> { store.shellAgain(Store.week()); toast("It gets 3 more tries. Tap Save perks now."); show(); });
        col.addView(again);
        col.addView(button("Copy what it saw (for fixing problems)", v -> report()));

        section("Two phones");
        phones();

        section("Add to Home screen");
        col.addView(button("Add widget to Home screen", v -> pinWidget()));
        col.addView(button("Add \u201cSave perks now\u201d shortcut", v -> pinRun()));

        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this) + " (build " + Updater.currentVersion(this) + ")", 13, muted, false));
        updateText = text("Check for update", 15, accent, true);
        updateText.setPadding(0, dp(12), 0, dp(12));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);
        check(false);
    }

    private List<Choice> far() {
        return store.spareCode().isEmpty() ? new java.util.ArrayList<>() : Store.choices(String.valueOf(store.spare().optJSONArray("choices")));
    }

    private void choicesTab() {
        col.addView(text("When T-Life makes you pick, it uses your answer here. Anything new: it saves the rest, sends you a notification with a screenshot, and goes back for that one after you answer.", 14, muted, false));
        List<Choice> far = far();
        if (!far.isEmpty()) {
            section("On the spare phone");
            for (Choice c : far) choice(c, true);
            section("On this phone");
        }
        for (Choice c : store.choices()) choice(c, false);
        section("Redeem right away");
        toggle("Shell gas: load it into the Shell app", store.gas(), store::gas);
        col.addView(text("Only for perks that are loaded into an account, never ones you'd have to use on the spot. If something else has to be used the same day, you get a notification.", 13, muted, false));
    }

    private void choice(Choice c, boolean far) {
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = round(Look.alpha(ink, 0.08f), 16);
        if (c.waiting) g.setStroke(dp(2), RED);
        in.setBackground(g);
        in.addView(text(c.question + (c.waiting ? " \u00b7 needs your pick" : ""), 16, c.waiting ? RED : ink, true));
        if (!c.from.isEmpty()) in.addView(text(c.from, 13, muted, false));
        java.util.List<String> all = new java.util.ArrayList<>(c.options);
        all.add("");
        for (String o : all) {
            boolean on = c.pick.equals(o) && !(o.isEmpty() && c.waiting);
            TextView t = text(o.isEmpty() ? "Ask me each time" : o, 15, on ? Look.ink(accent) : ink, on);
            t.setGravity(android.view.Gravity.CENTER_VERTICAL);
            t.setMinHeight(dp(46));
            t.setPadding(dp(14), dp(6), dp(14), dp(6));
            t.setBackground(round(on ? accent : Look.alpha(ink, 0.1f), 12));
            if (on) t.setShadowLayer(0, 0, 0, 0);
            t.setContentDescription(t.getText() + (on ? ", selected" : ""));
            t.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                android.content.Context app = getApplicationContext();
                new Thread(() -> {
                    boolean ok = Pick.send(app, c.id(), o, far);
                    ui.post(() -> { if (!ok) toast("The spare phone didn't answer. Check Tailscale on both phones"); if (!isDestroyed()) open(CHOICES); });
                }).start();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(8);
            in.addView(t, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        col.addView(in, lp);
    }

    private void fxTab() {
        section("Effects");
        col.addView(slider("Confetti", "fx_confetti", 70, false, false));
        col.addView(slider("Vibration", "fx_buzz", 60, false, false));
        section("Colors");
        col.addView(text("App background", 14, ink, true));
        col.addView(colorSlider("app_bg", look.appBg()));
        col.addView(slider("App see-through", "app_opacity", look.appOpacity(), true, true));
        col.addView(text("Accent", 14, ink, true));
        col.addView(colorSlider("accent", accent));
        col.addView(text("Widget background", 14, ink, true));
        col.addView(colorSlider("widget_bg", look.widgetBg()));
        col.addView(slider("Widget see-through", "widget_opacity", look.widgetOpacity(), true, false));
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = this;
        show();
        ui.postDelayed(this::show, 1500);   // the switch in Settings takes a moment to reach us
        TuesdayWidget.redraw(this);
        long ran = store.ran();
        if (ran > 0 && store.problem().isEmpty() && look.seen() != ran) { look.seen(ran); confetti.pop(); }
    }

    @Override
    protected void onPause() {
        if (shown == this) shown = null;
        super.onPause();
    }

    private void show() {
        if (isFinishing() || isDestroyed()) return;
        boolean on = Saver.on != null, tlife = Saver.find(this) != null;
        String s = Lines.status(this);
        status.setText(on || !store.spareCode().isEmpty() ? s : "Not on yet");
        status.setTextColor(on && !s.isEmpty() && (s.equals(store.problem()) || s.equals(store.alert()) || s.startsWith("Needs")) ? RED : muted);
        if (setup == null) return;
        setup.removeAllViews();
        if (!tlife) {
            setup.addView(text("T-Life isn't on this phone. Install it and sign in, then come back.", 15, ink, false));
        } else if (!on) {
            setup.addView(text("One switch to set: in Accessibility, open Tuesday Saver (it may be under Downloaded or Installed apps) and turn it on. "
                    + "Sign in to T-Life too, if you haven't.", 15, ink, false));
            Button go = button("Turn it on", v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            go.setBackground(round(accent, 14));
            go.setTextColor(Look.ink(accent));
            setup.addView(go);
            setup.addView(button("Switch is gray? Open app info", v -> {
                toast("Tap the \u22ee menu, then Allow restricted settings");
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }));
        }
        run.setVisibility(on && tlife ? View.VISIBLE : View.GONE);
        run.setEnabled(!Saver.busy());
        again.setVisibility(store.shellLeft(Store.week()) <= 0 && !store.loaded(Store.week()) ? View.VISIBLE : View.GONE);
        if (!Notify.allowed(this)) setup.addView(button("Allow notifications, so it can ask you things and tell you about problems", v -> {
            if (Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 5); }
            else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }));

        lines.removeAllViews();
        for (Lines.Line x : Lines.all(this)) lines.addView(x.head ? head(x) : row(x));
        older.removeAllViews();
        LocalDate now = Store.week();
        for (LocalDate t : store.weeks()) {
            if (!t.isBefore(now)) continue;
            List<Perk> l = store.perks(t);
            LinearLayout in = new LinearLayout(this);
            in.setOrientation(LinearLayout.VERTICAL);
            in.setVisibility(View.GONE);
            for (Perk k : l) if (!Perk.PASSED.equals(k.state)) in.addView(row(Lines.perk(k)));
            older.addView(button(Lines.day(t) + ": " + Store.count(l, Perk.SAVED) + " saved", v -> in.setVisibility(in.getVisibility() == View.GONE ? View.VISIBLE : View.GONE)));
            older.addView(in);
        }
    }

    private View head(Lines.Line x) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(24), 0, dp(6));
        r.addView(text(x.name, 17, accent, true), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text(x.note, 15, ink, true));
        return r;
    }

    private View row(Lines.Line x) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(7), 0, dp(7));
        r.addView(text(x.mark, 16, x.strong ? accent : muted, true), new LinearLayout.LayoutParams(dp(28), -2));
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.addView(text(x.name, 16, x.strong ? ink : muted, false));
        if (!x.note.isEmpty()) in.addView(text(x.note, 13, muted, false));
        r.addView(in, new LinearLayout.LayoutParams(0, -2, 1));
        if (!x.link.isEmpty()) r.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(x.link))); } catch (RuntimeException e) { toast("No browser to open it"); }
        });
        return r;
    }

    // ---- settings

    /** Pairing over Tailscale: the spare shows a code, the main phone takes it. */
    private void phones() {
        String code = store.spareCode();
        if (!code.isEmpty()) {
            long seen = store.spareSeen();
            col.addView(text(seen == 0 ? "Connected, but the spare phone hasn't answered yet. Tailscale has to be on, on both phones."
                    : "Spare phone last answered " + DateUtils.getRelativeTimeSpanString(seen, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS), 14, ink, false));
            col.addView(button("See the spare phone's screenshots", v -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Link.page(code)))); } catch (RuntimeException e) { toast("No browser to open it"); }
            }));
            col.addView(button("Disconnect the spare phone", v -> { store.spareCode(""); TuesdayWidget.redraw(this); recreate(); }));
            return;
        }
        col.addView(text("If the spare phone does the saving, your main phone can still show its perks and tell you about problems. It goes over your Tailscale, not the internet.", 13, muted, false));
        toggle("This is the spare phone: let my main phone check on it", store.shared(), yes -> {
            store.shared(yes);
            if (Saver.on != null) Saver.on.background();
            recreate();
        });
        if (store.shared()) col.addView(button("Copy the code for my main phone", v -> {
            String c = Link.code(this);
            if (c.isEmpty()) { toast("Turn on Tailscale on this phone first"); return; }
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Tuesday Saver code", c));
            toast("Copied. On the main phone, tap \u201cPaste the spare phone's code\u201d.");
        }));
        else col.addView(button("This is my main phone: paste the spare phone's code", v -> {
            ClipData d = getSystemService(ClipboardManager.class).getPrimaryClip();
            String c = d == null || d.getItemCount() == 0 ? "" : Link.tidy(String.valueOf(d.getItemAt(0).coerceToText(this)));
            if (c.isEmpty()) { toast("Copy the code on the spare phone and send it to this phone first, then copy it here"); return; }
            store.spareCode(c);
            android.content.Context app = getApplicationContext();
            new Thread(() -> { boolean ok = Link.poll(app); TuesdayWidget.redraw(app); ui.post(() -> { toast(ok ? "Connected" : "Saved, but it didn't answer. Check Tailscale on both phones"); recreate(); }); }).start();
        }));
    }

    private interface Yes { void set(boolean yes); }

    private void toggle(String label, boolean now, Yes yes) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(ink);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        s.setChecked(now);
        s.setMinHeight(dp(48));
        s.setOnCheckedChangeListener((v, on) -> yes.set(on));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        col.addView(s, lp);
    }

    private static String clock(int h) { return (h % 12 == 0 ? 12 : h % 12) + (h < 12 ? " a.m." : " p.m."); }

    private void hour() {
        TextView t = text("Not before " + clock(store.hour()) + " Eastern", 14, ink, false);
        t.setPadding(0, dp(8), 0, 0);
        col.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(17);
        sb.setProgress(store.hour() - 5);
        sb.setContentDescription("Earliest time");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { t.setText("Not before " + clock(v + 5) + " Eastern"); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                store.hour(s.getProgress() + 5);
                Saver.plan(MainActivity.this);
                show();
                TuesdayWidget.redraw(MainActivity.this);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(40));
        lp.bottomMargin = dp(8);
        col.addView(sb, lp);
    }

    /** What T-Life's screens said, with numbers, emails, codes and greeting names blanked. Copied only when tapped. */
    private void report() {
        String s = "Tuesday Saver build " + Updater.currentVersion(this) + ", Android " + Build.VERSION.RELEASE + ", " + Build.MODEL
                + "\nOn: " + (Saver.on != null) + ", T-Life: " + Saver.find(this) + "\nLast run: "
                + (store.ran() == 0 ? "never" : DateUtils.getRelativeTimeSpanString(store.ran())) + "\nProblem: " + store.problem() + "\n" + store.log();
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Tuesday Saver report", s));
        toast("Copied. Paste it to Claude.");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---- Home Screen

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this, TuesdayWidget.class), null, null)) {
            toast("Your Home screen doesn't allow this. Long-press the Home screen \u2192 Widgets \u2192 Tuesday Saver");
        }
    }

    private void pinRun() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "run")
                .setShortLabel("Save perks")
                .setLongLabel("Save perks now")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(new Intent(this, RunActivity.class).setAction(Intent.ACTION_VIEW))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) toast("Your Home screen doesn't allow adding shortcuts");
    }

    // ---- updates

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.hasExtra("tab")) { open(i.getIntExtra("tab", PERKS)); return; }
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

    private void check(boolean asked) {
        if (updating) { updateText.setText("Updating…"); return; }
        TextView updateText = this.updateText;
        if (asked) updateText.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion(), mine = Updater.currentVersion(this);
            ui.post(() -> {
                if (latest > mine) {
                    updateText.setText("Update available · install now");
                    updateText.setOnClickListener(v -> install());
                } else if (asked) {
                    updateText.setText(latest < 0 ? "Couldn't reach GitHub · try again" : "You're up to date · check again");
                }
            });
        }).start();
    }

    private void say(String s) { if (updateText != null) updateText.setText(s); }

    private void install() {
        if (updating) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Tuesday Saver to install updates, then tap again");
            return;
        }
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
        SeekBar sb = ColorSlider.make(this, current, c -> picked[0] = c, () -> {
            look.set(key, picked[0]);
            TuesdayWidget.redraw(this);
            recreate();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        lp.setMargins(0, dp(8), 0, dp(14));
        sb.setLayoutParams(lp);
        return sb;
    }

    /** through = shown the other way round, as see-through instead of solid. */
    private View slider(String label, String key, int def, boolean through, boolean app) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(0, 0, 0, dp(12));
        int now = through ? 100 - def : Math.round(look.fx(key, def) * 100);
        TextView t = text(label + ": " + now + "%", 14, ink, false);
        b.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(now);
        sb.setContentDescription(label);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { t.setText(label + ": " + v + "%"); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                // The app stays at least a little solid so it can be read.
                look.set(key, through ? Math.max(app ? 15 : 0, 100 - s.getProgress()) : s.getProgress());
                if (key.equals("fx_buzz")) { Buzz.spin(MainActivity.this, true); return; }
                TuesdayWidget.redraw(MainActivity.this);
                if (!through || app) recreate();
            }
        });
        b.addView(sb);
        return b;
    }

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
        b.setBackground(round(Look.alpha(ink, 0.13f), 14));
        b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); l.onClick(v); });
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

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
