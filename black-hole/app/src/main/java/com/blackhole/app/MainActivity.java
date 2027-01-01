package com.blackhole.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** List · Button · Black hole · Setup · Update. */
public class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String[] TABS = {"List", "Button", "FX", "Setup", "Update"};
    private static final int OK = 0xFF34D399;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Set<String> open = new HashSet<>();
    private SharedPreferences p;
    private int INK, MUTED, ACCENT, CARD;
    private int tab, newLevel;
    private LinearLayout root, col;
    private ScrollView scroll;
    private TextView status;
    private boolean updateReady, busy;
    private ScreenBtnView preview;
    private final Runnable rebuild = () -> build(true);
    private Runnable undo;
    /** Half-typed notes, so nothing is lost when the page redraws. */
    private final java.util.HashMap<String, String> drafts = new java.util.HashMap<>();
    private final Runnable forget = () -> { undo = null; if (!busy) status.setVisibility(View.GONE); };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Health.watch(this);
        p = Look.get(this);
        newLevel = p.getInt("def_level", 2);
        if (b != null) {
            tab = b.getInt("tab");
            Bundle d = b.getBundle("drafts");
            if (d != null) for (String k : d.keySet()) drafts.put(k, d.getString(k));
        }
        getWindow().setDecorFitsSystemWindows(false);
        route(getIntent());
        build(false);
        Tasks.prefs(this).registerOnSharedPreferenceChangeListener(this);
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuSaid);
        new Thread(() -> {
            boolean r = Updater.latestVersion() > Updater.currentVersion(this);
            runOnUiThread(() -> { if (r) { updateReady = true; if (!typing()) build(true); } });
        }).start();
    }

    private void route(Intent i) {
        String page = i == null ? null : i.getStringExtra("page");
        if ("setup".equals(page)) tab = 3;
        else if ("list".equals(page)) tab = 0;
    }

    @Override protected void onSaveInstanceState(Bundle o) { 
        super.onSaveInstanceState(o);
        o.putInt("tab", tab);
        Bundle d = new Bundle();
        for (java.util.Map.Entry<String, String> e : drafts.entrySet()) d.putString(e.getKey(), e.getValue());
        o.putBundle("drafts", d);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tab != 4 && !typing()) build(true);
        Inbox.run(this, true);
    }

    @Override
    protected void onDestroy() {
        Tasks.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuSaid);
        super.onDestroy();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String k) {
        h.post(() -> { if (tab == 0 && !typing()) build(true); });
    }

    private boolean typing() { return getCurrentFocus() instanceof EditText && ((EditText) getCurrentFocus()).length() > 0; }

    // ---- frame

    private void build(boolean keepScroll) {
        int y = keepScroll && scroll != null ? scroll.getScrollY() : 0;
        String msg = status != null && status.getVisibility() == View.VISIBLE ? status.getText().toString() : null;
        int bg = p.getInt("app_bg", Look.BG);
        INK = Look.ink(bg);
        MUTED = Look.muted(bg);
        ACCENT = p.getInt("accent", Look.ACCENT);
        CARD = Look.light(bg) ? 0x14000000 : 0x1FFFFFFF;
        getWindow().setBackgroundDrawable(new ColorDrawable(Look.alpha(bg, p.getInt("app_op", 100))));
        int bars = Look.light(bg) ? android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS : 0;

        root = col();
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsets.CONSUMED;
        });
        TextView title = text("Black Hole", 24, INK, true);
        android.text.SpannableString ver = new android.text.SpannableString("Black Hole  " + Updater.versionName(this));
        ver.setSpan(new android.text.style.RelativeSizeSpan(0.5f), 10, ver.length(), 0);
        ver.setSpan(new android.text.style.ForegroundColorSpan(MUTED), 10, ver.length(), 0);
        title.setText(ver);
        title.setPadding(dp(20), dp(12), dp(20), 0);
        root.addView(title);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(8), 0, dp(8), 0);
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            LinearLayout t = col();
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView l = text(TABS[i] + (i == 4 && updateReady ? " ●" : ""), 13, i == tab ? INK : i == 4 && updateReady ? ACCENT : MUTED, true);
            l.setPadding(0, dp(12), 0, dp(8));
            l.setMaxLines(1);
            l.setGravity(Gravity.CENTER);
            t.addView(l);
            View line = new View(this);
            line.setBackground(round(i == tab ? ACCENT : 0, 2));
            t.addView(line, new LinearLayout.LayoutParams(dp(28), dp(3)));
            t.setOnClickListener(v -> {
                tab = n;
                build(false);
            });
            tabs.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(tabs);
        status = text(msg == null ? "" : msg, 14, INK, true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(10), dp(16), dp(10));
        status.setBackgroundColor(Look.alpha(ACCENT, 30));
        status.setVisibility(msg == null ? View.GONE : View.VISIBLE);
        status.setOnClickListener(v -> {
            if (undo == null) return;
            Runnable back = undo;
            forget.run();
            back.run();
        });
        root.addView(status);
        scroll = new ScrollView(this);
        col = col();
        col.setPadding(dp(16), dp(8), dp(16), dp(40));
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        preview = null;
        if (tab < 3 && Talk.missing(this) == null) health();
        if (tab == 1) button();
        else if (tab == 2) hole();
        else if (tab == 3) setup();
        else if (tab == 4) updatePage();
        else list();
        setContentView(root);
        if (getWindow().getInsetsController() != null) getWindow().getInsetsController().setSystemBarsAppearance(bars, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
        if (y > 0) {   // back to the same spot before anything is drawn, so the page never jumps
            ScrollView sv = scroll;
            sv.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    sv.getViewTreeObserver().removeOnPreDrawListener(this);
                    sv.scrollTo(0, y);
                    return sv.getScrollY() == 0;   // redo this frame at the right place
                }
            });
        }
    }

    // ---- List

    /** Says so, loudly, when the floating button isn't really running. */
    private void health() {
        int st = Health.state(this);
        if (st == Health.STARTING) {
            h.postDelayed(() -> { if (tab < 3 && !typing()) build(true); }, 4500);
            return;
        }
        if (st == Health.RUNNING) return;
        if (st == Health.STUCK && Repair.allowed(this)) Repair.start(this, () -> { if (!isDestroyed() && tab < 4 && !typing()) build(true); });
        if (Repair.busy()) {
            LinearLayout w = card();
            w.addView(text("Starting the floating button again…", 16, INK, true));
            w.addView(text("Your phone had closed it. This takes a few seconds.", 14, INK, false));
            return;
        }
        LinearLayout c = card();
        GradientDrawable g = round(0x26FF5A5A, 14);
        g.setStroke(dp(1), 0xFFFF6B6B);
        c.setBackground(g);
        c.addView(text(st == Health.OFF ? "The floating button is switched off" : "The floating button has stopped", 16, INK, true));
        c.addView(text(st == Health.OFF ? "Your phone has Black Hole turned off in Accessibility settings, so the button can't show. Turn it on under Installed apps › Black Hole."
                : "It's on in Accessibility settings, but it isn't running. Turn Black Hole off there, then on again.", 14, INK, false));
        c.addView(btn("Open Accessibility settings", true, v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        if (!Repair.allowed(this)) c.addView(btn("Make it fix itself from now on", false, v -> { tab = 3; build(false); }));
        String why = Health.why(this);
        if (!why.isEmpty()) {
            boolean on = open.contains("why");
            c.addView(btn(on ? "Hide details" : "Why did it stop?", false, v -> { if (!open.remove("why")) open.add("why"); build(true); }));
            if (on) {
                TextView t = text(why, 12, MUTED, false);
                t.setTextIsSelectable(true);
                c.addView(t);
            }
        }
    }

    private void list() {
        if (Talk.missing(this) != null) {
            col.addView(btn("Finish the one-time setup ›", true, v -> { tab = 3; build(false); }));
        }
        int waiting = Inbox.waiting(this);
        if (waiting > 0) {
            col.addView(btn(waiting + (waiting == 1 ? " recording" : " recordings") + " waiting to be sorted. Try now", false, v -> Inbox.run(this, false)));
            if (!Inbox.lastError.isEmpty()) col.addView(note("Last try: " + Inbox.lastError));
        }

        col.addView(btn("◉  Talk", true, v -> startActivity(new Intent(this, TalkActivity.class))));
        LinearLayout add = row();
        EditText in = field("Or type something to do", "");
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        TextView lvl = pill(newLevel);
        lvl.setOnClickListener(v -> { newLevel = (newLevel + 1) % 4; paintPill(lvl, newLevel); });
        add.addView(lvl, new LinearLayout.LayoutParams(dp(68), -2));
        LinearLayout.LayoutParams il = w(1);
        il.leftMargin = dp(8);
        add.addView(in, il);
        Runnable go = () -> {
            String s = in.getText().toString().trim();
            if (s.isEmpty()) return;
            in.setText("");
            Tasks.add(this, List.of(Tasks.make(s, newLevel)));
        };
        in.setOnEditorActionListener((t, id, e) -> { go.run(); return true; });
        TextView plus = text("＋", 22, ACCENT, true);
        plus.setPadding(dp(12), dp(8), dp(8), dp(8));
        plus.setContentDescription("Add");
        plus.setOnClickListener(v -> go.run());
        add.addView(plus);
        col.addView(add);

        List<Tasks.Task> l = Tasks.open(this);
        if (l.isEmpty()) {
            TextView e = text("Nothing here yet.\nHold the floating button and say what you need to do.", 15, MUTED, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(36), 0, dp(36));
            col.addView(e);
        }
        for (int lv = 0; lv < 4; lv++) {
            int n = 0;
            for (Tasks.Task t : l) if (t.p == lv) n++;
            if (n == 0) continue;
            TextView head = text(Tasks.NAMES[lv] + " · " + n, 14, INK, true);
            head.setPadding(dp(2), dp(16), 0, dp(4));
            col.addView(head);
            for (Tasks.Task t : l) if (t.p == lv) col.addView(taskRow(t));
        }
        List<Tasks.Task> old = Tasks.finished(this);
        if (!old.isEmpty()) {
            LinearLayout c = section("done", "Done", old.size() + " finished");
            if (c != null) {
                for (Tasks.Task t : old) {
                    LinearLayout r = row();
                    TextView x = text(t.text, 14, MUTED, false);
                    x.setPaintFlags(x.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                    r.addView(x, w(1));
                    TextView back = text("Put back", 13, ACCENT, true);
                    back.setPadding(dp(10), dp(10), dp(4), dp(10));
                    back.setOnClickListener(v -> Tasks.edit(this, t.id, k -> k.done = 0));
                    r.addView(back);
                    c.addView(r);
                }
                c.addView(btn("Clear finished", false, v -> new AlertDialog.Builder(this).setTitle("Clear all finished?")
                        .setPositiveButton("Clear", (d, k) -> Tasks.clearDone(this)).setNegativeButton("Cancel", null).show()));
            }
        }

        TextView gap = text("Home screen", 14, INK, true);
        gap.setPadding(dp(2), dp(18), 0, dp(4));
        col.addView(gap);
        col.addView(btn("Add the list widget", false, v -> addWidget()));
        col.addView(btn("Add Home Screen shortcut", false, v -> addShortcut()));
        col.addView(note("For a side panel: open PyroPhone › Panels, add a widget and pick Black Hole."));
    }

    private View taskRow(Tasks.Task t) {
        LinearLayout r = row();
        r.setBackground(round(CARD, 14));
        r.setPadding(dp(8), dp(4), dp(2), dp(4));
        TextView pill = pill(t.p);
        pill.setOnClickListener(v -> Tasks.cycle(this, t.id));
        pill.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle("How urgent?").setItems(Tasks.NAMES, (d, i) -> Tasks.edit(this, t.id, k -> k.p = i)).show();
            return true;
        });
        r.addView(pill, new LinearLayout.LayoutParams(dp(64), -2));
        TextView x = text(t.text, 15, INK, false);
        x.setPadding(dp(10), dp(10), dp(4), dp(10));
        x.setOnClickListener(v -> editTask(t));
        r.addView(x, w(1));
        TextView ed = text("✎", 19, INK, false), del = text("✕", 17, 0xFFFF6B6B, true);
        ed.setContentDescription("Edit " + t.text);
        del.setContentDescription("Delete " + t.text);
        ed.setOnClickListener(v -> editTask(t));
        del.setOnClickListener(v -> {
            Tasks.Task gone = Tasks.delete(this, t.id);
            undo = () -> { if (gone != null) Tasks.add(this, List.of(gone)); };
            say("Deleted · tap to undo");
            h.removeCallbacks(forget);
            h.postDelayed(forget, 6000);
        });
        for (TextView b : new TextView[]{ed, del}) {
            b.setGravity(Gravity.CENTER);
            r.addView(b, new LinearLayout.LayoutParams(dp(38), dp(48)));
        }
        TextView done = text("✓", 20, INK, true);
        done.setGravity(Gravity.CENTER);
        done.setContentDescription("Done: " + t.text);
        done.setOnClickListener(v -> Tasks.edit(this, t.id, k -> k.done = System.currentTimeMillis()));
        r.addView(done, new LinearLayout.LayoutParams(dp(44), dp(48)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        r.setLayoutParams(lp);
        return r;
    }

    private void editTask(Tasks.Task t) {
        EditText e = new EditText(this);
        e.setText(t.text);
        e.setSelection(t.text.length());
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle("Edit").setView(f)
                .setPositiveButton("Save", (d, i) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) Tasks.edit(this, t.id, k -> k.text = s);
                })
                .setNeutralButton("Delete", (d, i) -> Tasks.delete(this, t.id))
                .setNegativeButton("Cancel", null).show();
    }

    private TextView pill(int lv) {
        TextView t = text("", 12, INK, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(8));
        paintPill(t, lv);
        return t;
    }

    private void paintPill(TextView t, int lv) {
        int c = Tasks.color(this, lv);
        t.setBackground(round(c, 10));
        t.setTextColor(Look.ink(c));
        t.setText(Tasks.NAMES[lv]);
    }

    // ---- Button: the same settings as the flash button

    private void button() {
        ScreenBtn b = ScreenBtn.one(p);
        LinearLayout head = row();
        head.addView(text("Floating button", 18, INK, true), w(1));
        head.addView(toggle(b.on ? "On" : "Off", b.on, c -> { b.on = c; keep(b); }));
        col.addView(head);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(round(CARD, 14));
        boolean flat = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        preview = new ScreenBtnView(this, b);
        int g = b.edge == ScreenBtn.BOTTOM ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL : b.edge == ScreenBtn.TOP ? Gravity.TOP | Gravity.CENTER_HORIZONTAL
                : b.edge == ScreenBtn.LEFT ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.END | Gravity.CENTER_VERTICAL;
        stage.addView(preview, new FrameLayout.LayoutParams(dp(flat ? b.len : b.depth), dp(flat ? b.depth : b.len), g));
        col.addView(stage, new LinearLayout.LayoutParams(-1, dp(150)));

        LinearLayout s = section("b_act", "Press", "Hold to talk · taps go through");
        if (s != null) {
            s.addView(note("Hold it, talk, let go. Slide while you hold and the black hole follows your finger; fling it and it takes your whole screen with it. See FX › Drag & fling."));
            s.addView(note("Taps always go through to what's underneath, even on the button."));
            s.addView(flag("Show what was added, with edit and delete", "card", true));
            s.addView(num("How long it stays", "card_s", 8, 3, 30, v -> v + " seconds"));
        }
        s = section("b_where", "Edge & position", ScreenBtn.EDGES[b.edge] + " edge · " + b.pos + "%");
        if (s != null) {
            s.addView(choices(ScreenBtn.EDGES, b.edge, 4, v -> { b.edge = v; keep(b); }));
            s.addView(slider("Position along the edge", 0, 100, b.pos, v -> v + "%", v -> { b.pos = v; b.store(p); }));
            s.addView(slider("Distance from the edge", 0, 200, b.lift, v -> v + " dp", v -> { b.lift = v; b.store(p); }));
            s.addView(toggle("Lock position (no dragging)", b.lockPos, c -> { b.lockPos = c; b.store(p); }));
            s.addView(label("While you type"));
            s.addView(choices(ScreenBtn.KB, b.kb, 1, v -> { b.kb = v; keep(b); }));
        }
        s = section("b_size", "Size & activation area", (flat ? b.len : b.depth) + "×" + (flat ? b.depth : b.len) + " dp");
        if (s != null) {
            s.addView(slider("Button width", 12, 360, flat ? b.len : b.depth, v -> v + " dp", v -> { if (flat) b.len = v; else b.depth = v; b.store(p); fitPreview(b); }));
            s.addView(slider("Button height", 12, 360, flat ? b.depth : b.len, v -> v + " dp", v -> { if (flat) b.depth = v; else b.len = v; b.store(p); fitPreview(b); }));
            s.addView(num("Hold this long to open the black hole", "hold_ms", 250, 0, 2000, v -> v == 0 ? "at once" : v + " ms"));
            s.addView(note("Anything shorter goes straight through to the keyboard or app underneath. Below 180 ms the black hole appears early, but if you let go before 180 ms it still counts as a tap and goes through, so you may see it flicker while typing."));
            int[] scr = {Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density),
                    Math.round(getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density)};
            s.addView(slider("Activation width", 8, scr[0], flat ? b.touchLen : b.touchDepth, v -> v + " dp", v -> { if (flat) b.touchLen = v; else b.touchDepth = v; b.store(p); }));
            s.addView(slider("Activation height", 8, scr[1], flat ? b.touchDepth : b.touchLen, v -> v + " dp", v -> { if (flat) b.touchDepth = v; else b.touchLen = v; b.store(p); }));
            if (Passer.failed) s.addView(note("Taps aren't getting through. Turn Black Hole off and on again in Accessibility settings."));
            s.addView(toggle("Show activation area", b.showArea, c -> { b.showArea = c; b.store(p); }));
            s.addView(btn("Match the button's size", false, v -> {
                float[] vis = new ScreenBtnView(this, b).visibleDp();
                b.touchLen = Math.round(vis[0]);
                b.touchDepth = Math.round(vis[1]);
                keep(b);
            }));
        }
        s = section("b_style", "Style & symbol", ScreenBtn.SHAPES[b.shape] + " · " + (b.symbol.isEmpty() ? "no symbol" : b.symbol));
        if (s != null) {
            s.addView(choices(ScreenBtn.SHAPES, b.shape, 2, v -> { b.shape = v; keep(b); }));
            s.addView(btn("Symbol:  " + (b.symbol.isEmpty() ? "none" : b.symbol) + "   ▼", true, v -> pickSymbol(b)));
            s.addView(slider("Symbol size", 30, 200, b.symSize, v -> v + "%", v -> { b.symSize = v; b.store(p); preview.set(b); }));
            s.addView(toggle("Glassy rim", b.rim, c -> { b.rim = c; b.store(p); preview.set(b); }));
        }
        s = section("b_anim", "Animations", ScreenBtn.IDLE[b.idle] + " · on press: " + ScreenBtn.PRESS[b.press]);
        if (s != null) {
            s.addView(label("While it waits"));
            s.addView(choices(ScreenBtn.IDLE, b.idle, 4, v -> { b.idle = v; keep(b); }));
            s.addView(slider("Speed", 1, 10, b.idleSpeed, v -> v * 20 + "%", v -> { b.idleSpeed = v; b.store(p); preview.set(b); }));
            s.addView(label("When you press it"));
            s.addView(choices(ScreenBtn.PRESS, b.press, 4, v -> { b.press = v; keep(b); preview.post(preview::pressed); }));
        }
    }

    /** Resizes the preview in place while a size slider moves. */
    private void fitPreview(ScreenBtn b) {
        if (preview == null) return;
        boolean flat = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) preview.getLayoutParams();
        lp.width = dp(flat ? b.len : b.depth);
        lp.height = dp(flat ? b.depth : b.len);
        preview.setLayoutParams(lp);
        preview.set(b);
    }

    private void shown(ScreenBtn b) { if (preview != null) preview.set(b); }

    private void keep(ScreenBtn b) { b.store(p); build(true); }

    private void pickSymbol(ScreenBtn b) {
        LinearLayout box = col();
        box.setPadding(dp(14), dp(6), dp(14), dp(6));
        EditText own = new EditText(this);
        own.setSingleLine(true);
        own.setHint("Or type any symbol or emoji");
        box.addView(own);
        AlertDialog[] dlg = {null};
        View.OnClickListener pick = v -> { b.symbol = (String) v.getTag(); dlg[0].dismiss(); keep(b); };
        box.addView(cell("", "None", pick));
        for (String[] group : ScreenBtn.SYMBOLS) {
            box.addView(text(group[0], 13, ACCENT, true));
            LinearLayout line = null;
            int cells = (group.length - 1 + 6) / 7 * 7;
            for (int i = 0; i < cells; i++) {
                if (i % 7 == 0) { line = new LinearLayout(this); box.addView(line); }
                line.addView(i + 1 < group.length ? cell(group[i + 1], group[i + 1], pick) : new View(this), new LinearLayout.LayoutParams(0, dp(44), 1));
            }
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        dlg[0] = new AlertDialog.Builder(this).setTitle("Choose a symbol").setView(sv)
                .setPositiveButton("Use typed", (d, i) -> {
                    String s = own.getText().toString().trim();
                    if (s.isEmpty()) return;
                    b.symbol = s.substring(0, s.offsetByCodePoints(0, Math.min(2, s.codePointCount(0, s.length()))));
                    keep(b);
                }).setNegativeButton("Cancel", null).show();
    }

    private TextView cell(String sym, String label, View.OnClickListener pick) {
        TextView t = text(label, sym.isEmpty() ? 14 : 22, 0xFFF4F4F5, false);
        t.setGravity(Gravity.CENTER);
        t.setTag(sym);
        t.setOnClickListener(pick);
        return t;
    }

    // ---- Black hole

    private void hole() {
        col.addView(btn("Preview it", true, v -> previewHole()));
        boolean nova = p.getInt("style", 0) == 0;
        LinearLayout st = card();
        st.addView(text("Animation", 15, ACCENT, true));
        st.addView(choices(HoleView.STYLES, p.getInt("style", 0), 2, v -> { p.edit().putInt("style", v).apply(); build(true); }));
        st.addView(note(nova ? "An explosion blows your screen away into deep space, then glossy gas falls into a 3D black hole. Your voice drives its jets."
                : "The first one: your screen twists into a vortex around the black hole."));
        LinearLayout s = card();
        s.addView(num("Size", "hole_in", 30, 10, 45, v -> v / 10f + " inches across"));
        s.addView(note("It never gets wider than the screen, so on the folded cover screen it stops at the edges; unfolded you get the full size."));
        if (nova) s.addView(num("Explosion fills the screen in", "boom_ms", 450, 60, 2000, v -> v + " ms"));
        s.addView(num("How fast the hole forms", "form_speed", 100, 40, 500, v -> v + "%"));
        s.addView(num("Spin speed", "spin_speed", 35, 5, 200, v -> v < 25 ? "very slow" : v < 60 ? "slow" : v < 120 ? "medium" : "fast"));
        s.addView(num("Darkness over your screen", "veil", 25, 0, 100, v -> v == 0 ? "clear" : v == 100 ? "black" : v + "%"));
        if (nova) {
            s.addView(num("How strongly your screen shines through", "glow_through", 130, 50, 300, v -> v + "%"));
            s.addView(num("Stars and space clouds", "dust", 60, 0, 100, v -> v == 0 ? "off" : v + "%"));
            s.addView(num("See through the hole itself", "window", 0, 0, 100, v -> v == 0 ? "solid black" : v + "%"));
        }
        if (nova) s.addView(num("Sharpness (lower runs smoother and cooler)", "sharp", 65, 30, 100, v -> v + "%"));
        if (nova) s.addView(flag("Soften by itself when the phone can't keep up", "auto_sharp", true));
        s.addView(flag(nova ? "Blast away what's on my screen" : "Pull what's on my screen into the vortex", "pull", true));
        s.addView(note("Uses a picture of the screen that stays in memory for as long as you hold the button. It's never saved or sent."));
        color(s, "Inner glow", "hot", Look.HOT);
        color(s, nova ? "Middle color" : "Outer glow & vortex", "cool", Look.COOL);
        if (nova) color(s, "Rim & jets", "third", HoleView.THIRD);
        effects(nova);
        ScreenBtn b = ScreenBtn.one(p);
        s = section("b_fx", "Floating button colors", ScreenBtn.COLOR_SRC[b.colorSrc] + " · " + b.opacity + "% solid");
        if (s != null) {
            s.addView(choices(ScreenBtn.COLOR_SRC, b.colorSrc, 2, v -> { b.colorSrc = v; keep(b); }));
            if (b.colorSrc == ScreenBtn.DARK) {
                s.addView(note("Dark red, purple, black, gray and silver flowing into each other."));
                s.addView(slider("Glow", 0, 100, b.glow, v -> v == 0 ? "none" : v + "%", v -> { b.glow = v; b.store(p); shown(b); }));
                s.addView(slider("Wave speed", 1, 10, b.wave, v -> v * 25 + "%", v -> { b.wave = v; b.store(p); shown(b); }));
            } else {
                s.addView(label("Gradient color 1"));
                s.addView(ColorSlider.make(this, b.c1, c -> { b.c1 = c; b.store(p); shown(b); }, null), bar());
                s.addView(label("Gradient color 2"));
                s.addView(ColorSlider.make(this, b.c2, c -> { b.c2 = c; b.store(p); shown(b); }, null), bar());
            }
            s.addView(slider("Button see-through", 5, 100, b.opacity, v -> v + "% solid", v -> { b.opacity = v; b.store(p); shown(b); }));
            s.addView(label("Symbol color"));
            s.addView(ColorSlider.make(this, b.symColor, c -> { b.symColor = c; b.store(p); shown(b); }, null), bar());
            s.addView(slider("Symbol see-through", 0, 100, b.symOpacity, v -> v + "% solid", v -> { b.symOpacity = v; b.store(p); shown(b); }));
        }
        s = section("look", "List & widget colors", "Urgency colors, see-through, flashing");
        if (s != null) {
            for (int i = 0; i < 4; i++) color(s, Tasks.NAMES[i], "lvl" + i, Tasks.COLORS[i]);
            s.addView(flag("Flash urgent things on the widget", "flash", true));
            color(s, "Widget background", "w_bg", Look.W_BG);
            s.addView(num("Widget see-through", "w_op", 78, 0, 100, v -> v + "% solid"));
            color(s, "Widget text", "w_ink", Look.W_INK);
            color(s, "App background", "app_bg", Look.BG);
            s.addView(num("App see-through", "app_op", 100, 0, 100, v -> v + "% solid"));
            color(s, "Accent", "accent", Look.ACCENT);
        }
        LinearLayout sp = section("speed", "Speed check", BtnService.msShown == 0 ? "Hold the button once, then look here" : "Last launch: " + BtnService.msShown + " ms after you touched");
        if (sp != null) {
            sp.addView(text(BtnService.msShown == 0 ? "Hold the floating button once, then come back here."
                    : "The phone passed on your touch after " + BtnService.msHeard + " ms\nThe hold counted after " + BtnService.msHold
                    + " ms (set to " + p.getInt("hold_ms", 250) + ")\nOn screen after " + BtnService.msShown + " ms"
                    + (HoleView.lastFps > 0 ? "\nOpening ran at " + HoleView.lastFps + " frames a second" : "")
                    + (nova ? "\nDrawn at " + HoleView.sharpness(p) + "% sharpness" : ""), 14, INK, false));
            sp.addView(note("If it still feels slow, send me a screenshot of this."));
        }
        LinearLayout v = card();
        v.addView(flag("Show my words while I talk", "live", true));
        v.addView(flag("I'm speaking English (more accurate)", "english", true));
        v.addView(label("When I don't say how urgent it is, use"));
        v.addView(choices(Tasks.NAMES, p.getInt("def_level", 2), 4, k -> { p.edit().putInt("def_level", k).apply(); newLevel = k; build(true); }));
        v.addView(note("Deadlines you mention still count: “before 5 today” goes under Today."));
        v.addView(label("Names and words to spell your way (comma separated)"));
        EditText e = field("e.g. Essington, Tinicum", p.getString("vocab", ""));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence q, int a, int b, int c) { }
            public void onTextChanged(CharSequence q, int a, int b, int c) { }
            public void afterTextChanged(Editable q) { p.edit().putString("vocab", q.toString()).apply(); }
        });
        v.addView(e);
    }

    private void effects(boolean nova) {
        TextView t = text("Effects", 16, INK, true);
        t.setPadding(dp(2), dp(16), 0, 0);
        col.addView(t);
        col.addView(note("Start from a mix, then adjust anything below."));
        col.addView(choices(new String[]{"Calm", "Storm", "Chaos"}, -1, 3, k -> {
            int[][] m = {{8, 20, 10, 1500, 20, 1, 8, 20, 10, 15, 2500, 10, 5}, {40, 70, 35, 500, 45, 4, 22, 40, 30, 60, 1000, 35, 20},
                    {60, 100, 90, 220, 60, 8, 35, 100, 100, 100, 600, 60, 40}};
            String[] key = {"quake_in", "shards", "rumble", "zap_ms", "zap_big", "zap_tiny", "zap_flash", "embers", "meteors", "galaxy", "shock_ms", "shock_big", "shock_in"};
            SharedPreferences.Editor e = p.edit().putBoolean("zap", true).putBoolean("shocks", true);
            for (int i = 0; i < key.length; i++) e.putInt(key[i], m[k][i]);
            e.apply();
            build(true);
            Toast.makeText(this, new String[]{"Calm", "Storm", "Chaos"}[k] + " set", Toast.LENGTH_SHORT).show();
        }));
        LinearLayout s;
        if (nova) {
            s = section("fx_q", "Earthquake", p.getInt("quake_in", 40) / 10f + " inches · rumble " + p.getInt("rumble", 35) + "%");
            if (s != null) {
                s.addView(num("How far things fly during the explosion", "quake_in", 40, 0, 80, v -> v == 0 ? "off" : v / 10f + " inches"));
                s.addView(num("Crumble the screen into pieces", "shards", 70, 0, 100, v -> v == 0 ? "stays whole" : v + "%"));
                s.addView(num("Piece size", "piece_mm", 10, 5, 250, v -> v / 10f + " mm"));
                s.addView(num("Quake speed", "quake_speed", 100, 30, 250, v -> v + "%"));
                s.addView(num("Rumble while the hole is there", "rumble", 35, 0, 100, v -> v == 0 ? "off" : v + "%"));
                s.addView(note("These move your screen, so “Blast away what's on my screen” has to be on above. Rumbling grows with your voice."));
            }
        }
        s = section("fx_g", "Galaxy shake & random quakes", p.getBoolean("shocks", true) ? "about every " + p.getInt("shock_ms", 1000) + " ms" : "random quakes off");
        if (s != null) {
            s.addView(num("How hard the galaxy itself shakes", "galaxy", 60, 0, 150, v -> v == 0 ? "off" : v + "%"));
            s.addView(flag("Random quakes while the hole is there", "shocks", true));
            s.addView(num("One about every", "shock_ms", 1000, 250, 5000, v -> v + " ms"));
            s.addView(num("Big ones", "shock_big", 35, 0, 100, v -> v + "% of them"));
            if (nova) s.addView(num("How far big ones throw your screen", "shock_in", 20, 0, 60, v -> v == 0 ? "off" : v / 10f + " inches"));
            if (nova) s.addView(note("Big random quakes also crumble the screen, as much as “Crumble the screen into pieces” is set to."));
        }
        s = section("fx_m", "Drag & fling", p.getBoolean("magnet", true) ? "follows " + p.getInt("trail3_in", 12) / 10f + " inches behind your finger" : "off");
        if (s != null) {
            s.addView(flag("The hole follows my finger while I hold", "magnet", true));
            s.addView(num("How far it trails behind", "trail3_in", 12, 0, 40, v -> v / 10f + " inches"));
            s.addView(flag("Settle below my finger when I pause", "rest_below", true));
            s.addView(num("Magnet strength", "magnet_pull", 100, 20, 400, v -> v + "%"));
            s.addView(num("Its size while you drag it", "drag_size", 70, 20, 100, v -> v + "%"));
            s.addView(num("How hard a fling has to be", "fling_hard", 3, 1, 15, v -> v + " inches a second"));
            s.addView(num("Reaches and grabs the edge in", "grab2_ms", 100, 20, 1000, v -> v + " ms"));
            s.addView(num("Then sucks the screen in for", "suck_ms", 3000, 100, 10000, v -> v < 1000 ? v + " ms" : v / 100 / 10f + " seconds"));
            s.addView(num("Far edge the stream comes from", "stream_span", 80, 10, 100, v -> v + "% of its height"));
            s.addView(num("How thick the stream is", "stream_thick", 45, 0, 100, v -> v == 0 ? "off" : v + "%"));
            s.addView(note("Taps don't stop it. An edge gesture (yours in PyroPhone, or back) makes it fizzle out: everything floats up and blows away. Your recording is saved either way."));
            s.addView(num("After an edge gesture, things float for", "hang_ms", 2500, 300, 8000, v -> v / 100 / 10f + " seconds"));
            s.addView(flag("Curved throws follow my curve first", "curve", true));
            s.addView(num("How far around the curve goes", "curve_deg", 45, 10, 180, v -> v + "° (" + (v == 45 ? "1/8 circle" : v == 90 ? "1/4 circle" : v == 180 ? "half circle" : "45° = 1/8") + ")"));
            s.addView(num("The curve takes", "curve2_ms", 130, 30, 1000, v -> v + " ms"));
            s.addView(num("Size of the tiny black hole", "portal_in", 5, 2, 15, v -> v / 10f + " inches"));
            s.addView(label("Flinging it"));
            s.addView(choices(new String[]{"Saves what I said", "Throws it away"}, p.getInt("fling_act", 0), 2, v -> { p.edit().putInt("fling_act", v).apply(); build(true); }));
            s.addView(note("Try it in “Preview it” at the top: slide and fling there without recording."));
        }
        s = section("fx_v", "Vibration", Haptics.enabled(this) ? p.getInt("hp_all", 100) + "% strength" : "off");
        if (s != null) {
            s.addView(flag("Vibration", "buzz", true));
            s.addView(num("Overall strength", "hp_all", 100, 10, 200, v -> v + "%"));
            feel(s, "When it opens", "hp_open", 90, 38);
            feel(s, "When you let go", "hp_close", 70, 60);
            feel(s, "Steady hum the whole time", "hp_hum", 15, 700);
            feel(s, "Opening earthquake", "hp_great", 100, 700);
            feel(s, "Random quakes (small ones buzz less)", "hp_shock", 90, 500);
            feel(s, "Lightning", "hp_bolt", 60, 34);
            feel(s, "Dragging and flinging", "hp_drag", 80, 300);
            s.addView(note("Let go of a slider to feel it. The microphone also picks up buzzing; the app filters most of it out, but if your words come out wrong, lower the hum first."));
        }
        s = section("fx_z", "Lightning", p.getBoolean("zap", true) ? "every " + p.getInt("zap_ms", 500) + " ms" : "off");
        if (s != null) {
            s.addView(flag("Lightning", "zap", true));
            s.addView(num("A strike every", "zap_ms", 500, 100, 3000, v -> v + " ms"));
            s.addView(num("Huge bolts", "zap_big", 45, 0, 100, v -> v + "% of strikes"));
            s.addView(num("Tiny zigzags per strike, up to", "zap_tiny", 4, 0, 12, v -> v + ""));
            s.addView(num("Bolt size", "zap_size", 100, 30, 300, v -> v + "%"));
            s.addView(num("Glow", "zap_glow", 85, 0, 200, v -> v + "%"));
            s.addView(num("Screen flash with huge bolts", "zap_flash", 22, 0, 60, v -> v == 0 ? "off" : v + "%"));
            color(s, "Lightning color", "zap_col", Sky.BOLT);
            s.addView(note("Full-screen flashes are held under three a second, since faster ones can trigger seizures in some people."));
        }
        s = section("fx_x", "More effects", "Embers, meteors, voice rings, color drift");
        if (s != null) {
            s.addView(num("Embers spiralling in", "embers", 40, 0, 100, v -> v == 0 ? "off" : v + "%"));
            s.addView(num("Meteors", "meteors", 30, 0, 100, v -> v == 0 ? "off" : v + "%"));
            s.addView(flag("Rings of light when I speak up", "rings", true));
            s.addView(num("Colors drift through the rainbow", "drift", 0, 0, 100, v -> v == 0 ? "off" : v + "%"));
        }
    }

    private void feel(LinearLayout to, String name, String key, int def, int ms) {
        LinearLayout l = slider(name, 0, 100, p.getInt(key, def), v -> v == 0 ? "off" : v + "%", v -> {
            p.edit().putInt(key, v).apply();
            h.removeCallbacksAndMessages("feel");
            h.postDelayed(() -> Haptics.once(this, ms, v / 100f), "feel", 180);
        });
        to.addView(l);
    }

    /** Just the animation: no microphone. */
    private void previewHole() {
        FrameLayout top = (FrameLayout) getWindow().getDecorView();
        HoleView hv = new HoleView(this);
        long t0 = android.os.SystemClock.uptimeMillis();
        hv.setLevel(() -> 0.25f + 0.25f * (float) Math.sin((android.os.SystemClock.uptimeMillis() - t0) / 260.0));
        Runnable end = () -> { hv.haptics.letGo(); hv.collapse(() -> { hv.haptics.stop(false); top.removeView(hv); }); };
        Grip grip = new Grip(hv);
        EdgeSwipe edge = new EdgeSwipe();
        hv.setOnTouchListener((v, e) -> {
            if (hv.closing()) {
                if (hv.flung() && edge.on(e, hv.getWidth(), hv.getHeight(), HoleView.dpi(this))) hv.fizzle();
                return true;
            }
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    h.removeCallbacks(end);   // it stays for as long as you play with it
                    grip.begin(e.getRawX(), e.getRawY());
                    break;
                case android.view.MotionEvent.ACTION_MOVE: grip.move(e); break;
                case android.view.MotionEvent.ACTION_UP:
                    float[] f = grip.end(e);
                    if (f != null) hv.fling(f[0], f[1], f[2], () -> { hv.haptics.stop(false); top.removeView(hv); });
                    else h.postDelayed(end, 6000);   // a tap does nothing
                    break;
                default: h.postDelayed(end, 2000);
            }
            return true;
        });
        if (p.getBoolean("pull", true) && root.getWidth() > 0) {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(top.getWidth(), top.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            c.drawColor(p.getInt("app_bg", Look.BG));
            try { top.draw(c); hv.setScreen(b); } catch (RuntimeException ignored) { }
        }
        top.addView(hv, new FrameLayout.LayoutParams(-1, -1));
        hv.arm();
        hv.haptics.start(0);
        h.postDelayed(end, 8000);
    }

    // ---- Setup

    private void setup() {
        boolean key = !Look.key(this).isEmpty();
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean svc = BtnService.enabled(this);
        LinearLayout s = card();
        s.addView(text((key ? "✓ " : "1 · ") + "Groq key", 16, key ? OK : INK, true));
        s.addView(note("The same key Voice Type uses. Copy it from Voice Type › ⚙ and paste it here."));
        EditText e = field("Paste key (starts with gsk_)", Look.key(this));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        s.addView(e);
        s.addView(btn("Save key", !key, v -> {
            p.edit().putString("key", e.getText().toString().trim()).apply();
            build(true);
            Inbox.run(this, false);
        }));
        s.addView(btn("Get a free key", false, v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))));

        s = card();
        s.addView(text((mic ? "✓ " : "2 · ") + "Microphone", 16, mic ? OK : INK, true));
        if (!mic) s.addView(btn("Allow microphone", true, v -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1)));

        s = card();
        s.addView(text((svc ? "✓ " : "3 · ") + "Floating button", 16, svc ? OK : INK, true));
        s.addView(btn("Open Accessibility settings", !svc, v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        s.addView(note("Turn on Black Hole under Installed apps. If it's greyed out, open app info below, tap ⋮ › Allow restricted settings, and try again."));
        s.addView(btn("Open app info", false, v -> appInfo()));
        s.addView(note("If your phone switches it off by itself, open app info › Battery and let it run in the background."));
        selfRepair();
        String why = Health.why(this);
        if (!why.isEmpty()) {
            s = section("why2", "Why it stopped", "The last times the phone closed Black Hole");
            if (s != null) {
                TextView t = text(why, 12, INK, false);
                t.setTextIsSelectable(true);
                s.addView(t);
            }
        }
        col.addView(note("Speech goes to Groq to become text and points. The list itself stays on this phone. Version " + Updater.versionName(this) + "."));
    }

    /** One tap, once: after that the button switches itself back on when the phone closes it. */
    private void selfRepair() {
        boolean ok = Repair.allowed(this);
        LinearLayout s = card();
        s.addView(text((ok ? "✓ " : "4 · ") + "Self-repair", 16, ok ? OK : INK, true));
        if (ok) {
            long at = Repair.last(this);
            s.addView(note("If your phone closes Black Hole, the button comes back by itself: when you unlock (with PyroPhone running), when you open this app, or within about half an hour."
                    + (at == 0 ? "" : "\nLast brought back " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date(at)) + ".")));
            return;
        }
        int st = Shell.state(this);
        s.addView(note("Lets Black Hole switch its own button back on after your phone closes it. Needs Shizuku once; afterwards Shizuku doesn't have to be running."));
        if (st == Shell.NOT_INSTALLED) s.addView(note("Shizuku isn't installed on this phone."));
        else if (st == Shell.NOT_RUNNING) s.addView(btn("Start Shizuku first", true, v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage(Shell.PKG);
            if (i != null) startActivity(i);
        }));
        else s.addView(btn("Turn on self-repair", true, v -> {
            if (Shell.state(this) != Shell.READY) {
                try { rikka.shizuku.Shizuku.requestPermission(5); } catch (RuntimeException e) { build(true); }
                return;
            }
            grantRepair();
        }));
    }

    private void grantRepair() {
        new Thread(() -> {
            String bad = Repair.grant(this);
            h.post(() -> {
                if (isDestroyed()) return;
                Toast.makeText(this, bad.isEmpty() ? "Self-repair is on" : bad, Toast.LENGTH_LONG).show();
                build(true);
            });
        }).start();
    }

    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener shizukuSaid = (code, r) -> {
        if (r == PackageManager.PERMISSION_GRANTED) grantRepair(); else h.post(() -> build(true));
    };

    private void appInfo() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        build(true);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Toast.makeText(this, "Allow Microphone in App info › Permissions", Toast.LENGTH_LONG).show();
            appInfo();
        }
    }

    // ---- Home screen

    private void addWidget() {
        AppWidgetManager m = getSystemService(AppWidgetManager.class);
        if (!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this, ListWidget.class), null, null))
            Toast.makeText(this, "Hold an empty spot on your Home screen › Widgets › Black Hole", Toast.LENGTH_LONG).show();
    }

    private void addShortcut() {
        ShortcutManager m = getSystemService(ShortcutManager.class);
        ShortcutInfo i = new ShortcutInfo.Builder(this, "open-pinned").setShortLabel("Black Hole")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(new Intent(Intent.ACTION_MAIN).setClass(this, MainActivity.class)).build();
        if (m == null || !m.isRequestPinShortcutSupported() || !m.requestPinShortcut(i, null))
            Toast.makeText(this, "Your Home screen doesn't allow this. Drag Black Hole from the app drawer instead.", Toast.LENGTH_LONG).show();
    }

    // ---- Update

    private void updatePage() {
        LinearLayout u = card();
        Button go = btn(updateReady ? "Update now" : "Check for update", updateReady, v -> update());
        u.addView(go);
        u.addView(note("You have version " + Updater.versionName(this) + "."));
        if (!updateReady && !busy) new Thread(() -> {   // look quietly while you're here
            boolean newer = Updater.latestVersion() > Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (!newer) return;
                updateReady = true;
                go.setText("Update now");
                go.setBackground(round(ACCENT, 12));
                go.setTextColor(Look.ink(ACCENT));
            });
        }).start();

        TextView t = text("Notes", 18, INK, true);
        t.setPadding(dp(2), dp(18), 0, 0);
        col.addView(t);
        col.addView(note("Tap the box to cross a note off. Tap a note to change or delete it."));
        for (Notes.Section s : Notes.all(this)) notes(s);
        col.addView(btn("＋ New section", false, v -> ask("New section", "Name, e.g. Watch ideas", "", false, name -> {
            Notes.change(this, l -> l.add(Notes.section(name)));
            build(true);
        }, null)));
    }

    private void notes(Notes.Section s) {
        LinearLayout c = card();
        LinearLayout head = row();
        int left = 0;
        for (Notes.Note n : s.notes) if (!n.done) left++;
        head.addView(text(s.name + (left > 0 ? " · " + left : ""), 16, ACCENT, true), w(1));
        TextView ed = text("✎", 19, MUTED, false);
        ed.setGravity(Gravity.CENTER);
        ed.setContentDescription("Rename or delete " + s.name);
        ed.setOnClickListener(v -> ask("Section", "Name", s.name, false, name -> {
            Notes.in(this, s.id, x -> x.name = name);
            build(true);
        }, () -> {
            int[] at = {0};
            Notes.change(this, l -> {
                for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(s.id)) { at[0] = i; l.remove(i); break; }
            });
            build(true);
            undoable(() -> Notes.change(this, l -> l.add(Math.min(at[0], l.size()), s)));
        }));
        head.addView(ed, new LinearLayout.LayoutParams(dp(44), dp(44)));
        c.addView(head);

        for (int pass = 0; pass < 2; pass++) for (Notes.Note n : s.notes) if (n.done == (pass == 1)) c.addView(noteRow(s, n));   // crossed off ones sink

        LinearLayout add = row();
        EditText in = field("Add a note", drafts.getOrDefault(s.id, ""));
        in.setSingleLine(false);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMaxLines(6);
        in.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence q, int a, int b, int d) { }
            public void onTextChanged(CharSequence q, int a, int b, int d) { }
            public void afterTextChanged(Editable q) { drafts.put(s.id, q.toString()); }
        });
        add.addView(in, w(1));
        Button ok = btn("Submit", true, v -> {
            String x = in.getText().toString().trim();
            if (x.isEmpty()) return;
            drafts.remove(s.id);
            Notes.in(this, s.id, k -> k.notes.add(Notes.note(x)));
            build(true);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(92), -2);
        lp.leftMargin = dp(8);
        add.addView(ok, lp);
        c.addView(add);
    }

    private View noteRow(Notes.Section s, Notes.Note n) {
        LinearLayout r = row();
        r.setGravity(Gravity.TOP);
        android.widget.CheckBox box = new android.widget.CheckBox(this);
        box.setChecked(n.done);
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(n.done ? ACCENT : MUTED));
        box.setContentDescription((n.done ? "Bring back: " : "Cross off: ") + n.text);
        box.setOnCheckedChangeListener((b, on) -> {
            Notes.in(this, s.id, x -> { for (Notes.Note k : x.notes) if (k.id.equals(n.id)) k.done = on; });
            h.post(rebuild);
        });
        r.addView(box, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = text(n.text, 15, n.done ? MUTED : INK, false);
        if (n.done) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        t.setPadding(dp(2), dp(11), dp(4), dp(11));
        t.setOnClickListener(v -> ask("Note", "", n.text, true, x -> {
            Notes.in(this, s.id, q -> { for (Notes.Note k : q.notes) if (k.id.equals(n.id)) k.text = x; });
            build(true);
        }, () -> {
            int[] at = {0};
            Notes.in(this, s.id, q -> {
                for (int i = 0; i < q.notes.size(); i++) if (q.notes.get(i).id.equals(n.id)) { at[0] = i; q.notes.remove(i); break; }
            });
            build(true);
            undoable(() -> Notes.in(this, s.id, q -> q.notes.add(Math.min(at[0], q.notes.size()), n)));
        }));
        r.addView(t, w(1));
        return r;
    }

    private void undoable(Runnable back) {
        undo = () -> { back.run(); build(true); };
        say("Deleted · tap to undo");
        h.removeCallbacks(forget);
        h.postDelayed(forget, 6000);
    }

    /** A small box to type in. delete = null leaves that button out. */
    private void ask(String title, String hint, String now, boolean lines, Consumer<String> save, Runnable delete) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (lines ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setText(now);
        e.setSelection(now.length());
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(title).setView(f)
                .setPositiveButton("Save", (d, i) -> {
                    String x = e.getText().toString().trim();
                    if (!x.isEmpty()) save.accept(x);
                }).setNegativeButton("Cancel", null);
        if (delete != null) b.setNeutralButton("Delete", (d, i) -> delete.run());
        AlertDialog d = b.create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
        e.requestFocus();
    }

    private void say(String s) {
        if (!s.startsWith("Deleted")) undo = null;
        status.setText(s); status.setVisibility(View.VISIBLE);
    }

    private void update() {
        if (busy) return;
        busy = true;
        say("Checking for update…");
        new Thread(() -> {
            int latest = Updater.latestVersion(), mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                busy = false;
                if (latest > mine) { install(); return; }
                say(latest < 0 ? "Couldn't reach GitHub. Try again." : "You're on the latest version (" + Updater.versionName(this) + ")");
                h.postDelayed(() -> { if (!busy) status.setVisibility(View.GONE); }, 3000);
            });
        }).start();
    }

    private void install() {
        if (!Updater.ensurePermission(this)) { say("Allow Black Hole to install updates, then tap Update again"); return; }
        busy = true;
        say("Downloading…");
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, m -> runOnUiThread(() -> say(m)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; say("Download failed. Tap Update to try again."); });
            }
        }).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) { route(i); build(false); return; }
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) startActivity(ask);
            busy = false;
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            say("Install didn't finish. Tap Update to try again.");
        }
    }

    // ---- small pieces

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    private static LinearLayout.LayoutParams w(float x) { return new LinearLayout.LayoutParams(0, -2, x); }

    private LinearLayout.LayoutParams bar() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        lp.setMargins(0, dp(4), 0, dp(4));
        return lp;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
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

    private TextView note(String s) { return text(s, 12, MUTED, false); }

    private TextView label(String s) { TextView t = text(s, 13, INK, false); t.setPadding(0, dp(10), 0, dp(2)); return t; }

    private EditText field(String hint, String val) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(val);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        return e;
    }

    private Button btn(String s, boolean filled, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinHeight(dp(48));
        b.setStateListAnimator(null);
        GradientDrawable g = round(filled ? ACCENT : 0, 12);
        if (!filled) g.setStroke(dp(1), MUTED);
        b.setBackground(g);
        b.setTextColor(filled ? Look.ink(ACCENT) : INK);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = col();
        c.setPadding(dp(12), dp(10), dp(12), dp(10));
        c.setBackground(round(CARD, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        col.addView(c, lp);
        return c;
    }

    /** A card that opens and closes. Null while closed. */
    private LinearLayout section(String key, String title, String sum) {
        LinearLayout c = card();
        boolean on = open.contains(key);
        LinearLayout head = row();
        LinearLayout t = col();
        t.addView(text(title, 15, ACCENT, true));
        if (!on) { TextView s = note(sum); s.setMaxLines(2); s.setEllipsize(TextUtils.TruncateAt.END); t.addView(s); }
        head.addView(t, w(1));
        head.addView(text(on ? "▲" : "▼", 14, MUTED, false));
        head.setOnClickListener(v -> { if (!open.remove(key)) open.add(key); build(true); });
        c.addView(head);
        return on ? c : null;
    }

    private LinearLayout choices(String[] names, int sel, int per, IntConsumer on) {
        LinearLayout box = col(), r = null;
        for (int i = 0; i < names.length; i++) {
            if (i % per == 0) { r = new LinearLayout(this); r.setBaselineAligned(false); box.addView(r); }
            int n = i;
            Button b = btn(names[i], i == sel, v -> on.accept(n));
            b.setTextSize(13);
            b.setPadding(dp(4), dp(6), dp(4), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            r.addView(b, lp);
        }
        return box;
    }

    private Switch toggle(String s, boolean on, Consumer<Boolean> set) {
        Switch t = new Switch(this);
        t.setText(s);
        t.setTextColor(INK);
        t.setTextSize(14);
        t.setChecked(on);
        t.setPadding(0, dp(9), 0, dp(9));
        t.setOnCheckedChangeListener((b, c) -> set.accept(c));
        return t;
    }

    private Switch flag(String s, String key, boolean def) {
        return toggle(s, p.getBoolean(key, def), c -> { p.edit().putBoolean(key, c).apply(); ListWidget.refresh(this); });
    }

    private LinearLayout num(String name, String key, int def, int min, int max, IntFunction<String> fmt) {
        return slider(name, min, max, p.getInt(key, def), fmt, v -> {
            p.edit().putInt(key, v).apply();
            if (key.equals("app_op")) getWindow().setBackgroundDrawable(new ColorDrawable(Look.alpha(p.getInt("app_bg", Look.BG), v)));
        });
    }

    /** Nothing is rebuilt while or after sliding, so the page stays put. Tap the number to type an exact one. */
    private LinearLayout slider(String name, int min, int top, int val, IntFunction<String> fmt, IntConsumer on) {
        int max = Math.max(top, val);
        LinearLayout box = col();
        box.setPadding(0, dp(8), 0, 0);
        LinearLayout head = row();
        head.addView(text(name, 13, INK, false), w(1));
        TextView v = text(fmt.apply(val), 13, ACCENT, true);
        v.setPadding(dp(14), dp(6), 0, dp(6));
        head.addView(v);
        box.addView(head);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(val - min);
        s.setContentDescription(name);
        s.setPadding(s.getPaddingLeft(), dp(12), s.getPaddingRight(), dp(12));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int x, boolean user) { v.setText(fmt.apply(x + min)); on.accept(x + min); }
            public void onStartTrackingTouch(SeekBar b) { }
            public void onStopTrackingTouch(SeekBar b) {
                if (name.startsWith("Sharpness")) p.edit().remove("auto_q").apply();
                ListWidget.refresh(MainActivity.this);
            }
        });
        holdStill(s);
        v.setOnClickListener(k -> {
            EditText e = new EditText(this);
            e.setInputType(InputType.TYPE_CLASS_NUMBER);
            e.setText(String.valueOf(s.getProgress() + min));
            e.setSelectAllOnFocus(true);
            FrameLayout f = new FrameLayout(this);
            f.setPadding(dp(20), dp(8), dp(20), 0);
            f.addView(e);
            new AlertDialog.Builder(this).setTitle(name + " (" + min + " to " + max + ")").setView(f)
                    .setPositiveButton("Set", (d, i) -> {
                        try {
                            s.setProgress(Math.max(min, Math.min(max, Integer.parseInt(e.getText().toString().trim()))) - min);
                            ListWidget.refresh(this);
                        } catch (NumberFormatException ignored) { }
                    }).setNegativeButton("Cancel", null).show();
        });
        box.addView(s);
        return box;
    }

    /** Keeps the page from scrolling away with a slider unless the finger is clearly going up or down. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void holdStill(SeekBar s) {
        float[] at = {0, 0};
        s.setOnTouchListener((q, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                at[0] = e.getRawX();
                at[1] = e.getRawY();
                q.getParent().requestDisallowInterceptTouchEvent(true);
            } else if (a == android.view.MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(e.getRawX() - at[0]), dy = Math.abs(e.getRawY() - at[1]);
                if (dx < dp(8) && dy > dp(24)) q.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
    }

    private void color(LinearLayout to, String name, String key, int def) {
        to.addView(label(name));
        to.addView(ColorSlider.make(this, p.getInt(key, def), c -> p.edit().putInt(key, c).apply(),
                () -> { ListWidget.refresh(this); h.post(rebuild); }), bar());
    }
}
