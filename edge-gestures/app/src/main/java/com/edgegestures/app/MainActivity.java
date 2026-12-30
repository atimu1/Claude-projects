package com.edgegestures.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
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

/**
 * Tabs live in a small orb floating bottom-left; hold it and they fan out around it: Edge Gestures, Panels, Button Mapping and App. They sit slim;
 * touch them and they pop out into a wheel you slide your thumb along.
 * Each has its own list down the left, and the chosen item's options fill the page.
 */
public class MainActivity extends Activity {

    interface Num { void set(int v); }
    interface Fmt { String f(int v); }
    interface Pick { void pick(String code); }

    static final int GESTURES = 0, PANELS = 1, BUTTONS = 2, SCREEN = 3, APP = 4, UPDATE = 5;
    static final String[] TAB_NAMES = {"Edge Gestures", "Panels", "Button Mapping", "Screen Buttons", "App", "Update"};
    static final int TAB_UPDATE = -2;
    private static final int TAB_FEEL = -1, TAB_FX = -3, TAB_UNI = -4, PTAB_LOOK = -10, PTAB_FX = -11;
    private static final int REQ_BIND = 71, REQ_CONFIG = 72, REQ_CLOUD_NEW = 73, REQ_CLOUD_OPEN = 74;
    private String cloudFor;

    /** Which binder tab is open. The app always starts on Edge Gestures. */
    private int mode = GESTURES;
    private final ButtonsTab buttonsTab = new ButtonsTab(this);
    private final ScreenBtnTab screenTab = new ScreenBtnTab(this);
    private TabWheel tabs;
    private boolean appSeen;
    private FrameLayout bookFrame;
    private int ptab = 0;
    private List<Panel> panels;
    private android.appwidget.AppWidgetHost whost;
    private String pendingPanel;
    private int pendingWidget = -1;
    /** Where a widget goes in an apps panel (-1 = the end / a widgets panel). */
    private int pendingSlot = -1;

    private final Handler h = new Handler(Looper.getMainLooper());
    Store store;
    private List<Zone> zones;
    private int tab = 0;
    /** Which collapsible sections are open, e.g. "swipes". */
    private final Set<String> open = new HashSet<>();

