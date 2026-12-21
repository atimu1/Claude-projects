package com.edgegestures.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    interface Num { void set(int v); }
    interface Fmt { String f(int v); }
    interface Pick { void pick(String code); }

    private final Handler h = new Handler(Looper.getMainLooper());
    private Store store;
    private List<Zone> zones;
    private int expanded = -1;

    private ScrollView sv;
    private LinearLayout col;
    private int BG, INK, MUTED, ACCENT, CARD;
    private boolean light;

    private TextView updateText;
    private String updateMsg = "";
    private boolean updating;
    private List<String[]> apps;   // {label, package}

    private final Runnable saveZones = () -> store.saveZones(zones);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        zones = store.zones();
        if (!store.p.contains(Store.K_ZONES)) store.saveZones(zones);
        sv = new ScrollView(this);
        sv.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);
        sv.setOnApplyWindowInsetsListener((v, in) -> {
            col.setPadding(dp(18), in.getSystemWindowInsetTop() + dp(14),
                    dp(18), in.getSystemWindowInsetBottom() + dp(28));
            return in;
        });
        setContentView(sv);
        onNewIntent(getIntent());
        check(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(saveZones);
        store.saveZones(zones);
    }

    /** Saves a moment after the last change, so dragging a slider doesn't redraw the strips on every pixel. */
    private void save() {
        h.removeCallbacks(saveZones);
        h.postDelayed(saveZones, 150);
    }

    // ---------------------------------------------------------------- screen

    private void build() {
        final int keepY = sv.getScrollY();
        BG = store.appBg();
        ACCENT = store.accent();
        light = isLight(BG);
        INK = light ? 0xFF1F2933 : 0xFFF5F1E8;
        MUTED = light ? 0xFF5B6670 : 0xFFAAB4BE;
        CARD = light ? 0x14000000 : 0x1FFFFFFF;
        int bg = store.appBgWithAlpha();
        sv.setBackgroundColor(bg);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        col.removeAllViews();

        TextView title = text("Edge Gestures", 28, INK, true);
        col.addView(title);
        col.addView(text("Swipe strips along the screen edges. Taps in a strip go straight through to what's underneath.", 14, MUTED, false));

        statusCard();

        section("Zones");
        col.addView(text("Your phone's screen updates live while you edit, so you can see each strip as you change it.", 13, MUTED, false));
        for (int i = 0; i < zones.size(); i++) zoneCard(i);
        col.addView(button("+ Add a zone", v -> {
            Zone z = new Zone();
            z.name = "Zone " + (zones.size() + 1);
            z.color = Store.ZONE[zones.size() % Store.ZONE.length];
            zones.add(z);
            expanded = zones.size() - 1;
            save();
            build();
        }, true));

        feelSection();
        lookSection();
        bottomSection();

        sv.post(() -> sv.scrollTo(0, keepY));
    }

    private boolean serviceOn() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }

    private void statusCard() {
        LinearLayout card = card();
        if (!serviceOn()) {
            card.addView(text("Not turned on yet", 17, ACCENT, true));
            card.addView(text("Edge Gestures runs as an accessibility service so it can draw the strips, press Back, and pass your taps through. Turn it on in Accessibility settings (on Honor: Accessibility → Installed services / Downloaded apps → Edge Gestures).", 14, INK, false));
            card.addView(button("Open Accessibility settings", v ->
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), true));
            card.addView(text("If the switch is greyed out (\"restricted setting\"): open App info below, tap ⋮ in the top corner, choose \"Allow restricted settings\", then try again.", 13, MUTED, false));
            card.addView(button("Open App info", v -> startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))), false));
        } else {
            Switch on = new Switch(this);
            on.setText("Gestures on");
            on.setTextColor(INK);
            on.setTextSize(17);
            on.setTypeface(Typeface.DEFAULT_BOLD);
            on.setChecked(!store.paused());
            on.setOnCheckedChangeListener((b, c) -> store.setPaused(!c));
            card.addView(on);
            card.addView(text("Running. You can also flip this from the widget or the Quick Settings tile.", 13, MUTED, false));
        }
        col.addView(card);
    }

    // ---------------------------------------------------------------- zones

    private String sideName(int side) { return side == Zone.LEFT ? "Left" : "Right"; }

    private void zoneCard(int i) {
        final Zone z = zones.get(i);
        LinearLayout card = card();

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(z.color | 0xFF000000);
        g.setStroke(dp(1), MUTED);
        dot.setBackground(g);
        head.addView(dot, new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        names.addView(text(z.name, 16, INK, true));
        String sum = sideName(z.side) + " · " + Math.min(z.top, z.bottom) + "–" + Math.max(z.top, z.bottom)
                + "% · " + z.widthDp + "dp wide";
        if (z.kb != Zone.KB_ALWAYS) sum += " · keyboard: " + Zone.KB_LABELS[z.kb].toLowerCase();
        names.addView(text(sum, 12, MUTED, false));
        head.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(text(expanded == i ? "▲" : "▼", 16, MUTED, false));
        head.setOnClickListener(v -> {
            expanded = expanded == i ? -1 : i;
            build();
        });
        card.addView(head);

        if (expanded == i) zoneEditor(card, i, z);
        col.addView(card);
    }

    private void zoneEditor(LinearLayout card, int i, Zone z) {
        label(card, "Name");
        EditText name = new EditText(this);
        name.setText(z.name);
        name.setTextColor(INK);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { z.name = e.toString(); save(); }
        });
        card.addView(name);

        label(card, "Side of the screen");
        card.addView(choices(new String[]{"Left", "Right"}, z.side, 2, v -> {
            z.side = v; save(); build();
        }));

        label(card, "Position");
        card.addView(slider("Top of strip", 0, 100, z.top, v -> v + "% down", v -> { z.top = v; save(); }));
        card.addView(slider("Bottom of strip", 0, 100, z.bottom, v -> v + "% down", v -> { z.bottom = v; save(); }));
        card.addView(slider("Activation width", 2, 80, z.widthDp, v -> v + " dp", v -> { z.widthDp = v; save(); }));
        card.addView(text("Narrow = harder to trigger by accident. Wide = easier to hit. Taps pass through either way.", 12, MUTED, false));

        label(card, "While the keyboard is open");
        card.addView(choices(Zone.KB_LABELS, z.kb, 2, v -> { z.kb = v; save(); build(); }));
        card.addView(text(kbHelp(z.kb), 12, MUTED, false));

        label(card, "Gestures");
        for (int gi = 0; gi < Zone.GESTURE_LABELS.length; gi++) {
            final int slot = gi;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text(Zone.GESTURE_LABELS[gi], 14, INK, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            String cur = z.actions[gi];
            Button b = button(Actions.label(this, cur), v -> pickAction(code -> {
                z.actions[slot] = code; save(); build();
            }), cur != null && !cur.isEmpty());
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
            card.addView(row);
        }
        card.addView(text("\"Swipe in\" means toward the middle of the screen. \"& hold\": swipe, then keep your finger still for a moment. A swipe with nothing set is passed through like a tap.", 12, MUTED, false));

        label(card, "Color");
        card.addView(swatches(Store.ZONE, z.color, c -> { z.color = c; save(); build(); }));
        card.addView(hueSlider(c -> { z.color = c; save(); }));
        card.addView(slider("See-through", 0, 100, z.opacity,
                v -> v == 0 ? "invisible" : v + "% solid", v -> { z.opacity = v; save(); }));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        row.addView(button("Duplicate", v -> {
            Zone c = z.copy();
            c.name = z.name + " copy";
            zones.add(i + 1, c);
            expanded = i + 1;
            save(); build();
        }, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(button("Delete", v -> dialog().setTitle("Delete \"" + z.name + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    zones.remove(i); expanded = -1; save(); build();
                })
                .setNegativeButton("Cancel", null).show(), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);
    }

    private String kbHelp(int kb) {
        switch (kb) {
            case Zone.KB_HIDE: return "The strip disappears while you type, so it never gets in the way of keys.";
            case Zone.KB_ONLY: return "The strip only appears while you type, sitting right on top of the keyboard. Its height is the gap between Top and Bottom.";
            case Zone.KB_MOVE: return "Always there; while you type it jumps up to sit right on top of the keyboard.";
            default: return "The strip stays where it is, even over the keyboard. Taps on edge keys still go through.";
        }
    }

    private void pickAction(Pick done) {
        dialog().setTitle("What should it do?")
                .setItems(Actions.LABELS, (d, w) -> {
                    String code = Actions.CODES[w];
                    if (Actions.APP.equals(code)) pickApp(done);
                    else done.pick(code);
                }).show();
    }

    private void withApps(Runnable r) {
        if (apps != null) { r.run(); return; }
        Toast.makeText(this, "Loading your apps…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ri = pm.queryIntentActivities(main, 0);
            Set<String> seen = new HashSet<>();
            List<String[]> list = new ArrayList<>();
            for (ResolveInfo r1 : ri) {
                String pkg = r1.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                list.add(new String[]{r1.loadLabel(pm).toString(), pkg});
            }
            Collections.sort(list, (a, b) -> a[0].compareToIgnoreCase(b[0]));
            runOnUiThread(() -> { apps = list; r.run(); });
        }).start();
    }

    private void pickApp(Pick done) {
        withApps(() -> {
            String[] labels = new String[apps.size()];
            for (int k = 0; k < labels.length; k++) labels[k] = apps.get(k)[0];
            dialog().setTitle("Open which app?")
                    .setItems(labels, (d, w) -> done.pick(Actions.APP + ":" + apps.get(w)[1]))
                    .show();
        });
    }

    // ---------------------------------------------------------------- feel

    private void feelSection() {
        section("Feel");
        LinearLayout card = card();
        card.addView(slider("Swipe distance", 8, 90, store.swipeDp(),
                v -> v + " dp", v -> store.setInt("swipe_dp", v)));
        card.addView(text("How far your finger has to travel before it counts as a swipe.", 12, MUTED, false));
        card.addView(slider("Hold time", 150, 1200, store.holdMs(),
                v -> v + " ms", v -> store.setInt("hold_ms", v)));
        card.addView(text("How long to keep still after a swipe for the \"& hold\" gestures.", 12, MUTED, false));
        card.addView(toggle("Vibrate when a gesture fires", store.vibrate(), c -> store.setBool("vibrate", c)));
        card.addView(toggle("Light up the strip while touching it", store.highlight(), c -> store.setBool("highlight", c)));
        card.addView(toggle("Turn off when the phone is sideways", store.offInLandscape(), c -> store.setBool("off_landscape", c)));
        Set<String> ex = store.excluded();
        card.addView(button(ex.isEmpty() ? "Turn off in certain apps…" : "Turned off in " + ex.size() + " app" + (ex.size() == 1 ? "" : "s") + "…",
                v -> pickExcluded(), false));
        col.addView(card);
    }

    private void pickExcluded() {
        withApps(() -> {
            Set<String> ex = store.excluded();
            String[] labels = new String[apps.size()];
            boolean[] on = new boolean[apps.size()];
            for (int k = 0; k < labels.length; k++) {
                labels[k] = apps.get(k)[0];
                on[k] = ex.contains(apps.get(k)[1]);
            }
            dialog().setTitle("No strips in these apps")
                    .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                    .setPositiveButton("Save", (d, w) -> {
                        Set<String> out = new HashSet<>();
                        for (int k = 0; k < on.length; k++) if (on[k]) out.add(apps.get(k)[1]);
                        store.setExcluded(out);
                        build();
                    })
                    .setNegativeButton("Cancel", null).show();
        });
    }

    // ---------------------------------------------------------------- look

    private void lookSection() {
        section("App colors");
        LinearLayout card = card();
        label(card, "Background");
        card.addView(swatches(Store.APP_BG, store.appBg(), c -> { store.setInt("app_bg", c); build(); }));
        label(card, "Accent");
        card.addView(swatches(Store.ACCENT, store.accent(), c -> { store.setInt("accent", c); build(); }));
        card.addView(slider("See-through background", 0, 100, store.appOpacity(),
                v -> v == 100 ? "solid" : v + "%", v -> {
                    store.setInt("app_opacity", v);
                    int bg = store.appBgWithAlpha();
                    sv.setBackgroundColor(bg);
                    getWindow().setStatusBarColor(bg);
                    getWindow().setNavigationBarColor(bg);
                }));
        card.addView(button("Reset everything to the starting layout", v -> dialog()
                .setTitle("Reset all zones and colors?")
                .setPositiveButton("Reset", (d, w) -> {
                    zones = Store.defaults();
                    store.saveZones(zones);
                    store.p.edit().remove("app_bg").remove("accent").remove("app_opacity").apply();
                    expanded = -1;
                    build();
                }).setNegativeButton("Cancel", null).show(), false));
        col.addView(card);
    }

    // ---------------------------------------------------------------- bottom: update, shortcut, widget

    private void bottomSection() {
        section("More");
        LinearLayout card = card();
        card.addView(button("Check for update", v -> check(true), true));
        updateText = text(updateMsg.isEmpty() ? "Version " + Updater.versionName(this) + " · build "
                + Updater.currentVersion(this) : updateMsg, 13, MUTED, false);
        updateText.setOnClickListener(v -> check(true));
        card.addView(updateText);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        row.addView(button("Add Home Screen shortcut", v -> pinShortcut(), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(button("Add on/off widget", v -> pinWidget(), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);
        col.addView(card);
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Your launcher doesn't allow adding shortcuts from apps", Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
        ShortcutInfo si = new ShortcutInfo.Builder(this, "open")
                .setShortLabel("Edge Gestures")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(i)
                .build();
        sm.requestPinShortcut(si, null);
    }

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(new ComponentName(this, ToggleWidget.class), null, null);
        } else {
            Toast.makeText(this, "Long-press your Home Screen → Widgets → Edge Gestures", Toast.LENGTH_LONG).show();
        }
    }

    private void setUpd(String s) {
        updateMsg = s;
        if (updateText != null) updateText.setText(s);
    }

    private void check(boolean install) {
        if (updating) return;
        if (install) setUpd("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int cur = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest < 0) { if (install) setUpd("Couldn't reach GitHub · tap to try again"); }
                else if (latest <= cur) { if (install) setUpd("Up to date (build " + cur + ")"); }
                else if (!install) setUpd("Update available (build " + latest + ") · tap to install");
                else installUpdate();
            });
        }).start();
    }

    private void installUpdate() {
        if (!Updater.ensurePermission(this)) {
            setUpd("Allow installs for Edge Gestures, then come back and tap again");
            return;
        }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> setUpd(msg)));
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { updating = false; setUpd("Download failed · tap to try again"); });
            }
        }).start();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i == null || !Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            setUpd("Install didn't finish · tap to try again");
        }
    }

    // ---------------------------------------------------------------- view helpers

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, light
                ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private static boolean isLight(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    private void section(String title) {
        TextView t = text(title, 13, ACCENT, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(26), 0, dp(6));
        col.addView(t);
    }

    private void label(LinearLayout parent, String s) {
        TextView t = text(s, 13, ACCENT, true);
        t.setPadding(0, dp(14), 0, dp(2));
        parent.addView(t);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private Button button(String label, View.OnClickListener l, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setOnClickListener(l);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        if (filled) {
            g.setColor(ACCENT);
            b.setTextColor(isLight(ACCENT) ? 0xFF1F2933 : 0xFFFFFFFF);
        } else {
            g.setColor(0x00000000);
            g.setStroke(dp(1), MUTED);
            b.setTextColor(INK);
        }
        b.setBackground(g);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    /** Buttons in rows; the chosen one is filled in. */
    private LinearLayout choices(String[] labels, int selected, int perRow, Num on) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int k = 0; k < labels.length; k++) {
            if (k % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                box.addView(row);
            }
            final int idx = k;
            row.addView(button(labels[k], v -> on.set(idx), k == selected),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return box;
    }

    private LinearLayout slider(String name, int min, int max, int value, Fmt fmt, Num on) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, 0);
        TextView t = text(name + ": " + fmt.f(value), 14, INK, false);
        box.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(Math.max(0, Math.min(max - min, value - min)));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                t.setText(name + ": " + fmt.f(p + min));
                on.set(p + min);
            }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        box.addView(s);
        return box;
    }

    private LinearLayout hueSlider(Num on) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("Custom color", 13, MUTED, false));
        SeekBar s = new SeekBar(this);
        s.setMax(360);
        int[] rainbow = new int[7];
        for (int k = 0; k < 7; k++) rainbow[k] = Color.HSVToColor(new float[]{k * 60f, 0.85f, 1f});
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, rainbow);
        g.setCornerRadius(dp(6));
        s.setBackground(g);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (user) on.set(Color.HSVToColor(new float[]{p, 0.85f, 1f}));
            }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { build(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
        box.addView(s, lp);
        return box;
    }

    /** Round color buttons, eight per row; the current one has a ring. */
    private LinearLayout swatches(int[] colors, int current, Num pick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int k = 0; k < colors.length; k++) {
            if (k % 8 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(4), 0, dp(4));
                box.addView(row);
            }
            final int c = colors[k];
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            boolean on = (c | 0xFF000000) == (current | 0xFF000000);
            g.setStroke(dp(on ? 3 : 1), on ? INK : MUTED);
            dot.setBackground(g);
            dot.setOnClickListener(v -> pick.set(c));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(32), 1);
            lp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(dot, lp);
        }
        return box;
    }

    private Switch toggle(String label, boolean on, java.util.function.Consumer<Boolean> set) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(INK);
        s.setTextSize(14);
        s.setChecked(on);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((b, c) -> set.accept(c));
        return s;
    }
}
