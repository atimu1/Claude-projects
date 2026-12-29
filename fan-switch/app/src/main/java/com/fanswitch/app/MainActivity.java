package com.fanswitch.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int RED = 0xFFFF7B72;
    private static final long EVERY = 25000;
    /** Static: survives the redraw after a color change. */
    private static boolean updating;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, FanCard> cards = new LinkedHashMap<>();
    private final Runnable changed = () -> ui.post(this::show);
    private Look look;
    private int ink, muted, accent;
    private LinearLayout col, fansBox, signBox, allRow;
    private TextView status, updateText;
    private GustView gust;
    private boolean reading;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        look = new Look(this);
        int bg = look.appBg();
        boolean clear = look.appOpacity() < 70;
        ink = clear ? 0xFFFFFFFF : Look.ink(bg);
        muted = clear ? 0xFFE6E9EC : Look.muted(bg);
        accent = look.accent();
        int back = Look.alpha(bg, look.appOpacity() / 100f);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(back);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);   // keeps its place when the screen is redrawn
        scroll.setFitsSystemWindows(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(22), dp(18), dp(40));
        scroll.addView(col);
        root.addView(scroll);
        gust = new GustView(this, accent, look.fx("fx_gust", 70));
        root.addView(gust, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        col.addView(text("Fan Switch", 26, ink, true));
        status = text("", 13, muted, false);
        status.setPadding(0, dp(4), 0, dp(14));
        status.setOnClickListener(v -> read());
        col.addView(status);

        signBox = box();
        signBox.addView(text("Sign in to Sensi once. You do it on Sensi's own page, and this app keeps only the key it "
                + "gives back, on this phone.", 15, ink, false));
        Button in = button("Sign in to Sensi", v -> startActivity(new Intent(this, LoginActivity.class)));
        in.setBackground(round(accent, 14));
        in.setTextColor(Look.ink(accent));
        signBox.addView(in);
        signBox.addView(button("Sign-in page not working? Paste a key", v -> paste()));

        fansBox = box();
        allRow = new LinearLayout(this);
        Button on = button("All on", v -> flipAll(true)), off = button("All off", v -> flipAll(false));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(50), 1);
        half.setMargins(0, dp(2), dp(5), 0);
        allRow.addView(on, half);
        half = new LinearLayout.LayoutParams(0, dp(50), 1);
        half.setMargins(dp(5), dp(2), 0, 0);
        allRow.addView(off, half);
        col.addView(allRow);
        TextView hint = text("Off means the thermostat's Auto setting: the fan still runs along with heating or cooling.", 13, muted, false);
        hint.setPadding(0, dp(10), 0, 0);
        col.addView(hint);

        section("Effects");
        col.addView(slider("Fan speed", "fx_speed", 60, false, false));
        col.addView(slider("Breeze", "fx_air", 60, false, false));
        col.addView(slider("Glow", "fx_glow", 60, false, false));
        col.addView(slider("Gust when switching", "fx_gust", 70, false, false));
        col.addView(slider("Vibration", "fx_buzz", 60, false, false));

        section("Colors");
        col.addView(text("App background", 14, ink, true));
        col.addView(colorSlider("app_bg", look.appBg()));
        col.addView(slider("App see-through", "app_opacity", look.appOpacity(), true, true));
        col.addView(text("Fans and switches", 14, ink, true));
        col.addView(colorSlider("accent", accent));
        col.addView(text("Widget background", 14, ink, true));
        col.addView(colorSlider("widget_bg", look.widgetBg()));
        col.addView(slider("Widget see-through", "widget_opacity", look.widgetOpacity(), true, false));

        section("Thermostats");
        Switch s = new Switch(this);
        s.setText("Off also stops Circulate (Sensi's setting that runs the fan part of each hour)");
        s.setTextColor(ink);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        s.setChecked(look.flag("stop_circulate", true));
        s.setOnCheckedChangeListener((v, yes) -> look.set("stop_circulate", yes));
        col.addView(s, new LinearLayout.LayoutParams(-1, -2));
        col.addView(button("Copy a problem report", v -> report()));
        if (Fans.signedIn(this)) col.addView(button("Sign out", v -> { Fans.signOut(this); recreate(); }));

        section("Add to Home screen");
        col.addView(button("Add widget to Home screen", v -> pinWidget()));
        col.addView(button("Add a fan's shortcut to Home screen", v -> pinFan()));

        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this) + " (build " + Updater.currentVersion(this) + ")", 13, muted, false));
        updateText = text("Check for update", 15, accent, true);
        updateText.setPadding(0, dp(12), 0, dp(12));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);
        check(false);
        show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Fans.listeners.add(changed);
        show();
        ui.post(again);
    }

    @Override
    protected void onPause() {
        Fans.listeners.remove(changed);
        ui.removeCallbacks(again);
        super.onPause();
    }

    /** Fresh status while you're looking. */
    private final Runnable again = new Runnable() {
        @Override public void run() {
            if (!Fans.problem(MainActivity.this).startsWith("Signed out")) read();
            ui.removeCallbacks(this);
            ui.postDelayed(this, EVERY);
        }
    };

    private void read() {
        if (reading || !Fans.signedIn(this)) return;
        reading = true;
        show();
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Fans.run(app, new ArrayList<>(), false);
            ui.post(() -> { reading = false; show(); });
        }).start();
    }

    // ---- the fans

    private void show() {
        if (isFinishing() || isDestroyed()) return;
        boolean in = Fans.signedIn(this);
        List<Sensi.Fan> fans = Fans.list(this);
        String problem = Fans.problem(this);
        signBox.setVisibility(!in || problem.startsWith("Signed out") ? View.VISIBLE : View.GONE);
        allRow.setVisibility(fans.size() > 1 ? View.VISIBLE : View.GONE);
        long at = Fans.checked(this);
        status.setText(!in ? "Not signed in" : !problem.isEmpty() ? problem : at == 0 ? "Finding your thermostats…"
                : reading ? "Checking…" : fans.isEmpty() ? "No thermostats on this account"
                : "Checked " + DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        status.setTextColor(problem.isEmpty() ? muted : RED);

        List<String> ids = new ArrayList<>();
        for (Sensi.Fan f : fans) ids.add(f.id);
        if (!ids.equals(new ArrayList<>(cards.keySet()))) {
            fansBox.removeAllViews();
            cards.clear();
            for (Sensi.Fan f : fans) {
                FanCard c = new FanCard(this, look, ink, muted, accent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dp(10);
                fansBox.addView(c, lp);
                c.setOnClickListener(v -> flip(f.id));
                cards.put(f.id, c);
            }
        }
        for (Sensi.Fan f : fans) {
            Boolean want = Fans.pending(this, f.id);
            cards.get(f.id).show(f.name, Fans.note(this, f), want != null ? want : f.on, want != null,
                    want == null && !Fans.error(this, f.id).isEmpty());
        }
    }

    private void flip(String id) {
        for (Sensi.Fan f : Fans.list(this)) if (f.id.equals(id)) go(Fans.one(id), !f.on);
    }

    private void flipAll(boolean on) {
        List<String> ids = new ArrayList<>();
        for (Sensi.Fan f : Fans.list(this)) if (f.on != on && f.online) ids.add(f.id);
        if (ids.isEmpty()) Toast.makeText(this, on ? "Every fan is already on" : "Every fan is already off", Toast.LENGTH_SHORT).show();
        else go(ids, on);
    }

    private void go(List<String> ids, boolean on) {
        List<String> mine = Fans.mark(this, ids, on);
        if (mine.isEmpty()) return;
        Buzz.spin(this, on);
        FanCard c = cards.get(mine.get(0));
        if (c != null) {
            int[] a = new int[2], r = new int[2];
            c.getLocationInWindow(a);
            gust.getLocationInWindow(r);
            gust.blow(a[0] - r[0] + dp(46), a[1] - r[1] + c.getHeight() / 2f, on);
        }
        if (on) sway();
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String p = Fans.run(app, mine, on);
            if (!p.isEmpty()) ui.post(() -> Toast.makeText(app, p, Toast.LENGTH_LONG).show());
        }).start();
    }

    /** The gust rattles everything on the screen for a moment. */
    private void sway() {
        float power = look.fx("fx_gust", 70);
        if (power < 0.01f) return;
        ValueAnimator v = ValueAnimator.ofFloat(0, 1).setDuration(1200);
        v.setInterpolator(new LinearInterpolator());
        v.addUpdateListener(x -> {
            float t = (float) x.getAnimatedValue(), left = (1 - t) * (1 - t);
            for (int i = 0; i < col.getChildCount(); i++) shake(col.getChildAt(i), i, t, left, power);
            for (int i = 0; i < fansBox.getChildCount(); i++) shake(fansBox.getChildAt(i), i + 3, t, left, power * 0.8f);
        });
        v.start();
    }

    private void shake(View c, int i, float t, float left, float power) {
        c.setTranslationX(dp(13) * power * left * (float) Math.sin(t * 26 - i * 0.7));
        c.setRotation(1.5f * power * left * (float) Math.sin(t * 31 - i * 0.9));
    }

    // ---- signing in by hand

    private void paste() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMaxLines(5);
        e.setHint("refresh_token");
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle("Paste a key")
                .setMessage("On a computer, in Chrome: open manager.sensicomfort.com, press F12, choose Network, sign in, "
                        + "click the line that starts with token, and copy its Response. Paste all of it here. "
                        + "It works like a password, so don't share it.")
                .setView(f)
                .setPositiveButton("Save", (x, y) -> {
                    String k = Sensi.keyIn(e.getText().toString());
                    if (k.isEmpty()) { Toast.makeText(this, "That doesn't look like a key", Toast.LENGTH_LONG).show(); return; }
                    Fans.signIn(this, k);
                    recreate();
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** What's needed to fix a problem; no key, address or thermostat names in it. */
    private void report() {
        StringBuilder s = new StringBuilder("Fan Switch build " + Updater.currentVersion(this) + ", Android " + Build.VERSION.RELEASE
                + ", " + Build.MODEL + "\nSigned in: " + Fans.signedIn(this) + "\nLast good check: "
                + (Fans.checked(this) == 0 ? "never" : DateUtils.getRelativeTimeSpanString(Fans.checked(this)))
                + "\nProblem: " + (Fans.problem(this).isEmpty() ? "none" : Fans.problem(this)));
        int n = 1;
        for (Sensi.Fan f : Fans.list(this)) {
            s.append("\nFan ").append(n++).append(": known=").append(f.known).append(" online=").append(f.online).append(" on=").append(f.on)
                    .append(" running=").append(f.running).append(" circulate=").append(f.circulate).append("/").append(f.canCirculate)
                    .append(" pending=").append(Fans.pending(this, f.id)).append(" error=").append(Fans.error(this, f.id));
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Fan Switch report", s));
        Toast.makeText(this, "Copied. Paste it to Claude.", Toast.LENGTH_LONG).show();
    }

    // ---- Home Screen

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this, FanWidget.class), null, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow this. Long-press the Home screen → Widgets → Fan Switch", Toast.LENGTH_LONG).show();
        }
    }

    private void pinFan() {
        List<Sensi.Fan> fans = Fans.list(this);
        if (fans.isEmpty()) { Toast.makeText(this, "Sign in first", Toast.LENGTH_SHORT).show(); return; }
        if (fans.size() == 1) { pin(fans.get(0)); return; }
        String[] names = new String[fans.size()];
        for (int i = 0; i < names.length; i++) names[i] = fans.get(i).name;
        new AlertDialog.Builder(this).setTitle("Which fan?").setItems(names, (x, i) -> pin(fans.get(i))).show();
    }

    private void pin(Sensi.Fan f) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "fan-" + f.id)
                .setShortLabel(f.name)
                .setLongLabel(f.name + " fan on / off")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(new Intent(this, ToggleActivity.class).setAction(FanWidget.FLIP).putExtra("id", f.id))
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) {
            Toast.makeText(this, "Your Home screen doesn't allow adding shortcuts", Toast.LENGTH_LONG).show();
        }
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
            updateText.setText("Allow Fan Switch to install updates, then tap again");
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
            FanWidget.redraw(this);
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
                FanWidget.redraw(MainActivity.this);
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