    private LinearLayout root, body, book, rail, pane, sticky;
    private View spine;
    private FxView preview;
    private android.graphics.Bitmap mock;
    /** What a swipe in the preview box plays. */
    private List<String> previewFx;
    private ScrollView railScroll, paneScroll;
    int BG, INK, MUTED, ACCENT, CARD, BTN;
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
        store.upgradeLayout();
        zones = store.zones();
        if (!store.p.contains(Store.K_ZONES)) store.saveZones(zones);
        if (b != null) {   // folding, unfolding or turning the phone keeps your place
            mode = b.getInt("mode");
            tab = b.getInt("tab");
            ptab = b.getInt("ptab");
            buttonsTab.tab = b.getInt("btab");
            screenTab.sel = b.getInt("stab", 0);
        }
        panels = store.panels();
        whost = new android.appwidget.AppWidgetHost(this, Store.WIDGET_HOST_ID);
        open.add("swipes");
        open.add("fxrules");

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        railScroll = new ScrollView(this);
        railScroll.setVerticalScrollBarEnabled(false);
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(dp(3), dp(4), dp(2), dp(110));   // the last tab can scroll up past the orb
        railScroll.addView(rail);
        paneScroll = new ScrollView(this);
        pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setPadding(dp(8), dp(4), dp(14), dp(96));   // room to scroll the last item above the orb
        paneScroll.addView(pane);
        body.addView(railScroll, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.MATCH_PARENT));   // half the old width
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        sticky = new LinearLayout(this);
        sticky.setOrientation(LinearLayout.VERTICAL);
        sticky.setPadding(dp(8), 0, dp(14), 0);
        rightCol.addView(sticky, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightCol.addView(paneScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        body.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        tabs = new TabWheel(this);
        book = new LinearLayout(this);
        book.setOrientation(LinearLayout.HORIZONTAL);
        book.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        spine = new View(this);
        // the tabs float over the page so they can pop out over it
        bookFrame = new FrameLayout(this);
        bookFrame.addView(book, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bookFrame.addView(tabs, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            root.setPadding(0, in.getSystemWindowInsetTop() + dp(6), 0, in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuAnswer);
        onNewIntent(getIntent());
        check(false);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("mode", mode);
        b.putInt("tab", tab);
        b.putInt("ptab", ptab);
        b.putInt("btab", buttonsTab.tab);
        b.putInt("stab", screenTab.sel);
    }

    @Override
    protected void onDestroy() {
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuAnswer);
        super.onDestroy();
    }

    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener shizukuAnswer =
            (code, r) -> runOnUiThread(() -> build(false));

    @Override
    protected void onResume() {
        super.onResume();
        panels = store.panels();   // a note may have been typed in a panel
        build(false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Testing is temporary: it ends when you leave the app.
        if (store.p.getBoolean("test_mode", false)) store.setBool("test_mode", false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(saveZones);
        store.saveZones(zones);
    }

    /** Saves a moment after the last change, so dragging a slider doesn't redraw the bars on every pixel. */
    private void save() {
        h.removeCallbacks(saveZones);
        h.postDelayed(saveZones, 150);
    }

    private void saveNow() {
        h.removeCallbacks(saveZones);
        store.saveZones(zones);
    }

    // ---------------------------------------------------------------- frame

    void build(boolean newTab) {
        final int keepY = newTab ? 0 : paneScroll.getScrollY();
        final int railY = railScroll.getScrollY();
        if (tab >= zones.size()) tab = zones.isEmpty() ? TAB_FEEL : zones.size() - 1;
        BG = store.appBg();
        ACCENT = store.accent();
        BTN = dim(ACCENT, store.p.getInt("btn_bright", 100));
        light = isLight(BG);
        INK = light ? 0xFF1F2933 : 0xFFF5F1E8;
        MUTED = light ? 0xFF5B6670 : 0xFFAAB4BE;
        CARD = light ? 0x14000000 : 0x1FFFFFFF;
        applyBg();

        root.removeAllViews();
        root.addView(topBar());
        if (!serviceOn()) root.addView(setupBanner());
        root.addView(bookFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        buildTabs();
        buildRail();
        pane.removeAllViews();
        sticky.removeAllViews();
        preview = null;
        // Update lives only in the orb now
        if (tab == TAB_UPDATE) tab = 0;
        if (ptab == TAB_UPDATE) ptab = 0;
        if (buttonsTab.tab == TAB_UPDATE) buttonsTab.tab = 0;
        if (mode == UPDATE) {
            updateTab();
        } else if (mode == SCREEN) {
            screenTab.pane(pane);
        } else if (mode == APP) {
            appTab();
        } else if (mode == BUTTONS) {
            buttonsTab.pane(pane);
        } else if (mode == PANELS) {
            if (ptab >= panels.size()) ptab = panels.isEmpty() ? PTAB_LOOK : panels.size() - 1;
            if (ptab >= 0) panelTab(panels.get(ptab));
            else if (ptab == PTAB_LOOK) panelLookTab();
            else if (ptab == PTAB_FX) panelFxTab();
            else updateTab();
        } else if (tab >= 0) zoneTab(tab, zones.get(tab));
        else if (tab == TAB_FEEL) feelTab();
        else if (tab == TAB_FX) fxTab();
        else if (tab == TAB_UNI) universalTab();
        else updateTab();
        paneScroll.post(() -> paneScroll.scrollTo(0, keepY));
        railScroll.post(() -> railScroll.scrollTo(0, railY));
    }

    /** Title on the left, Test switch on the right. */
    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(2), dp(12), dp(6));
        bar.addView(text(store.name(), 18, INK, true), weight(1));
        boolean testing = store.p.getBoolean("test_mode", false);
        TextView test = text(testing ? "● Testing" : "Test", 13, testing ? (isLight(BTN) ? 0xFF1F2933 : 0xFFFFFFFF) : INK, true);
        test.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        if (testing) g.setColor(BTN);
        else g.setStroke(dp(1), MUTED);
        test.setBackground(g);
        test.setContentDescription(testing ? "Stop testing bars" : "Test bars");
        test.setOnClickListener(v -> {
            boolean now = !store.p.getBoolean("test_mode", false);
            store.setBool("test_mode", now);
            if (now) Toast.makeText(this, "Showing every bar. Swipes and buttons buzz and show what they'd do; nothing opens. Leaving the app ends the test.", Toast.LENGTH_LONG).show();
            build(false);
        });
        bar.addView(test);
        return bar;
    }

    private void applyBg() {
        int bg = store.appBgWithAlpha();
        root.setBackgroundColor(bg);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
    }

    private void select(int t) {
        tab = t;
        build(true);
        if (t == TAB_UPDATE) check(true);   // the Update tab is the update button
    }

    private boolean serviceOn() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }

    private View setupBanner() {
        LinearLayout card = card();
        ((LinearLayout.LayoutParams) card.getLayoutParams()).setMargins(dp(10), 0, dp(10), dp(6));
        card.addView(text("Not turned on yet", 16, ACCENT, true));
        card.addView(text("Turn on " + store.name() + " in Accessibility settings (Honor: Accessibility → Installed services). If it's greyed out, open App info → ⋮ → Allow restricted settings first.", 13, INK, false));
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Accessibility settings", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), true), weight(1));
        row.addView(button("App info", v -> startActivity(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))), false), weight(1));
        card.addView(row);
        return card;
    }

    // ---------------------------------------------------------------- left tabs

    private void buildTabs() {
        int n = TAB_NAMES.length;
        int alpha = Math.round(store.p.getInt("tab_solid", 100) * 2.55f);
        int[] fills = new int[n], inks = new int[n];
        for (int i = 0; i < n; i++) {
            boolean sel = i == mode;
            int c = tabColor(i);
            fills[i] = ((sel ? c : dim(c, 62)) & 0xFFFFFF) | (alpha << 24);
            inks[i] = isLight(c) ? 0xFF1F2933 : 0xFFFFFFFF;
        }
        tabs.setTabs(TAB_NAMES, fills, inks, mode, this::openMode);
        applyTabFeel();
        spine.setBackgroundColor(tabColor(mode) | 0xFF000000);
    }

    /** Touch-area height, strip thickness, lift above the bottom edge and slide sensitivity, from the App tab. */
    private void applyTabFeel() {
        int alpha = Math.round(store.p.getInt("orb_solid", 100) * 2.55f);
        tabs.setFeel(store.p.getInt("orb_size", 44), store.p.getInt("orb_right", 18),
                store.p.getInt("orb_bottom", 24), store.p.getInt("orb_ring", 100), alpha);
    }

    /** Each divider gets its own color, stepped around from the accent. */
    private int tabColor(int i) {
        float[] hsv = new float[3];
        Color.colorToHSV(store.p.contains("tab_color") ? store.p.getInt("tab_color", BTN) : BTN, hsv);
        hsv[0] = (hsv[0] + i * 48) % 360;
        return Color.HSVToColor(hsv);
    }

    void openMode(int m) {
        if (m == UPDATE) { mode = m; build(true); check(true); return; }
        if (mode == m) return;
        mode = m;
        build(true);
        railScroll.post(() -> railScroll.scrollTo(0, 0));
    }

    private void buildRail() {
        rail.removeAllViews();
        if (mode == PANELS) { buildPanelRail(); return; }
        if (mode == BUTTONS) { buttonsTab.rail(rail); return; }
        if (mode == SCREEN) { screenTab.rail(rail); return; }
        if (mode == UPDATE) { rail.addView(text("Update", 14, INK, true)); rail.addView(text("Checks for a new build when you open it.", 11, MUTED, false)); return; }
        if (mode == APP) { rail.addView(text("App", 14, INK, true)); rail.addView(text("Colors and name for the whole app.", 11, MUTED, false)); return; }

        // one small switch for every edge bar (not the screen buttons, which have their own)
        boolean live = !store.paused();
        TextView all = text(live ? "● All bars" : "○ All off", 10, live ? (isLight(BTN) ? 0xFF1F2933 : 0xFFFFFFFF) : MUTED, true);
        GradientDrawable ag = new GradientDrawable();
        ag.setCornerRadius(dp(10));
        if (live) ag.setColor(BTN); else ag.setStroke(dp(1), MUTED);
        all.setBackground(ag);
        all.setGravity(Gravity.CENTER);
        all.setPadding(dp(2), dp(3), dp(2), dp(3));
        all.setContentDescription(live ? "Turn all edge bars off" : "Turn all edge bars on");
        all.setOnClickListener(v -> { store.setPaused(live); build(false); });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24));
        alp.setMargins(0, dp(2), 0, dp(4));
        rail.addView(all, alp);

        for (int i = 0; i < zones.size(); i++) rail.addView(zoneTabButton(i));
        rail.addView(plainTab("+ Add bar", false, v -> addBar()));
        View gap = new View(this);
        rail.addView(gap, new LinearLayout.LayoutParams(1, dp(10)));
        rail.addView(plainTab("FX", tab == TAB_FEEL, v -> select(TAB_FEEL)));
        rail.addView(plainTab("Animations", tab == TAB_FX, v -> select(TAB_FX)));
        rail.addView(plainTab("Universal", tab == TAB_UNI, v -> select(TAB_UNI)));
    }

    private GradientDrawable tabBg(boolean selected, int stripe) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(selected ? (BTN & 0x00FFFFFF) | 0x40000000 : CARD);
        if (selected) g.setStroke(dp(2), BTN);
        return g;
    }

    private LinearLayout.LayoutParams tabLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        return lp;
    }

    private View zoneTabButton(int i) {
        Zone z = zones.get(i);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setBackground(tabBg(tab == i, store.resolve(z).color));
        t.setLayoutParams(tabLp());

        View stripe = new View(this);
        GradientDrawable sg = new GradientDrawable();
        sg.setCornerRadius(dp(3));
        sg.setColor(store.resolve(z).color | 0xFF000000);
        stripe.setBackground(sg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(5), ViewGroup.LayoutParams.MATCH_PARENT);
        slp.width = dp(3);
        slp.setMargins(z.side == Zone.LEFT ? dp(2) : 0, dp(6), z.side == Zone.RIGHT ? dp(2) : 0, dp(6));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(3), dp(5), dp(2), dp(5));
        TextView name = text(z.name, 11, INK, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        inner.addView(name);
        inner.addView(text((z.side == Zone.LEFT ? "Left " : "Right ") + Math.min(z.top, z.bottom)
                + "–" + Math.max(z.top, z.bottom) + "%", 9, MUTED, false));
        TextView on = text(z.enabled ? "● On" : "○ Off", 11, z.enabled ? ACCENT : MUTED, true);
        on.setPadding(0, dp(4), 0, dp(2));
        on.setContentDescription((z.enabled ? "Turn off " : "Turn on ") + z.name);
        on.setOnClickListener(v -> { z.enabled = !z.enabled; saveNow(); build(false); });
        inner.addView(on);
        if (!z.enabled) { name.setAlpha(0.45f); stripe.setAlpha(0.35f); }

        if (z.side == Zone.LEFT) {
            t.addView(stripe, slp);
            t.addView(inner, weight(1));
        } else {
            t.addView(inner, weight(1));
            t.addView(stripe, slp);
        }
        t.setOnClickListener(v -> select(i));
        return t;
    }

    View plainTab(String label, boolean selected, View.OnClickListener l) {
        TextView t = text(label, 11, selected ? INK : MUTED, true);
        t.setPadding(dp(5), dp(10), dp(3), dp(10));
        t.setBackground(tabBg(selected, 0));
        t.setLayoutParams(tabLp());
        t.setOnClickListener(l);
        return t;
    }

    private void addBar() {
        Zone z = new Zone();
        z.name = "Bar " + (zones.size() + 1);
        z.color = ColorSlider.fromPos(250 + (zones.size() * 97) % 750);
        z.actions[Zone.OUT] = "back";
        zones.add(z);
        saveNow();
        open.add("position");
        select(zones.size() - 1);
    }

    // ---------------------------------------------------------------- one bar's tab

    private void zoneTab(int i, Zone z) {
        // Name + on/off
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        EditText name = new EditText(this);
        name.setText(z.name);
        name.setTextColor(INK);
        name.setTextSize(18);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { z.name = e.toString(); save(); }
        });
        name.setOnFocusChangeListener((v, f) -> { if (!f) buildRail(); });
        top.addView(name, weight(1));
        Switch on = new Switch(this);
        on.setChecked(z.enabled);
        on.setText(z.enabled ? "On" : "Off");
        on.setTextColor(MUTED);
        on.setOnCheckedChangeListener((b, c) -> { z.enabled = c; saveNow(); build(false); });
        top.addView(on);
        pane.addView(top);
        pane.addView(text((z.side == Zone.LEFT ? "Left" : "Right") + " edge, " + Math.min(z.top, z.bottom)
                + "–" + Math.max(z.top, z.bottom) + "% down the screen, " + z.widthDp + " dp wide. "
                + "Swipes that start in this stretch use this bar's gestures.", 12, MUTED, false));

        // Swipes
        LinearLayout sw = section("swipes", "Swipes", z.count(0, Zone.DIRS) + " set");
        if (sw != null) {
            for (int d = 0; d < Zone.DIRS; d++) actionRow(sw, z, d, Zone.DIR_LABELS[d]);
            sw.addView(text("\"Out\" = away from the edge, toward the middle of the screen. A diagonal with nothing set acts like the nearest straight swipe.", 11, MUTED, false));
        }

        // Swipe & hold
        LinearLayout hold = section("hold", "Swipe & hold", z.count(Zone.DIRS, 2 * Zone.DIRS) + " set");
        if (hold != null) {
            for (int d = 0; d < Zone.DIRS; d++) actionRow(hold, z, d + Zone.DIRS, Zone.DIR_LABELS[d] + " & hold");
            hold.addView(text("Swipe, then keep your finger still for the hold time.", 11, MUTED, false));
            int effHold = store.resolve(z).holdMs > 0 ? store.resolve(z).holdMs : store.holdMs();
            hold.addView(slider(z.ownHold ? "Hold time (this bar)" : "Hold time (universal)", 30, 1200, effHold,
                    v -> v + " ms", v -> { z.holdMs = v; z.ownHold = true; save(); }));
            if (z.ownHold)
                hold.addView(button("Use the universal hold time again", v -> { z.ownHold = false; z.holdMs = 0; saveNow(); build(false); }, false));
        }

        // Position
        LinearLayout pos = section("position", "Height & width",
                Math.min(z.top, z.bottom) + "–" + Math.max(z.top, z.bottom) + "%, " + z.widthDp + " dp");
        if (pos != null) {
            pos.addView(choices(new String[]{"Left edge", "Right edge"}, z.side, 2,
                    v -> { z.side = v; saveNow(); build(false); }));
            pos.addView(slider("Starts at", 0, 100, z.top, v -> v + "% down",
                    v -> { int old = z.top; z.top = v; moveNeighbor(z, old, v, false); save(); }));
            pos.addView(slider("Ends at", 0, 100, z.bottom, v -> v + "% down",
                    v -> { int old = z.bottom; z.bottom = v; moveNeighbor(z, old, v, true); save(); }));
            pos.addView(text("A bar touching this one on the same side moves with it, so the split between top and bottom stays clean.", 11, MUTED, false));
            boolean uW = store.uniOn(z.side, "width") && !z.ownWidth;
            pos.addView(slider(uW ? "Activation width (universal)" : "Activation width", 2, 80,
                    uW ? store.uni(z.side, "width", 18) : z.widthDp, v -> v + " dp",
                    v -> { z.widthDp = v; if (store.uniOn(z.side, "width")) z.ownWidth = true; save(); }));
            if (z.ownWidth && store.uniOn(z.side, "width"))
                pos.addView(button("Use the universal width again", v -> { z.ownWidth = false; saveNow(); build(false); }, false));
            pos.addView(text("Taps pass through however wide it is.", 11, MUTED, false));
        }

        // Keyboard
        LinearLayout kb = section("kb", "While typing", Zone.KB_LABELS[z.kb]);
        if (kb != null) {
            kb.addView(choices(Zone.KB_LABELS, z.kb, 2, v -> { z.kb = v; saveNow(); build(false); }));
            kb.addView(text(kbHelp(z.kb), 11, MUTED, false));
        }

        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, 0);
        row.addView(button("Duplicate", v -> {
            Zone c = z.copy();
            c.id = Zone.newId();
            c.name = z.name + " copy";
            zones.add(i + 1, c);
            saveNow();
            select(i + 1);
        }, false), weight(1));
        row.addView(button("Delete", v -> dialog().setTitle("Delete \"" + z.name + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    zones.remove(i);
                    saveNow();
                    select(zones.isEmpty() ? TAB_FEEL : Math.max(0, i - 1));
                })
                .setNegativeButton("Cancel", null).show(), false), weight(1));
        pane.addView(row);
    }

    /** When a bar's edge moves, the bar on the same side that shared that edge follows. */
    private void moveNeighbor(Zone z, int old, int now, boolean bottomEdge) {
        for (Zone o : zones) {
            if (o == z || o.side != z.side) continue;
            if (bottomEdge && o.top == old) o.top = now;
            else if (!bottomEdge && o.bottom == old) o.bottom = now;
        }
    }

    private void actionRow(LinearLayout parent, Zone z, int slot, String label) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(9), dp(4), dp(9));
        String cur = z.actions[slot];
        r.addView(text(label, 14, INK, false), weight(1));
        TextView val = text(Actions.label(this, cur) + "  ›", 13, cur.isEmpty() ? MUTED : ACCENT, !cur.isEmpty());
        val.setGravity(Gravity.END);
        val.setMaxLines(2);
        r.addView(val, weight(1));
        r.setOnClickListener(v -> pickAction(code -> { z.actions[slot] = code; saveNow(); build(false); }));
        parent.addView(r);
    }

    /** A collapsible card. Returns its body when open, or null when closed. */
    void openSection(String key) { open.add(key); }

    LinearLayout section(String key, String title, String summary) {
        LinearLayout card = card();
        boolean isOpen = open.contains(key);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text(title, 15, ACCENT, true));
        if (!isOpen && summary != null) {
            TextView sum = text(summary, 12, MUTED, false);
            sum.setMaxLines(2);
            sum.setEllipsize(TextUtils.TruncateAt.END);
            titles.addView(sum);
        }
        head.addView(titles, weight(1));
        head.addView(text(isOpen ? "▲" : "▼", 14, MUTED, false));
        head.setOnClickListener(v -> {
            if (!open.remove(key)) open.add(key);
            build(false);
        });
        card.addView(head);
        pane.addView(card);
        return isOpen ? card : null;
    }

    private String kbHelp(int kb) {
        switch (kb) {
            case Zone.KB_HIDE: return "Gone while you type, so it never touches keys.";
            case Zone.KB_ONLY: return "Only there while you type, sitting right on top of the keyboard.";
            case Zone.KB_MOVE: return "Always there; while you type it jumps up to sit right on top of the keyboard.";
            default: return "Stays put, even over the keyboard. Taps on edge keys still go through.";
        }
    }

    void pickAction(Pick done) {
        dialog().setTitle("What should it do?")
                .setItems(Actions.LABELS, (d, w) -> {
                    String code = Actions.CODES[w];
                    if (Actions.APP.equals(code)) pickApp(done);
                    else if (Actions.PANEL.equals(code)) pickPanel(done);
                    else done.pick(code);
                }).show();
    }

    private void pickPanel(Pick done) {
        panels = store.panels();
        if (panels.isEmpty()) {
            Toast.makeText(this, "Make a panel in the Panels tab first", Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[panels.size()];
        for (int i = 0; i < names.length; i++) names[i] = panels.get(i).name;
        dialog().setTitle("Open which panel?")
                .setItems(names, (d, w) -> done.pick(Actions.PANEL + ":" + panels.get(w).id))
                .show();
    }

    private void withApps(Runnable r) {
        if (apps != null) { r.run(); return; }
        Toast.makeText(this, "Loading your apps…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<String[]> list = new ArrayList<>();
            for (String entry : PanelOverlay.loadAll(this)) list.add(new String[]{PanelOverlay.labelFor(this, entry), entry});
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

    // ---------------------------------------------------------------- feel & colors tab

    // ---------------------------------------------------------------- Universal tab

    /** Settings for every bar, then for all left bars and all right bars. A bar changed by itself keeps its own. */
    private void universalTab() {
        pane.addView(text("Universal", 20, INK, true));
        pane.addView(text("Set things once for many bars. If you then change one bar by itself, that bar keeps its own setting (it says so on the bar, with a button to go back to universal).", 12, MUTED, false));

        if (!uniSeen) { uniSeen = true; open.add("uni_all"); }
        LinearLayout all = section("uni_all", "All bars", store.holdMs() + " ms hold · " + store.swipeDp() + " dp swipe");
        if (all != null) {
            all.addView(slider("Hold time", 30, 1200, store.holdMs(),
                    v -> v + " ms", v -> store.setInt("hold_ms", v)));
            all.addView(text("How long to keep still after a swipe for the \"& hold\" gestures. Lower opens them faster; too low and a normal swipe that pauses for a moment may count as a hold.", 11, MUTED, false));
            all.addView(slider("Swipe distance", 8, 90, store.swipeDp(),
                    v -> v + " dp", v -> store.setInt("swipe_dp", v)));
            all.addView(text("How far your finger travels before it counts as a swipe.", 11, MUTED, false));
            all.addView(slider("Diagonal sensitivity", 0, 100, store.diagSensitivity(),
                    v -> "Out allows " + Math.round(60 - v * 0.5) + "° of tilt", v -> store.setInt("diag_sens", v)));
            all.addView(text("Lower = a slightly angled Out swipe stays Out (Back). Higher = diagonals trigger more easily.", 11, MUTED, false));
        }
        for (int side : new int[]{Zone.LEFT, Zone.RIGHT}) uniSide(side);
    }

    private boolean uniSeen;

    private void uniSide(int side) {
        String nm = side == Zone.LEFT ? "Left" : "Right";
        int n = 0, own = 0;
        for (Zone z : zones) if (z.side == side) { n++; if (z.ownWidth || z.ownHold || z.ownColor || z.ownOpacity) own++; }
        LinearLayout sec = section("uni_" + nm, nm + " edge bars", n + " bar" + (n == 1 ? "" : "s")
                + (own > 0 ? " · " + own + " with their own settings" : ""));
        if (sec == null) return;
        sec.addView(uniRow(side, "width", "Same activation width", 2, 80, 18, v -> v + " dp"));
        sec.addView(uniRow(side, "hold", "Same hold time", 30, 1200, store.holdMs(), v -> v + " ms"));
        sec.addView(uniRow(side, "op", "Same see-through", 0, 100, 25, v -> v == 0 ? "invisible" : v + "% solid"));
        sec.addView(toggle("Same color", store.uniOn(side, "color"), c -> { store.setBool(Store.uniKey(side, "color") + "_on", c); build(false); }));
        if (store.uniOn(side, "color"))
            sec.addView(colorSlider(store.uni(side, "color", 0xFF4FB3A9), c -> store.setInt(Store.uniKey(side, "color"), c)));
        if (own > 0) sec.addView(button("Make all " + nm.toLowerCase() + " bars use these again", v -> {
            for (Zone z : zones) if (z.side == side) { z.ownWidth = z.ownHold = z.ownColor = z.ownOpacity = false; z.holdMs = 0; }
            saveNow();
            build(false);
        }, false));
    }

    private View uniRow(int side, String what, String label, int min, int max, int def, Fmt fmt) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        boolean on = store.uniOn(side, what);
        box.addView(toggle(label, on, c -> { store.setBool(Store.uniKey(side, what) + "_on", c); build(false); }));
        if (on) box.addView(slider(label.replace("Same ", "").substring(0, 1).toUpperCase() + label.replace("Same ", "").substring(1),
                min, max, store.uni(side, what, def), fmt, v -> store.setInt(Store.uniKey(side, what), v)));
        return box;
    }

    private void feelTab() {
        pane.addView(text("FX", 20, INK, true));
        pane.addView(text("Feel, bar colors and app colors.", 12, MUTED, false));

        LinearLayout feel = section("feel", "Feel", store.swipeDp() + " dp swipe · " + store.holdMs() + " ms hold");
        if (feel != null) {
            feel.addView(text("Swipe distance, hold time and diagonal sensitivity are in the Universal tab.", 11, MUTED, false));
            feel.addView(toggle("Vibrate when a gesture fires", store.vibrate(), c -> store.setBool("vibrate", c)));
            feel.addView(toggle("Light up a bar while your finger is on it", store.highlight(), c -> store.setBool("highlight", c)));
            feel.addView(toggle("Turn off when the phone is sideways", store.offInLandscape(), c -> store.setBool("off_landscape", c)));
            Set<String> ex = store.excluded();
            feel.addView(button(ex.isEmpty() ? "Turn off in certain apps…"
                    : "Turned off in " + ex.size() + " app" + (ex.size() == 1 ? "" : "s") + "…", v -> pickExcluded(), false));
        }

        LinearLayout gaps = section("gaps", "Gaps for the phone's own swipes",
                (store.gapOn(Zone.RIGHT) ? "Right " + store.gapTop(Zone.RIGHT) + "–" + store.gapBottom(Zone.RIGHT) + "%" : "Right off")
                        + " · " + (store.gapOn(Zone.LEFT) ? "Left " + store.gapTop(Zone.LEFT) + "–" + store.gapBottom(Zone.LEFT) + "%" : "Left off"));
        if (gaps != null) {
            gaps.addView(text("Leaves a hole in your bars so a swipe there goes straight to the phone. Honor's sidebar handle sits on the right edge; put the gap where the handle is. Turn on Test bars (top right) to see the hole.", 11, MUTED, false));
            for (int sideI = 0; sideI < 2; sideI++) {
                final int sd = sideI == 0 ? Zone.RIGHT : Zone.LEFT;
                final String k = sd == Zone.LEFT ? "l" : "r";
                gaps.addView(toggle((sd == Zone.LEFT ? "Left" : "Right") + " edge gap", store.gapOn(sd),
                        c -> { store.setBool("gap_" + k + "_on", c); build(false); }));
                if (store.gapOn(sd)) {
                    gaps.addView(slider("Gap starts", 0, 100, store.gapTop(sd), v -> v + "% down", v -> store.setInt("gap_" + k + "_top", v)));
                    gaps.addView(slider("Gap ends", 0, 100, store.gapBottom(sd), v -> v + "% down", v -> store.setInt("gap_" + k + "_bot", v)));
                }
            }
        }

        LinearLayout pass = section("pass", "Tap pass-through", store.p.getInt("pass_delay", 40) + " ms");
        if (pass != null) {
            pass.addView(slider("Leave the keyboard alone while typing", 0, 3000, store.p.getInt("type_pause", 900),
                    v -> v == 0 ? "off" : v + " ms after each key", v -> store.setInt("type_pause", v)));
            pass.addView(text("Bars lying over the keyboard let every key straight through while you type, and catch swipes again this long after your last key. PyroPhone only notices that text changed, never what it says.", 11, MUTED, false));
            pass.addView(slider("Pass-through wait", 0, 300, store.p.getInt("pass_delay", 40),
                    v -> v + " ms", v -> store.setInt("pass_delay", v)));
            SharedPreferences st = getSharedPreferences("stats", MODE_PRIVATE);
            pass.addView(text("How long a bar steps aside before your tap is passed on. It lengthens by itself if a tap bounces back. So far: "
                    + st.getInt("through", 0) + " went through, " + st.getInt("bounced", 0) + " bounced and were resent, "
                    + (st.getInt("cancelled", 0) + st.getInt("failed", 0)) + " refused by Android.", 11, MUTED, false));
        }

        LinearLayout bars = section("barcolors", "Bar colors", zones.size() + " bars");
        if (bars != null) {
            bars.addView(slider("Test bars see-through", 5, 100, store.p.getInt("test_opacity", 35),
                    v -> v + "% solid", v -> store.setInt("test_opacity", v)));
            bars.addView(text("How solid the bars look while the Test bars button (top right) is on. Each bar keeps its own color.", 11, MUTED, false));
            bars.addView(text("Bar style", 13, MUTED, false));
            bars.addView(choices(new String[]{"Solid", "Fade", "Neon edge"}, store.barStyle(), 3,
                    v -> { store.setInt("bar_style", v); build(false); }));
            bars.addView(text("Fade: brightest at the screen edge, fading inward. Neon edge: a bright line on the very edge with a soft glow. The color sliders below go through full-strength colors for vivid bars.", 11, MUTED, false));
            for (Zone z : zones) {
                bars.addView(text(z.name, 14, INK, true));
                Zone ez = store.resolve(z);
                if (store.uniOn(z.side, "color") && !z.ownColor) bars.addView(text("Color: universal", 11, MUTED, false));
                bars.addView(colorSlider(ez.color, c -> { z.color = c; if (store.uniOn(z.side, "color")) z.ownColor = true; save(); }));
                bars.addView(slider(store.uniOn(z.side, "op") && !z.ownOpacity ? "See-through (universal)" : "See-through", 0, 100, ez.opacity,
                        v -> v == 0 ? "invisible" : v + "% solid", v -> { z.opacity = v; if (store.uniOn(z.side, "op")) z.ownOpacity = true; save(); }));
            }
        }

        pane.addView(button("Reset to the starting layout (2 left, 2 right)", v -> dialog()
                .setTitle("Reset all bars and colors?")
                .setPositiveButton("Reset", (d, w) -> {
                    zones = Store.defaults();
                    store.saveZones(zones);
                    store.p.edit().remove("app_bg").remove("accent").remove("app_opacity").apply();
                    select(0);
                }).setNegativeButton("Cancel", null).show(), false));
    }

    // ---------------------------------------------------------------- App tab

    /** App colors first, then the app's name. */
    private void appTab() {
        if (!appSeen) { appSeen = true; open.add("appcolors"); open.add("appname"); }
        LinearLayout app = section("appcolors", "App colors", "background, accent, see-through");
        if (app != null) {
            app.addView(text("Background", 13, MUTED, false));
            app.addView(colorSlider(store.appBg(), c -> store.setInt("app_bg", c)));
            app.addView(text("Accent", 13, MUTED, false));
            app.addView(colorSlider(store.accent(), c -> store.setInt("accent", c)));
            app.addView(slider("Button brightness", 20, 100, store.p.getInt("btn_bright", 100),
                    v -> v == 100 ? "full" : v + "%", v -> store.setInt("btn_bright", v)));
            app.addView(text("Dims every filled button, selected tab and the bottom bar. Lift your finger to see it.", 11, MUTED, false));
            app.addView(text("Tabs color", 13, MUTED, false));
            app.addView(colorSlider(store.p.contains("tab_color") ? store.p.getInt("tab_color", BTN) : BTN,
                    c -> { store.setInt("tab_color", c); buildTabs(); }));
            app.addView(text("Sets the first tab's color; the others step around the color wheel from it.", 11, MUTED, false));
            app.addView(slider("Tabs see-through", 5, 100, store.p.getInt("tab_solid", 100),
                    v -> v + "% solid", v -> { store.setInt("tab_solid", v); buildTabs(); }));
            app.addView(text("Tab orb", 14, INK, true));
            app.addView(slider("Orb size", 28, 80, store.p.getInt("orb_size", 44),
                    v -> v + " dp", v -> { store.setInt("orb_size", v); buildTabs(); }));
            app.addView(slider("Orb see-through", 20, 100, store.p.getInt("orb_solid", 100),
                    v -> v + "% solid", v -> { store.setInt("orb_solid", v); buildTabs(); }));
            app.addView(slider("Distance from left edge", 0, 120, store.p.getInt("orb_right", 18),
                    v -> v + " dp", v -> { store.setInt("orb_right", v); buildTabs(); }));
            app.addView(slider("Distance from bottom", 0, 240, store.p.getInt("orb_bottom", 24),
                    v -> v + " dp", v -> { store.setInt("orb_bottom", v); buildTabs(); }));
            app.addView(text("Raise it if the phone's swipe-up for Home or app switching gets in the way.", 11, MUTED, false));
            app.addView(slider("Ring size", 60, 200, store.p.getInt("orb_ring", 100),
                    v -> v + "%", v -> { store.setInt("orb_ring", v); buildTabs(); }));
            app.addView(text("How far the tabs fan out from the orb. Bigger spreads them apart for easier picking.", 11, MUTED, false));
            app.addView(slider("See-through background", 0, 100, store.appOpacity(),
                    v -> v == 100 ? "solid" : v + "%", v -> { store.setInt("app_opacity", v); applyBg(); }));
        }

        LinearLayout nm = section("appname", "App name", store.name());
        if (nm != null) {
            EditText in = new EditText(this);
            in.setSingleLine(true);
            in.setText(store.name());
            in.setSelectAllOnFocus(true);
            in.setTextColor(INK);
            in.setHintTextColor(MUTED);
            in.setHint(Store.DEFAULT_NAME);
            in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            nm.addView(in);
            Runnable submit = () -> {
                String v = in.getText().toString().trim();
                store.p.edit().putString("app_name", v).apply();
                renamePinnedShortcut();
                ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(in.getWindowToken(), 0);
                String key = store.p.getString("gh_token", "");
                if (key.isEmpty()) {
                    Toast.makeText(this, "Renamed to " + store.name(), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Renamed to " + store.name() + ". Saving to GitHub…", Toast.LENGTH_SHORT).show();
                    NameSync.push(this, key, store.name(), (ok, msg) -> {
                        store.p.edit().putString("gh_status", (ok ? "✓ " : "✗ ") + msg + (ok ? ": " + store.name() : "")).apply();
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        build(false);
                    });
                }
                build(false);
            };
            in.setOnEditorActionListener((v, id, ev) -> { submit.run(); return true; });
            LinearLayout row = new LinearLayout(this);
            row.addView(button("Submit", v -> submit.run(), true), weight(1));
            row.addView(button("Back to " + Store.DEFAULT_NAME, v -> { in.setText(""); submit.run(); }, false), weight(1));
            nm.addView(row);
            nm.addView(text("Changes the name at the top of the app, in its messages and on the Home Screen shortcut (if you added one). The name under the app icon and in Accessibility settings is set when the app is built: with a GitHub key below, Submit also saves the name to your repo, and the next update uses it.", 11, MUTED, false));

            nm.addView(text("GitHub key", 14, INK, true));
            boolean hasKey = !store.p.getString("gh_token", "").isEmpty();
            EditText key = new EditText(this);
            key.setSingleLine(true);
            key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            key.setHint(hasKey ? "Key saved (paste a new one to replace)" : "Paste key (github_pat_…)");
            key.setTextColor(INK);
            key.setHintTextColor(MUTED);
            nm.addView(key);
            LinearLayout krow = new LinearLayout(this);
            krow.addView(button("Save key", v -> {
                String t = key.getText().toString().trim();
                if (t.isEmpty()) { Toast.makeText(this, "Paste the key first", Toast.LENGTH_SHORT).show(); return; }
                store.p.edit().putString("gh_token", t).remove("gh_status").apply();
                ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(key.getWindowToken(), 0);
                Toast.makeText(this, "Key saved. Saving the current name to GitHub…", Toast.LENGTH_SHORT).show();
                NameSync.push(this, t, store.name(), (ok, msg) -> {
                    store.p.edit().putString("gh_status", (ok ? "✓ " : "✗ ") + msg + (ok ? ": " + store.name() : "")).apply();
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    build(false);
                });
            }, true), weight(1));
            if (hasKey) krow.addView(button("Remove key", v -> {
                store.p.edit().remove("gh_token").remove("gh_status").apply();
                build(false);
            }, false), weight(1));
            nm.addView(krow);
            String st = store.p.getString("gh_status", null);
            if (st != null) nm.addView(text(st, 12, st.startsWith("✓") ? ACCENT : MUTED, true));
            nm.addView(text("Make a fine-grained key on github.com → Settings → Developer settings → Personal access tokens → Fine-grained tokens: only the Claude-projects repo, Contents: Read and write. It stays on this phone and is only used to save the name.", 11, MUTED, false));
        }
    }

    /** A pinned Home Screen shortcut can be relabeled in place. */
    private void renamePinnedShortcut() {
        try {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            if (sm == null) return;
            List<ShortcutInfo> up = new ArrayList<>();
            for (ShortcutInfo si : sm.getPinnedShortcuts())
                if ("open".equals(si.getId()))
                    up.add(new ShortcutInfo.Builder(this, "open").setShortLabel(store.name())
                            .setIntent(new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN)).build());
            if (!up.isEmpty()) sm.updateShortcuts(up);
        } catch (Exception ignored) { }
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
            dialog().setTitle("No bars in these apps")
                    .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                    .setPositiveButton("Save", (d, w) -> {
                        Set<String> out = new HashSet<>();
                        for (int k = 0; k < on.length; k++) if (on[k]) out.add(apps.get(k)[1]);
                        store.setExcluded(out);
                        build(false);
                    })
                    .setNegativeButton("Cancel", null).show();
        });
    }

    // ---------------------------------------------------------------- animations tab

    private void fxTab() {
        List<Store.Rule> rules = store.fxRules();
        if (previewFx == null) previewFx = rules.isEmpty() ? new ArrayList<>() : new ArrayList<>(rules.get(0).fx);

        // Preview box stays at the top while the list scrolls.
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Animations", 20, INK, true), weight(1));
        Switch on = new Switch(this);
        on.setText(store.fxOn() ? "On" : "Off");
        on.setTextColor(MUTED);
        on.setChecked(store.fxOn());
        on.setOnCheckedChangeListener((b, c) -> { store.setBool("fx_on", c); build(false); });
        head.addView(on);
        sticky.addView(head);
        preview = new FxView(this);
        preview.keepBackdrop = true;
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(dp(16));
        pg.setStroke(dp(1), MUTED);
        preview.setBackground(pg);
        preview.setClipToOutline(true);
        preview.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l > 0 && (mock == null || mock.getWidth() != r - l || mock.getHeight() != b - t)) {
                mock = mockScreen(r - l, b - t);
            }
            preview.backdrop = mock;
            preview.invalidate();
        });
        previewTouch(preview);
        sticky.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));
        sticky.addView(text("Swipe in the box to try: " + names(previewFx) + ". Tap \u25B6\uFE0E on anything below to preview it.", 11, MUTED, false));

        // Rules: which bars and gestures get which animations.
        LinearLayout speed = card();
        speed.addView(slider("Speed", 25, 500, store.fxSpeed(), v -> v == 100 ? "normal" : (v < 100 ? "slower · " : "faster · ") + v + "%",
                v -> store.setInt("fx_speed_pct", v)));
        speed.addView(text("Left = slow motion, right = snappier. Applies to every animation; try it in the box above.", 11, MUTED, false));
        pane.addView(speed);

        LinearLayout where = section("fxrules", "Where they play", rules.size() + " rule" + (rules.size() == 1 ? "" : "s"));
        if (where != null) {
            where.addView(text("Each rule picks bars, gestures and one or more animations. If several rules match a swipe, all their animations play together.", 11, MUTED, false));
            for (int i = 0; i < rules.size(); i++) ruleCard(where, rules, i);
            where.addView(button("+ Add a rule", v -> {
                Store.Rule r = new Store.Rule();
                r.fx.add("flash");
                rules.add(r);
                store.saveFxRules(rules);
                build(false);
            }, true));
        }

        LinearLayout all = section("fxall", "All animations", FxView.IDS.length + " to try");
        if (all != null) {
            for (int i = 0; i < FxView.IDS.length; i++) {
                final String id = FxView.IDS[i];
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(6), 0, dp(6));
                LinearLayout txt = new LinearLayout(this);
                txt.setOrientation(LinearLayout.VERTICAL);
                txt.addView(text(FxView.NAMES[i], 14, INK, true));
                txt.addView(text(FxView.BLURBS[i], 11, MUTED, false));
                r.addView(txt, weight(1));
                r.addView(playButton(() -> {
                    List<String> one = new ArrayList<>();
                    one.add(id);
                    tryFx(one);
                }));
                all.addView(r);
            }
        }

        LinearLayout combos = section("fxcombos", "Combos", FxView.COMBOS.length + " mixes");
        if (combos != null) {
            combos.addView(text("Several animations at once. \"Use\" adds it as a new rule for every bar and gesture; narrow it down under Where they play.", 11, MUTED, false));
            for (String[] combo : FxView.COMBOS) {
                List<String> ids = new ArrayList<>();
                for (int j = 1; j < combo.length; j++) ids.add(combo[j]);
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(4), 0, dp(4));
                LinearLayout txt = new LinearLayout(this);
                txt.setOrientation(LinearLayout.VERTICAL);
                txt.addView(text(combo[0], 14, INK, true));
                txt.addView(text(names(ids), 11, MUTED, false));
                r.addView(txt, weight(1));
                r.addView(playButton(() -> tryFx(ids)));
                TextView use = text("Use", 13, ACCENT, true);
                use.setPadding(dp(10), dp(8), dp(4), dp(8));
                use.setOnClickListener(v -> {
                    Store.Rule rule = new Store.Rule();
                    rule.fx.addAll(ids);
                    rules.add(rule);
                    store.saveFxRules(rules);
                    Toast.makeText(this, "Added for all bars and gestures. Narrow it down under Where they play.", Toast.LENGTH_LONG).show();
                    open.add("fxrules");
                    previewFx = new ArrayList<>(ids);
                    build(false);
                });
                r.addView(use);
                combos.addView(r);
            }
        }

        LinearLayout look = section("fxlook", "Color & size", fxColorName() + " · " + store.fxSize() + "%");
        if (look != null) {
            look.addView(text("Lightning bolt color", 13, MUTED, false));
            look.addView(colorSlider(store.boltColor(), c -> store.setInt("fx_bolt_color", c)));
            look.addView(text("Far left is bright white. Starts at bright purple.", 11, MUTED, false));
            look.addView(text("Animation color (everything else)", 13, MUTED, false));
            look.addView(choices(new String[]{"Bar's color", "Rainbow", "Custom"}, store.fxColorMode(), 3,
                    v -> { store.setInt("fx_color_mode", v); build(false); }));
            if (store.fxColorMode() == 2) {
                look.addView(colorSlider(store.fxColor(), c -> store.setInt("fx_color", c)));
            }
            look.addView(slider("Size", 50, 200, store.fxSize(), v -> v + "%", v -> store.setInt("fx_size", v)));
            look.addView(toggle("Bigger on faster swipes", store.fxSpeedScale(), c -> store.setBool("fx_speed", c)));
            look.addView(text("Screen shake, Earthquake and Glitch move a picture of your screen (Android 11 or newer). The picture stays in memory for a second and is never saved.", 11, MUTED, false));
        }
    }

    private String fxColorName() {
        int m = store.fxColorMode();
        return m == 1 ? "Rainbow" : m == 2 ? "Custom color" : "Bar's color";
    }

    private String names(List<String> ids) {
        if (ids == null || ids.isEmpty()) return "nothing";
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            int i = FxView.index(id);
            if (i < 0) continue;
            if (sb.length() > 0) sb.append(" + ");
            sb.append(FxView.NAMES[i]);
        }
        return sb.toString();
    }

    private View playButton(Runnable r) {
        TextView b = text("\u25B6\uFE0E", 18, ACCENT, true);
        b.setPadding(dp(12), dp(6), dp(8), dp(6));
        b.setContentDescription("Preview");
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private void ruleCard(LinearLayout parent, List<Store.Rule> rules, int i) {
        Store.Rule rule = rules.get(i);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setStroke(dp(1), MUTED);
        box.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(4));
        box.setLayoutParams(lp);

        StringBuilder bars = new StringBuilder();
        if (rule.bars.isEmpty()) bars.append("All bars");
        else for (Zone z : zones) if (rule.bars.contains(z.id)) bars.append(bars.length() > 0 ? ", " : "").append(z.name);
        if (bars.length() == 0) bars.append("(bar deleted)");
        StringBuilder gs = new StringBuilder();
        if (rule.slots.isEmpty()) gs.append("All gestures");
        else for (int s = 0; s < 2 * Zone.DIRS; s++) if (rule.slots.contains(s)) gs.append(gs.length() > 0 ? ", " : "").append(Zone.slotLabel(s));

        box.addView(ruleRow("Bars", bars.toString(), v -> pickBars(rules, rule)));
        box.addView(ruleRow("Gestures", gs.toString(), v -> pickSlots(rules, rule)));
        box.addView(ruleRow("Animations", names(rule.fx), v -> pickFx(rules, rule)));
        LinearLayout row = new LinearLayout(this);
        row.addView(button("\u25B6\uFE0E Try", v -> tryFx(new ArrayList<>(rule.fx)), false), weight(1));
        row.addView(button("Delete", v -> { rules.remove(i); store.saveFxRules(rules); build(false); }, false), weight(1));
        box.addView(row);
        parent.addView(box);
    }

    private View ruleRow(String label, String value, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(6), 0, dp(6));
        r.addView(text(label, 13, MUTED, false), new LinearLayout.LayoutParams(dp(78), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = text(value + "  ›", 13, INK, true);
        r.addView(v, weight(1));
        r.setOnClickListener(l);
        return r;
    }

    private void pickBars(List<Store.Rule> rules, Store.Rule rule) {
        String[] labels = new String[zones.size() + 1];
        boolean[] on = new boolean[labels.length];
        labels[0] = "All bars";
        on[0] = rule.bars.isEmpty();
        for (int k = 0; k < zones.size(); k++) {
            labels[k + 1] = zones.get(k).name;
            on[k + 1] = rule.bars.contains(zones.get(k).id);
        }
        dialog().setTitle("Which bars?")
                .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    rule.bars.clear();
                    if (!on[0]) for (int k = 0; k < zones.size(); k++) if (on[k + 1]) rule.bars.add(zones.get(k).id);
                    store.saveFxRules(rules);
                    build(false);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void pickSlots(List<Store.Rule> rules, Store.Rule rule) {
        int n = 2 * Zone.DIRS;
        String[] labels = new String[n + 1];
        boolean[] on = new boolean[n + 1];
        labels[0] = "All gestures";
        on[0] = rule.slots.isEmpty();
        for (int s = 0; s < n; s++) {
            labels[s + 1] = Zone.slotLabel(s);
            on[s + 1] = rule.slots.contains(s);
        }
        dialog().setTitle("Which gestures?")
                .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    rule.slots.clear();
                    if (!on[0]) for (int s = 0; s < n; s++) if (on[s + 1]) rule.slots.add(s);
                    store.saveFxRules(rules);
                    build(false);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void pickFx(List<Store.Rule> rules, Store.Rule rule) {
        boolean[] on = new boolean[FxView.IDS.length];
        for (int k = 0; k < on.length; k++) on[k] = rule.fx.contains(FxView.IDS[k]);
        dialog().setTitle("Which animations? (pick any number)")
                .setMultiChoiceItems(FxView.NAMES, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    rule.fx.clear();
                    for (int k = 0; k < on.length; k++) if (on[k]) rule.fx.add(FxView.IDS[k]);
                    store.saveFxRules(rules);
                    previewFx = new ArrayList<>(rule.fx);
                    build(false);
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Colors and strength the same way the real bars do. */
    private void styleGest(FxView.Gest g, float speed) {
        int mode = store.fxColorMode();
        g.rainbow = mode == 1;
        g.boltColor = store.boltColor();
        g.color = mode == 2 ? store.fxColor() : (zones.isEmpty() ? ACCENT : zones.get(0).color);
        float k = store.fxSpeedScale() ? Math.max(0.7f, Math.min(2.2f, speed / 1.6f)) : 1f;
        g.k = k * store.fxSize() / 100f * 0.75f;   // the preview box is smaller than the screen
    }

    /** Plays animations in the preview box with a made-up swipe out of the right edge. */
    private void tryFx(List<String> ids) {
        previewFx = new ArrayList<>(ids);
        if (preview == null || preview.getWidth() == 0) return;
        FxView p = preview;
        int w = p.getWidth(), hh = p.getHeight();
        float sx = w - dp(6), sy = hh * 0.62f;
        float ex = w * 0.35f, ey = hh * 0.35f;
        android.graphics.RectF bar = new android.graphics.RectF(w - dp(14), hh * 0.45f, w, hh * 0.8f);
        FxView.Gest g = FxView.Gest.make(sx, sy, sx - (sx - ex) * 0.15f, sy - (sy - ey) * 0.15f, 2f, Zone.RIGHT, bar);
        styleGest(g, 2f);
        g.trail.add(new float[]{sx, sy});
        for (String id : ids) p.play(id, g, store.fxLength() / 100f);
        for (int i = 1; i <= 12; i++) {
            final float f = i / 12f;
            h.postDelayed(() -> p.track(sx + (ex - sx) * f, sy + (ey - sy) * f + (float) Math.sin(f * 3.14) * dp(10)), i * 22L);
        }
        h.postDelayed(p::release, 300);
        sticky.post(() -> { if (sticky.getChildCount() > 2) ((TextView) sticky.getChildAt(2)).setText(
                "Swipe in the box to try: " + names(previewFx) + ". Tap \u25B6\uFE0E on anything below to preview it."); });
    }

    /** A real swipe inside the preview box. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void previewTouch(FxView p) {
        final float[] st = new float[3];
        final boolean[] fired = {false};
        p.setOnTouchListener((v, e) -> {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    st[0] = x; st[1] = y; st[2] = e.getEventTime();
                    fired[0] = false;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!fired[0] && Math.hypot(x - st[0], y - st[1]) > dp(22)) {
                        fired[0] = true;
                        float speed = (float) Math.hypot(x - st[0], y - st[1]) / Math.max(1, e.getEventTime() - st[2]);
                        int side = st[0] > p.getWidth() / 2f ? Zone.RIGHT : Zone.LEFT;
                        float bw = dp(14);
                        android.graphics.RectF bar = side == Zone.RIGHT
                                ? new android.graphics.RectF(p.getWidth() - bw, st[1] - dp(40), p.getWidth(), st[1] + dp(40))
                                : new android.graphics.RectF(0, st[1] - dp(40), bw, st[1] + dp(40));
                        FxView.Gest g = FxView.Gest.make(st[0], st[1], x, y, speed, side, bar);
                        styleGest(g, speed);
                        g.trail.add(new float[]{st[0], st[1]});
                        g.trail.add(new float[]{x, y});
                        for (String id : previewFx) p.play(id, g, store.fxLength() / 100f);
                    } else if (fired[0]) {
                        p.track(x, y);
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    p.release();
                    return true;
                default:
                    return true;
            }
        });
    }

    /** A pretend app screen for the preview box, so shake and glitch have something to move. */
    private android.graphics.Bitmap mockScreen(int w, int hh) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, hh, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        c.drawColor(light ? 0xFFEDEFF2 : 0xFF1B1F24);
        pt.setColor(light ? 0xFFD5DAE0 : 0xFF2A3038);
        c.drawRect(0, 0, w, dp(26), pt);
        int card = light ? 0xFFFFFFFF : 0xFF262B33;
        int lineC = light ? 0xFFC7CDD4 : 0xFF3A414B;
        for (int i = 0; i < 4; i++) {
            float top = dp(34) + i * dp(40);
            pt.setColor(card);
            c.drawRoundRect(dp(10), top, w - dp(10), top + dp(32), dp(8), dp(8), pt);
            pt.setColor(Color.HSVToColor(new float[]{i * 80 + 20, 0.5f, 0.9f}));
            c.drawCircle(dp(26), top + dp(16), dp(9), pt);
            pt.setColor(lineC);
            c.drawRoundRect(dp(42), top + dp(8), w * 0.7f, top + dp(13), dp(3), dp(3), pt);
            c.drawRoundRect(dp(42), top + dp(19), w * 0.5f, top + dp(24), dp(3), dp(3), pt);
        }
        return b;
    }

    // ---------------------------------------------------------------- panels

    private void selectP(int t) {
        ptab = t;
        build(true);
        if (t == TAB_UPDATE) check(true);
    }

    private void savePanels() {
        store.savePanels(panels);
    }

    private void buildPanelRail() {
        rail.addView(text("Panels", 13, MUTED, true));
        for (int i = 0; i < panels.size(); i++) {
            final int idx = i;
            Panel p = panels.get(i);
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setPadding(dp(10), dp(8), dp(8), dp(8));
            t.setBackground(tabBg(ptab == i, 0));
            t.setLayoutParams(tabLp());
            TextView name = text(p.name, 13, INK, true);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(name);
            t.addView(text(Panel.TYPE_LABELS[p.type] + " · " + bindingCount(p) + " gesture" + (bindingCount(p) == 1 ? "" : "s"), 11, MUTED, false));
            t.setOnClickListener(v -> selectP(idx));
            rail.addView(t);
        }
        rail.addView(plainTab("+ Add panel", false, v -> addPanel()));
        View gap = new View(this);
        rail.addView(gap, new LinearLayout.LayoutParams(1, dp(10)));
        rail.addView(plainTab("Panel look", ptab == PTAB_LOOK, v -> selectP(PTAB_LOOK)));
        rail.addView(plainTab("Animations", ptab == PTAB_FX, v -> selectP(PTAB_FX)));
    }

    private void addPanel() {
        String[] kinds = {"Widgets (notes, to-do lists, weather…)", "Apps (a grid of app icons you pick)",
                "Notes (a note you type in the panel)", "To-do list (type and tick off tasks in the panel)",
                "All apps (every app, A to Z)"};
        dialog().setTitle("What kind of panel?")
                .setItems(kinds, (d, w) -> {
                    if (w == 4) {
                        panels.add(Panel.allAppsPanel());
                        savePanels();
                        open.add("pbind");
                        selectP(panels.size() - 1);
                        return;
                    }
                    Panel p = new Panel();
                    p.type = w;
                    p.name = w == Panel.APPS ? "Apps" : w == Panel.NOTES ? "Notes" : w == Panel.TODO ? "To-do" : "Widgets";
                    if (w == Panel.APPS) p.widthDp = 320;
                    panels.add(p);
                    savePanels();
                    open.add("pbind");
                    open.add("pcontent");
                    selectP(panels.size() - 1);
                }).show();
    }

    private String panelCode(Panel p) { return Actions.PANEL + ":" + p.id; }

    private int bindingCount(Panel p) {
        int n = 0;
        for (Zone z : zones) for (String a : z.actions) if (panelCode(p).equals(a)) n++;
        return n;
    }

    private void panelTab(Panel p) {
        // name + try it
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        EditText name = new EditText(this);
        name.setText(p.name);
        name.setTextColor(INK);
        name.setTextSize(18);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { p.name = e.toString(); savePanels(); }
        });
        name.setOnFocusChangeListener((v, f) -> { if (!f) buildRail(); });
        top.addView(name, weight(1));
        TextView tryIt = text("Open", 14, INK, true);
        tryIt.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(dp(18));
        tg.setStroke(dp(1), MUTED);
        tryIt.setBackground(tg);
        tryIt.setContentDescription("Open this panel now");
        tryIt.setOnClickListener(v -> {
            savePanels();
            if (EdgeService.instance == null) {
                Toast.makeText(this, "Turn on " + store.name() + " in Accessibility settings first", Toast.LENGTH_LONG).show();
                return;
            }
            EdgeService.instance.openPanelFrom(p.id, p.side == Panel.FOLLOW ? Zone.RIGHT : p.side);
        });
        top.addView(tryIt);
        pane.addView(top);
        pane.addView(text(Panel.TYPE_LABELS[p.type] + " panel. Open it with a swipe from any bar below; swipe sideways inside it to reach your other panels.", 12, MUTED, false));

        // which gestures open it
        int nb = bindingCount(p);
        LinearLayout bind = section("pbind", "Opens with", nb == 0 ? "no gesture yet" : nb + " gesture" + (nb == 1 ? "" : "s"));
        if (bind != null) {
            for (Zone z : zones) {
                for (int s = 0; s < z.actions.length; s++) {
                    if (!panelCode(p).equals(z.actions[s])) continue;
                    final int slot = s;
                    LinearLayout r = new LinearLayout(this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.addView(text(z.name + " · " + Zone.slotLabel(s), 14, INK, false), weight(1));
                    TextView x = text("✕", 16, MUTED, true);
                    x.setPadding(dp(12), dp(8), dp(6), dp(8));
                    x.setContentDescription("Remove");
                    x.setOnClickListener(v -> { z.actions[slot] = ""; saveNow(); build(false); });
                    r.addView(x);
                    bind.addView(r);
                }
            }
            bind.addView(button("+ Add a gesture", v -> pickBinding(p), true));
            bind.addView(text("Pick a bar (like Right top), then a swipe. That swipe then opens this panel instead of whatever it did before.", 11, MUTED, false));
        }

        // contents
        String contentSum = p.type == Panel.WIDGETS ? p.widgets.size() + " widget" + (p.widgets.size() == 1 ? "" : "s")
                : p.type == Panel.APPS ? p.apps.size() + " app" + (p.apps.size() == 1 ? "" : "s")
                : p.type == Panel.TODO ? p.todos.size() + " task" + (p.todos.size() == 1 ? "" : "s") : "note";
        LinearLayout content = section("pcontent", p.type == Panel.WIDGETS ? "Widgets" : p.type == Panel.APPS ? "Apps"
                : p.type == Panel.TODO ? "Tasks" : "Note", contentSum);
        if (content != null) {
            if (p.type == Panel.WIDGETS) widgetsEditor(content, p);
            else if (p.type == Panel.APPS) appsEditor(content, p);
            else if (p.type == Panel.TODO) todoEditor(content, p);
            else {
                EditText note = new EditText(this);
                note.setText(p.notes);
                note.setTextColor(INK);
                note.setMinLines(6);
                note.setGravity(Gravity.TOP | Gravity.START);
                note.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    public void afterTextChanged(Editable e) { p.notes = e.toString(); savePanels(); cloudPushSoon(p); }
                });
                content.addView(note);
                content.addView(text("You can also type straight into it while the panel is open.", 11, MUTED, false));
            }
        }

        if (p.type == Panel.NOTES || p.type == Panel.TODO) cloudSection(p);

        // size and side
        String sideName = p.side == Panel.FOLLOW ? "follows swipe" : p.side == Zone.LEFT ? "left" : "right";
        LinearLayout size = section("psize", "Size & side", p.widthPct + "% wide · " + p.heightPct + "% tall · " + sideName);
        if (size != null) {
            int maxW = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
            size.addView(slider("Width", 30, 100, p.widthPct, v -> v + "% of the screen", v -> { p.widthPct = v; savePanels(); }));
            size.addView(slider("Height", 25, 100, p.heightPct, v -> v + "% of the screen", v -> { p.heightPct = v; savePanels(); }));
            size.addView(toggle("Show the panel's name at the top", p.showTitle, c -> { p.showTitle = c; savePanels(); }));
            size.addView(text("Slides in from", 13, MUTED, false));
            int sel = p.side == Panel.FOLLOW ? 0 : p.side == Zone.LEFT ? 1 : 2;
            size.addView(choices(new String[]{"Swiped side", "Left", "Right"}, sel, 3, v -> {
                p.side = v == 0 ? Panel.FOLLOW : v == 1 ? Zone.LEFT : Zone.RIGHT;
                savePanels();
                build(false);
            }));
        }

        // look
        LinearLayout look = section("plook", "Panel color", p.opacity + "% solid");
        if (look != null) {
            look.addView(colorSlider(p.color, c -> { p.color = c; savePanels(); }));
            look.addView(slider("See-through", 0, 100, p.opacity, v -> v == 0 ? "invisible" : v + "% solid",
                    v -> { p.opacity = v; savePanels(); }));
        }

        pane.addView(button("Delete this panel", v -> dialog().setTitle("Delete \"" + p.name + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    for (int[] wd : p.widgets) {
                        try { whost.deleteAppWidgetId(wd[0]); } catch (RuntimeException ignored) { }
                    }
                    for (Zone z : zones) for (int s = 0; s < z.actions.length; s++) if (panelCode(p).equals(z.actions[s])) z.actions[s] = "";
                    saveNow();
                    panels.remove(p);
                    savePanels();
                    selectP(panels.isEmpty() ? PTAB_LOOK : 0);
                }).setNegativeButton("Cancel", null).show(), false));
    }

    // ---- to-do editor (the same list you type into in the panel)

    private void todoEditor(LinearLayout box, Panel p) {
        for (String[] t : new ArrayList<>(p.todos)) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setChecked("1".equals(t[1]));
            cb.setOnCheckedChangeListener((b, c) -> { t[1] = c ? "1" : "0"; savePanels(); cloudPushSoon(p); });
            r.addView(cb);
            TextView name = text(t[0], 14, INK, false);
            r.addView(name, weight(1));
            TextView x = text("✕", 15, MUTED, true);
            x.setPadding(dp(10), dp(6), dp(4), dp(6));
            x.setOnClickListener(v -> { p.todos.remove(t); savePanels(); cloudPushSoon(p); build(false); });
            r.addView(x);
            box.addView(r);
        }
        EditText add = new EditText(this);
        add.setHint("+ Add a task");
        add.setTextColor(INK);
        add.setHintTextColor(MUTED);
        add.setSingleLine(true);
        add.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        add.setOnEditorActionListener((tv, id, ev) -> {
            String s = add.getText().toString().trim();
            if (!s.isEmpty()) {
                p.todos.add(new String[]{s, "0"});
                savePanels();
                cloudPushSoon(p);
                build(false);
            }
            return true;
        });
        box.addView(add);
        box.addView(text("You can also add, edit, tick and remove tasks right in the panel.", 11, MUTED, false));
    }

    // ---- cloud copy in a Google Drive file

    private void cloudSection(Panel p) {
        boolean linked = CloudSync.linked(p);
        LinearLayout c = section("pcloud", "Cloud copy", linked ? "saving to Google Drive" : "not set up");
        if (c == null) return;
        if (linked) {
            c.addView(text("Saving to: " + CloudSync.fileName(this, p.cloudUri), 14, INK, true));
            c.addView(text("Every change is copied to this file a moment later. Open it on a laptop at drive.google.com. If you edit it there, the panel picks up the changes the next time it opens.", 11, MUTED, false));
            c.addView(button("Save a copy now", v -> { cloudPushNow(p); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show(); }, false));
            c.addView(button("Stop copying to this file", v -> {
                try {
                    getContentResolver().releasePersistableUriPermission(Uri.parse(p.cloudUri),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (RuntimeException ignored) { }
                p.cloudUri = "";
                p.cloudLast = "";
                savePanels();
                build(false);
            }, false));
        } else {
            c.addView(text("Google Keep doesn't let other apps save into it, so this keeps your text in a file in your Google Drive instead: backed up, there on a new phone, and readable on your laptop.", 11, MUTED, false));
            c.addView(button("Save to a new file in Google Drive", v -> {
                cloudFor = p.id;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TITLE, p.name + ".txt");
                try {
                    startActivityForResult(i, REQ_CLOUD_NEW);
                    Toast.makeText(this, "Pick Drive in the menu (☰), choose a folder, then Save", Toast.LENGTH_LONG).show();
                } catch (RuntimeException e) {
                    Toast.makeText(this, "No file picker found", Toast.LENGTH_LONG).show();
                }
            }, true));
            c.addView(button("Use a file I already have (new phone)", v -> {
                cloudFor = p.id;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("text/*");
                try {
                    startActivityForResult(i, REQ_CLOUD_OPEN);
                } catch (RuntimeException e) {
                    Toast.makeText(this, "No file picker found", Toast.LENGTH_LONG).show();
                }
            }, false));
        }
    }

    private void cloudPicked(int req, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null || cloudFor == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (RuntimeException ignored) { }
        for (Panel p : panels) {
            if (!p.id.equals(cloudFor)) continue;
            p.cloudUri = uri.toString();
            if (req == REQ_CLOUD_OPEN) {
                new Thread(() -> {
                    String text = CloudSync.pull(this, p.cloudUri);
                    runOnUiThread(() -> {
                        if (text != null) {
                            CloudSync.parseInto(p, text);
                            p.cloudLast = text;
                            Toast.makeText(this, "Loaded from " + CloudSync.fileName(this, p.cloudUri), Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(this, "Couldn't read that file", Toast.LENGTH_LONG).show();
                        }
                        savePanels();
                        build(false);
                    });
                }).start();
            } else {
                savePanels();
                cloudPushNow(p);
                build(false);
            }
        }
        cloudFor = null;
    }

    private Panel cloudPending;
    private final Runnable cloudPushRun = () -> { if (cloudPending != null) cloudPushNow(cloudPending); };

    private void cloudPushSoon(Panel p) {
        if (!CloudSync.linked(p)) return;
        cloudPending = p;
        h.removeCallbacks(cloudPushRun);
        h.postDelayed(cloudPushRun, 1500);
    }

    private void cloudPushNow(Panel p) {
        if (!CloudSync.linked(p)) return;
        new Thread(() -> {
            String wrote = CloudSync.push(getApplicationContext(), p);
            if (wrote != null) runOnUiThread(() -> { p.cloudLast = wrote; savePanels(); });
        }).start();
    }

    private void pickBinding(Panel p) {
        if (zones.isEmpty()) {
            Toast.makeText(this, "Add a bar in the Edge Gestures tab first", Toast.LENGTH_LONG).show();
            return;
        }
        String[] bars = new String[zones.size()];
        for (int i = 0; i < bars.length; i++) bars[i] = zones.get(i).name;
        dialog().setTitle("Which bar?")
                .setItems(bars, (d, w) -> {
                    Zone z = zones.get(w);
                    String[] slots = new String[z.actions.length];
                    for (int s = 0; s < slots.length; s++) {
                        String cur = z.actions[s];
                        slots[s] = Zone.slotLabel(s) + (cur == null || cur.isEmpty() ? "" : "   (now: " + Actions.label(this, cur) + ")");
                    }
                    dialog().setTitle(z.name + ": which swipe?")
                            .setItems(slots, (d2, s) -> {
                                z.actions[s] = panelCode(p);
                                saveNow();
                                build(false);
                            }).show();
                }).show();
    }

    private void appsEditor(LinearLayout box, Panel p) {
        box.addView(toggle("Show all my apps (A to Z)", p.allApps, c -> { p.allApps = c; savePanels(); build(false); }));
        if (p.allApps) {
            box.addView(text("Every app on your phone, kept up to date by itself as you install or remove apps.", 11, MUTED, false));
        }
        if (!p.allApps && !p.apps.isEmpty()) {
            int missing = 0;
            for (String e : p.apps) if (!Store.isPackage(e)) missing++;
            if (missing > 0) {
                box.addView(text(missing + " spot" + (missing == 1 ? "" : "s") + " marked ? need an app picked: tap one to choose. Until then the panel just skips it.", 12, ACCENT, true));
            }
            box.addView(text("In order, left to right, top to bottom. Tap an app to swap it.", 11, MUTED, false));
            for (int i = 0; i < p.apps.size(); i++) arrangeRow(box, p, i);
            box.addView(button("+ Add an app at the end", v -> pickApp(code -> {
                p.apps.add(code.substring(Actions.APP.length() + 1));
                savePanels();
                build(false);
            }), false));
        }
        if (!p.allApps) box.addView(button(p.apps.isEmpty() ? "Choose apps" : "Change apps", v -> withApps(() -> {
            String[] labels = new String[apps.size()];
            boolean[] on = new boolean[apps.size()];
            for (int k = 0; k < labels.length; k++) {
                labels[k] = apps.get(k)[0];
                on[k] = p.apps.contains(apps.get(k)[1]);
            }
            dialog().setTitle("Apps in this panel")
                    .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                    .setPositiveButton("Save", (d, w) -> {
                        List<String> keep = new ArrayList<>();
                        for (String pkg : p.apps) {   // keep the order of ones already there, and unfilled spots
                            if (!Store.isPackage(pkg)) { keep.add(pkg); continue; }
                            for (int k = 0; k < on.length; k++) if (on[k] && apps.get(k)[1].equals(pkg)) keep.add(pkg);
                        }
                        for (int k = 0; k < on.length; k++) if (on[k] && !keep.contains(apps.get(k)[1])) keep.add(apps.get(k)[1]);
                        p.apps.clear();
                        p.apps.addAll(keep);
                        savePanels();
                        build(false);
                    })
                    .setNegativeButton("Cancel", null).show();
        }), true));
        box.addView(slider("Columns", 1, 10, p.columns, v -> String.valueOf(v), v -> { p.columns = v; savePanels(); }));
        box.addView(slider("Empty rows at the end", 0, 30, p.extraRows, v -> v + (v == 1 ? " row" : " rows"), v -> { p.extraRows = v; savePanels(); }));
        box.addView(slider("Icon size", 28, 80, p.iconDp, v -> v + " dp", v -> { p.iconDp = v; savePanels(); }));
        box.addView(toggle("Show app names", p.appNames, c -> { p.appNames = c; savePanels(); }));
    }

    /** One app in an apps panel: icon, name (or what to pick), and up / down / remove. */
    private void arrangeRow(LinearLayout box, Panel p, int i) {
        String e = p.apps.get(i);
        boolean real = Store.isPackage(e);
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(3), 0, dp(3));
        TextView num = text(String.valueOf(i + 1), 11, MUTED, false);
        r.addView(num, new LinearLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.ImageView icon = new android.widget.ImageView(this);
        if (real) {
            icon.setImageDrawable(PanelOverlay.iconFor(this, e));
        }
        r.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        String label = real ? Actions.appName(this, e)
                : "? " + (e.startsWith("find:") ? e.substring(5).split("\\|")[0] + " (not found)" : e.substring(5)) + " · tap to pick";
        TextView name = text(label, 13, real ? INK : ACCENT, !real);
        name.setPadding(dp(8), 0, 0, 0);
        name.setMaxLines(2);
        r.addView(name, weight(1));
        name.setOnClickListener(v -> pickApp(code -> {
            p.apps.set(i, code.substring(Actions.APP.length() + 1));
            savePanels();
            build(false);
        }));
        TextView up = text("↑", 17, i > 0 ? INK : MUTED, true);
        up.setPadding(dp(8), dp(4), dp(4), dp(4));
        up.setContentDescription("Move up");
        up.setOnClickListener(v -> { if (i > 0) { p.apps.add(i - 1, p.apps.remove(i)); savePanels(); build(false); } });
        r.addView(up);
        TextView down = text("↓", 17, i < p.apps.size() - 1 ? INK : MUTED, true);
        down.setPadding(dp(4), dp(4), dp(4), dp(4));
        down.setContentDescription("Move down");
        down.setOnClickListener(v -> { if (i < p.apps.size() - 1) { p.apps.add(i + 1, p.apps.remove(i)); savePanels(); build(false); } });
        r.addView(down);
        TextView x = text("✕", 15, MUTED, true);
        x.setPadding(dp(4), dp(4), dp(2), dp(4));
        x.setContentDescription("Remove");
        x.setOnClickListener(v -> { p.apps.remove(i); savePanels(); build(false); });
        r.addView(x);
        box.addView(r);
    }

    private void widgetsEditor(LinearLayout box, Panel p) {
        android.appwidget.AppWidgetManager awm = android.appwidget.AppWidgetManager.getInstance(this);
        for (int i = 0; i < p.widgets.size(); i++) {
            final int idx = i;
            int[] wd = p.widgets.get(i);
            android.appwidget.AppWidgetProviderInfo info = awm.getAppWidgetInfo(wd[0]);
            String label = info == null ? "(removed widget)" : Actions.appName(this, info.provider.getPackageName()) + " · " + info.loadLabel(getPackageManager());
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(10), 0, 0);
            r.addView(text(label, 14, INK, true), weight(1));
            TextView up = text("↑", 18, idx > 0 ? INK : MUTED, true);
            up.setPadding(dp(10), dp(4), dp(6), dp(4));
            up.setContentDescription("Move up");
            up.setOnClickListener(v -> { if (idx > 0) { p.widgets.add(idx - 1, p.widgets.remove(idx)); savePanels(); build(false); } });
            r.addView(up);
            TextView down = text("↓", 18, idx < p.widgets.size() - 1 ? INK : MUTED, true);
            down.setPadding(dp(6), dp(4), dp(6), dp(4));
            down.setContentDescription("Move down");
            down.setOnClickListener(v -> { if (idx < p.widgets.size() - 1) { p.widgets.add(idx + 1, p.widgets.remove(idx)); savePanels(); build(false); } });
            r.addView(down);
            TextView x = text("✕", 16, MUTED, true);
            x.setPadding(dp(6), dp(4), dp(4), dp(4));
            x.setContentDescription("Remove widget");
            x.setOnClickListener(v -> {
                try { whost.deleteAppWidgetId(wd[0]); } catch (RuntimeException ignored) { }
                p.widgets.remove(idx);
                savePanels();
                build(false);
            });
            r.addView(x);
            box.addView(r);
            box.addView(slider("Height", 60, 700, wd[1], v -> v + " dp", v -> { wd[1] = v; savePanels(); }));
        }
        box.addView(button("+ Add a widget", v -> pickWidget(p), true));
        box.addView(text("For notes and to-do lists like in your video, add Google Keep's widgets and pick the note when Keep asks.", 11, MUTED, false));
    }

    private void pickWidget(Panel p) {
        Toast.makeText(this, "Loading widgets…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            android.appwidget.AppWidgetManager awm = android.appwidget.AppWidgetManager.getInstance(this);
            List<android.appwidget.AppWidgetProviderInfo> list = new ArrayList<>(awm.getInstalledProviders());
            PackageManager pm = getPackageManager();
            List<String> labels = new ArrayList<>();
            List<android.appwidget.AppWidgetProviderInfo> infos = new ArrayList<>();
            List<String[]> sortable = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                android.appwidget.AppWidgetProviderInfo info = list.get(i);
                String lbl = Actions.appName(this, info.provider.getPackageName()) + " · " + info.loadLabel(pm);
                sortable.add(new String[]{lbl, String.valueOf(i)});
            }
            Collections.sort(sortable, (a, b) -> a[0].compareToIgnoreCase(b[0]));
            for (String[] s : sortable) {
                labels.add(s[0]);
                infos.add(list.get(Integer.parseInt(s[1])));
            }
            List<android.graphics.drawable.Drawable> icons = new ArrayList<>();
            for (android.appwidget.AppWidgetProviderInfo info : infos) {
                android.graphics.drawable.Drawable ic = null;
                try { ic = pm.getApplicationIcon(info.provider.getPackageName()); } catch (PackageManager.NameNotFoundException ignored) { }
                icons.add(ic);
            }
            runOnUiThread(() -> showWidgetPicker(p, labels, infos, icons));
        }).start();
    }

    /** The widget list: a search box on top, each widget with its app's icon. */
    private void showWidgetPicker(Panel p, List<String> labels, List<android.appwidget.AppWidgetProviderInfo> infos,
                                  List<android.graphics.drawable.Drawable> icons) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        EditText search = new EditText(this);
        search.setHint("Search widgets or apps");
        search.setSingleLine(true);
        search.setTextColor(light ? 0xFF1F2933 : 0xFFF2F4F7);
        search.setHintTextColor(MUTED);
        box.addView(search);
        ScrollView sv = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        sv.addView(rows);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f)));
        AlertDialog dlg = dialog().setTitle("Add which widget?").setView(box).setNegativeButton("Cancel", null).create();
        Runnable fill = () -> {
            rows.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase();
            for (int i = 0; i < labels.size(); i++) {
                String lbl = labels.get(i);
                if (!q.isEmpty() && !lbl.toLowerCase().contains(q)) continue;
                final int idx = i;
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(8), 0, dp(8));
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageDrawable(icons.get(i));
                r.addView(iv, new LinearLayout.LayoutParams(dp(34), dp(34)));
                int dot = lbl.indexOf(" · ");
                LinearLayout names = new LinearLayout(this);
                names.setOrientation(LinearLayout.VERTICAL);
                names.setPadding(dp(12), 0, 0, 0);
                TextView app = new TextView(this);
                app.setText(dot > 0 ? lbl.substring(0, dot) : lbl);
                app.setTextSize(12);
                app.setTextColor(MUTED);
                TextView wname = new TextView(this);
                wname.setText(dot > 0 ? lbl.substring(dot + 3) : "");
                wname.setTextSize(16);
                wname.setTextColor(light ? 0xFF1F2933 : 0xFFF2F4F7);
                names.addView(wname);
                names.addView(app);
                r.addView(names, weight(1));
                r.setOnClickListener(v -> {
                    dlg.dismiss();
                    bindWidget(p, infos.get(idx));
                });
                rows.addView(r);
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { fill.run(); }
        });
        fill.run();
        dlg.show();
    }

    private void bindWidget(Panel p, android.appwidget.AppWidgetProviderInfo info) {
        android.appwidget.AppWidgetManager awm = android.appwidget.AppWidgetManager.getInstance(this);
        int id = whost.allocateAppWidgetId();
        pendingPanel = p.id;
        pendingWidget = id;
        boolean ok;
        try {
            ok = awm.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null);
        } catch (RuntimeException e) {
            ok = false;
        }
        if (ok) {
            configureWidget(id);
        } else {
            Intent i = new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND);
            i.putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            i.putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
            i.putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
            try {
                startActivityForResult(i, REQ_BIND);
            } catch (RuntimeException e) {
                whost.deleteAppWidgetId(id);
                Toast.makeText(this, "Android wouldn't let the app add that widget", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void configureWidget(int id) {
        android.appwidget.AppWidgetProviderInfo info = android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (info != null && info.configure != null) {
            try {
                whost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null);
                return;
            } catch (RuntimeException ignored) { }
        }
        finishWidget(id);
    }

    private void finishWidget(int id) {
        for (Panel p : panels) {
            if (!p.id.equals(pendingPanel)) continue;
            android.appwidget.AppWidgetProviderInfo info = android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            int hDp = 180;
            if (info != null) {
                int minH = Math.round(info.minHeight / getResources().getDisplayMetrics().density);
                hDp = Math.max(100, Math.min(420, minH + 40));
            }
            if (p.type == Panel.APPS) {
                int slot = pendingSlot < 0 ? p.apps.size() : pendingSlot;
                while (p.apps.size() <= slot) p.apps.add("");
                String entry = Panel.widgetEntry(id, Math.max(1, p.columns), hDp);
                String cur = p.apps.get(slot);
                if (cur.isEmpty() || cur.startsWith("pick:") || cur.startsWith("find:")) p.apps.set(slot, entry);
                else p.apps.add(slot, entry);
            } else {
                p.widgets.add(new int[]{id, hDp});
            }
            savePanels();
        }
        pendingPanel = null;
        pendingWidget = -1;
        pendingSlot = -1;
        build(false);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_CLOUD_NEW || req == REQ_CLOUD_OPEN) {
            cloudPicked(req, result, data);
            return;
        }
        if (pendingWidget < 0 || (req != REQ_BIND && req != REQ_CONFIG)) return;
        int id = pendingWidget;
        if (result != RESULT_OK) {
            android.appwidget.AppWidgetProviderInfo info = android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            boolean optional = req == REQ_CONFIG && info != null && android.os.Build.VERSION.SDK_INT >= 28
                    && (info.widgetFeatures & android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
            if (!optional) {
                try { whost.deleteAppWidgetId(id); } catch (RuntimeException ignored) { }
                pendingWidget = -1;
                pendingPanel = null;
                return;
            }
            finishWidget(id);
            return;
        }
        if (req == REQ_BIND) configureWidget(id);
        else finishWidget(id);
    }

    private void panelLookTab() {
        pane.addView(text("Panel look", 20, INK, true));
        pane.addView(text("Applies to every panel. Each panel's own color and size are in its tab.", 12, MUTED, false));
        LinearLayout c = card();
        c.addView(slider("Blur behind", 0, 60, store.panelBlur(), v -> v == 0 ? "off" : v + " dp", v -> store.setInt("pn_blur", v)));
        c.addView(text("Blurs the screen behind an open panel (Android 12 or newer).", 11, MUTED, false));
        c.addView(text("Background behind the panel", 13, MUTED, false));
        c.addView(colorSlider(store.panelBgColor(), col -> store.setInt("pn_bg", col)));
        c.addView(slider("Background see-through", 0, 95, store.panelDim(), v -> v == 0 ? "fully clear" : v + "% solid", v -> store.setInt("pn_dim", v)));
        c.addView(slider("Corner roundness", 0, 48, store.panelRadius(), v -> v + " dp", v -> store.setInt("pn_radius", v)));
        c.addView(text("Each panel's own color and see-through sliders are in that panel's tab, under Panel color.", 11, MUTED, false));
        pane.addView(c);
        if (panels.isEmpty()) {
            pane.addView(button("+ Make your first panel", v -> addPanel(), true));
        }
        LinearLayout wh = card();
        wh.addView(slider("Widget long press", 300, 2000, store.p.getInt("pn_widget_hold", 800),
                v -> v + " ms", v -> store.setInt("pn_widget_hold", v)));
        wh.addView(text("How long to hold a widget in a panel to open its app's info. Longer means swiping past a widget is less likely to open it by mistake.", 11, MUTED, false));
        pane.addView(wh);
        pane.addView(text("Closing a panel: tap outside it, press Back, or do any bar gesture. Drag or throw a panel sideways to reach your other panels; it loops around both ways.", 11, MUTED, false));
    }

    private void panelFxTab() {
        pane.addView(text("Panel animations", 20, INK, true));
        LinearLayout sp = card();
        sp.addView(slider("Speed", 25, 500, store.panelAnimSpeed(), v -> v == 100 ? "normal" : (v < 100 ? "slower · " : "faster · ") + v + "%",
                v -> store.setInt("pn_speed", v)));
        pane.addView(sp);
        LinearLayout o = card();
        o.addView(text("Opening", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_OPEN, store.panelOpenStyle(), 2, v -> { store.setInt("pn_open", v); build(false); }));
        o.addView(text("Switching panels", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_SWITCH, store.panelSwitchStyle(), 2, v -> { store.setInt("pn_switch", v); build(false); }));
        o.addView(text("Fly through: the panel you throw keeps flying off with a spin while the next one flies in. You can also drag a panel and let go, or flick it.", 11, MUTED, false));
        o.addView(text("Tapping an app", 14, ACCENT, true));
        o.addView(choices(TapFx.NAMES, store.panelTapFx(), 2, v -> { store.setInt("pn_tap", v); build(false); }));
        o.addView(toggle("Blur everything except the tapped app", store.panelTapBlur(), b -> store.setBool("pn_tap_blur", b)));
        o.addView(text("Water drop: the rest of the panel blurs while the app stays sharp, and ripples spread out from it like a drop hitting a pool. Blur needs Android 12 or newer.", 11, MUTED, false));
        o.addView(text("Closing: tap outside or Back", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_CLOSE, store.panelCloseStyle(), 2, v -> { store.setInt("pn_close", v); build(false); }));
        o.addView(text("Closing: another bar gesture while a panel is open", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_CLOSE, store.panelGestureCloseStyle(), 2, v -> { store.setInt("pn_close_gesture", v); build(false); }));
        o.addView(text("Shatter here: a black hole opens at the screen edge you swiped toward (left edge for a swipe out from the right, top for a swipe up, a corner for diagonals) and sucks the pieces in.", 11, MUTED, false));
        o.addView(text("Closing: opening an app from a panel", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_CLOSE, store.panelAppCloseStyle(), 2, v -> { store.setInt("pn_close_app", v); build(false); }));
        o.addView(text("Plays after the tap effect. Shatter here picks a random explosion each time: classic, fine dust or swirl. Shrink away shrinks the panel into the app you tapped.", 11, MUTED, false));
        o.addView(text("Closing: going home or switching apps", 14, ACCENT, true));
        o.addView(choices(Store.PANEL_CLOSE, store.panelHomeCloseStyle(), 2, v -> { store.setInt("pn_close_home", v); build(false); }));
        pane.addView(o);
        if (!panels.isEmpty()) {
            pane.addView(button("Open a panel to try it", v -> {
                if (EdgeService.instance == null) {
                    Toast.makeText(this, "Turn on " + store.name() + " in Accessibility settings first", Toast.LENGTH_LONG).show();
                    return;
                }
                EdgeService.instance.openPanelFrom(panels.get(0).id, Zone.RIGHT);
            }, true));
        }
    }

    // ---------------------------------------------------------------- update tab

    private void updateTab() {
        pane.addView(text("Update", 20, INK, true));
        LinearLayout card = card();
        updateText = text(updateMsg.isEmpty() ? "Checking…" : updateMsg, 15, INK, true);
        card.addView(updateText);
        card.addView(text("Version " + Updater.versionName(this) + " · build " + Updater.currentVersion(this)
                + ". Opening this tab checks for a newer build and installs it right away.", 12, MUTED, false));
        card.addView(button("Check again", v -> check(true), true));
        pane.addView(card);

        LinearLayout more = card();
        more.addView(button("Add Home Screen shortcut", v -> pinShortcut(), false));
        more.addView(button("Add on/off widget", v -> pinWidget(), false));
        more.addView(text("There's also an \"Edge gestures\" tile you can add to Quick Settings.", 11, MUTED, false));
        pane.addView(more);
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Your launcher doesn't allow adding shortcuts from apps", Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
        ShortcutInfo si = new ShortcutInfo.Builder(this, "open")
                .setShortLabel(store.name())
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
            Toast.makeText(this, "Long-press your Home Screen → Widgets → " + store.name(), Toast.LENGTH_LONG).show();
        }
    }

    private void setUpd(String s) {
        updateMsg = s;
        if (updateText != null) updateText.setText(s);
    }

    void check(boolean install) {
        if (updating) return;
        if (install) setUpd("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int cur = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest < 0) { if (install) setUpd("Couldn't reach GitHub · tap Check again"); }
                else if (latest <= cur) { if (install) setUpd("Up to date"); }
                else if (!install) setUpd("Update available (build " + latest + ")");
                else installUpdate();
            });
        }).start();
    }

    private void installUpdate() {
        if (!Updater.ensurePermission(this)) {
            setUpd("Allow installs for " + store.name() + ", then come back to this tab");
            return;
        }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> setUpd(msg)));
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { updating = false; setUpd("Download failed · tap Check again"); });
            }
        }).start();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.hasExtra("add_widget_panel")) {
            // "+ Put a widget here" from an open panel
            String pid = i.getStringExtra("add_widget_panel");
            int slot = i.getIntExtra("add_widget_slot", -1);
            i.removeExtra("add_widget_panel");
            panels = store.panels();
            mode = PANELS;
            for (int k = 0; k < panels.size(); k++) {
                if (!panels.get(k).id.equals(pid)) continue;
                ptab = k;
                Panel target = panels.get(k);
                h.post(() -> {
                    build(true);
                    pickWidget(target);
                    pendingSlot = slot;
                });
            }
            return;
        }
        if (i != null && i.getBooleanExtra("open_tv", false)) {
            i.removeExtra("open_tv");
            mode = BUTTONS;
            buttonsTab.tab = ButtonsTab.TV;
            h.post(() -> build(true));
            return;
        }
        if (i == null || !Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            setUpd("Install didn't finish · tap Check again");
        }
    }

    // ---------------------------------------------------------------- view helpers

    AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, light
                ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    /** The color at this % brightness (100 = as picked, lower = darker). */
    private static int dim(int c, int pct) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[2] *= Math.max(10, Math.min(100, pct)) / 100f;
        return Color.HSVToColor(Color.alpha(c), hsv);
    }

    private static boolean isLight(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(14));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    Button button(String label, View.OnClickListener l, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setOnClickListener(l);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        if (filled) {
            g.setColor(BTN);
            b.setTextColor(isLight(BTN) ? 0xFF1F2933 : 0xFFFFFFFF);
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
    LinearLayout choices(String[] labels, int selected, int perRow, Num on) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int k = 0; k < labels.length; k++) {
            if (k % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false);   // otherwise one- and two-line buttons sit at different heights
                box.addView(row);
            }
            final int idx = k;
            Button btn = button(labels[k], v -> on.set(idx), k == selected);
            btn.setMinHeight(dp(48));
            btn.setPadding(dp(4), dp(6), dp(4), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(btn, lp);
        }
        return box;
    }

    /** A slider with its name, a small box to type an exact number, and the value in words. */
    LinearLayout slider(String name, int min, int max, int value, Fmt fmt, Num on) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, 0);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text(name, 13, INK, false);
        head.addView(t);
        EditText num = new EditText(this);
        num.setText(String.valueOf(value));
        num.setInputType(InputType.TYPE_CLASS_NUMBER);
        num.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        num.setSingleLine(true);
        num.setTextSize(13);
        num.setTextColor(INK);
        num.setGravity(Gravity.CENTER);
        num.setPadding(dp(4), dp(2), dp(4), dp(2));
        num.setSelectAllOnFocus(true);
        num.setContentDescription(name + " number");
        GradientDrawable nb = new GradientDrawable();
        nb.setCornerRadius(dp(8));
        nb.setStroke(dp(1), MUTED);
        num.setBackground(nb);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(54), ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.setMargins(dp(8), 0, dp(8), 0);
        head.addView(num, nlp);
        TextView unit = text(fmt.f(value), 12, MUTED, false);
        unit.setMaxLines(1);
        unit.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(unit, weight(1));
        box.addView(head);

        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(Math.max(0, Math.min(max - min, value - min)));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                unit.setText(fmt.f(p + min));
                num.setText(String.valueOf(p + min));
                on.set(p + min);
            }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { build(false); }
        });
        box.addView(s);

        // typing a number: applied when you press Done or tap elsewhere
        Runnable apply = () -> {
            int v;
            try {
                v = Integer.parseInt(num.getText().toString().trim());
            } catch (NumberFormatException e) {
                v = s.getProgress() + min;
            }
            v = Math.max(min, Math.min(max, v));
            if (v != s.getProgress() + min) {
                s.setProgress(v - min);
                unit.setText(fmt.f(v));
                on.set(v);
            }
            num.setText(String.valueOf(v));
        };
        num.setOnEditorActionListener((tv, id, ev) -> {
            if (id != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            apply.run();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(num.getWindowToken(), 0);
            num.clearFocus();
            h.post(() -> build(false));
            return true;
        });
        num.setOnFocusChangeListener((v, f) -> { if (!f) apply.run(); });
        return box;
    }

    View colorSlider(int current, ColorSlider.Pick pick) {
        SeekBar s = ColorSlider.make(this, current, pick, () -> build(false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        lp.setMargins(0, dp(4), 0, dp(4));
        s.setLayoutParams(lp);
        return s;
    }

    Switch toggle(String label, boolean on, java.util.function.Consumer<Boolean> set) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(INK);
        s.setTextSize(13);
        s.setChecked(on);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((b, c) -> set.accept(c));
        return s;
    }
}
