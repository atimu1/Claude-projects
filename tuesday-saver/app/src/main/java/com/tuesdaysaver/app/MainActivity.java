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

    static void refresh() { if (shown != null) shown.show(); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        look = new Look(this);
        store = new Store(this);
        int bg = look.appBg();
        boolean clear = look.appOpacity() < 70;
        ink = clear ? 0xFFFFFFFF : Look.ink(bg);
        muted = clear ? 0xFFE6E9EC : Look.muted(bg);
        accent = look.accent();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Look.alpha(bg, look.appOpacity() / 100f));
        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);   // keeps its place when the screen is redrawn
        scroll.setFitsSystemWindows(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(22), dp(18), dp(40));
        scroll.addView(col);
        root.addView(scroll);
        confetti = new ConfettiView(this, accent, look.fx("fx_confetti", 70));
        root.addView(confetti, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        col.addView(text("Tuesday Saver", 26, ink, true));
        status = text("", 14, muted, false);
        status.setPadding(0, dp(4), 0, dp(6));
        col.addView(status);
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
                + "Android won't let any app get past your PIN or fingerprint, so it starts when you unlock.", 13, muted, false));
        toggle("Spare phone: wake up and run with nobody there (only works with no PIN or pattern)", store.wake(), yes -> {
            store.wake(yes);
            Saver.plan(this);
            if (yes && getSystemService(android.app.KeyguardManager.class).isDeviceSecure()) toast("This phone has a PIN, so it will still wait for you to unlock it");
        });

        section("What it leaves to you");
        col.addView(text("It taps Save, and picks 7-Eleven when it's that or Speedway. Shell is the only one it redeems: it applies the code in your Shell app and checks that it shows more than the usual 5\u00a2. "
                + "After 3 tries in a week it stops and notifies you. Screenshots of each step stay on this phone until next week's first run. "
                + "It never redeems anything else, because some codes run out minutes later, and it doesn't enter prize drawings. "
                + "T-Mobile's terms restrict robots and automatic tools, so it could object to this app.", 14, ink, false));
        col.addView(button("See this week's screenshots", v -> startActivity(new Intent(this, ShotsActivity.class))));
        col.addView(button("Copy what it saw (for fixing problems)", v -> report()));
        again = button("Let it try Shell again", v -> { store.shellAgain(Store.week()); toast("It gets 3 more tries. Tap Save perks now."); show(); });
        col.addView(again);

        section("Two phones");
        phones();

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
        show();
        android.content.Context app = getApplicationContext();
        new Thread(() -> { if (Link.poll(app) | News.refresh(app, false)) { TuesdayWidget.redraw(app); ui.post(this::show); } }).start();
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
        if (on && !Notify.allowed(this)) setup.addView(button("Allow notifications, so it can tell you about problems", v -> {
            if (Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 5); }
            else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }));
        String s = Lines.status(this);
        status.setText(on || !store.spareCode().isEmpty() ? s : "Not on yet");
        status.setTextColor(on && !s.isEmpty() && (s.equals(store.problem()) || s.equals(store.alert())) ? RED : muted);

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
            for (Perk k : l) in.addView(row(Lines.perk(k)));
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
        // Only while this app is really installing: other apps can open this screen too.
        if (i == null || !updating || !Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            updateText.setText("Install didn't finish · tap to try again");
        }
    }

    private void check(boolean asked) {
        if (updating) return;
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

    private void install() {
        if (updating) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Tuesday Saver to install updates, then tap again");
            return;
        }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> ui.post(() -> updateText.setText(msg)));
            } catch (Exception e) {
                ui.post(() -> { updating = false; updateText.setText("Download failed · tap to try again"); });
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
