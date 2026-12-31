package com.edgegestures.app;

import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** The Screen Buttons side of the app: floating buttons like the voice bubble, each with its own look and actions. */
final class ScreenBtnTab {
    private final MainActivity a;
    int sel = 0;
    private List<ScreenBtn> list;
    private ScreenBtnView preview;
    private boolean sizeOpened;

    ScreenBtnTab(MainActivity a) { this.a = a; }

    private void save() { ScreenBtn.save(a.store.p, list); }

    void rail(LinearLayout rail) {
        list = ScreenBtn.load(a.store.p);
        for (int i = 0; i < list.size(); i++) {
            final int t = i;
            ScreenBtn b = list.get(i);
            rail.addView(a.plainTab((b.on ? "● " : "○ ") + b.name, sel == i, v -> { sel = t; a.build(true); }));
        }
        rail.addView(a.plainTab("All buttons", sel == ALL, v -> { sel = ALL; a.build(true); }));
        rail.addView(a.plainTab("🔦 Flash­light", sel == FLASH, v -> { sel = FLASH; a.build(true); }));
        rail.addView(a.plainTab("+ Add button", false, v -> {
            list = ScreenBtn.load(a.store.p);
            list.add(ScreenBtn.fresh(list.size() + 1));
            sel = list.size() - 1;
            save();
            a.build(true);
        }));
    }

    static final int FLASH = -1, ALL = -2;

    void pane(LinearLayout pane) {
        list = ScreenBtn.load(a.store.p);
        if (sel == FLASH) { flashPage(pane); return; }
        if (sel == ALL) { allPage(pane); return; }
        if (list.isEmpty()) {
            pane.addView(a.text("Screen Buttons", 20, a.INK, true));
            pane.addView(a.text("Floating buttons that sit on any edge, like the voice bubble. Each one can open an app, a panel or anything else on a tap, a double tap or a hold.", 13, a.MUTED, false));
            pane.addView(a.button("+ Add a button", v -> {
                list.add(ScreenBtn.fresh(1));
                sel = 0;
                save();
                a.build(true);
            }, true));
            return;
        }
        if (sel >= list.size() || sel < 0) sel = list.size() - 1;
        ScreenBtn b = list.get(sel);

        // name and on/off
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(a.text(b.name, 20, a.INK, true), MainActivity.weight(1));
        android.widget.Button test = a.button("Test", v -> {
            if (b.tap == null || b.tap.isEmpty()) { android.widget.Toast.makeText(a, "Pick a Tap action first", android.widget.Toast.LENGTH_SHORT).show(); return; }
            if (preview != null) preview.pressed();
            if (Tv.CODE.equals(b.tap)) { Tv.toggle(a); return; }   // works without the service
            EdgeService s = EdgeService.instance;
            if (s == null) { android.widget.Toast.makeText(a, "Turn on " + Store.name(a) + " in Accessibility settings first", android.widget.Toast.LENGTH_LONG).show(); return; }
            Actions.perform(s, b.tap);
        }, false);
        test.setMinWidth(0);
        test.setMinimumWidth(0);
        test.setPadding(a.dp(14), a.dp(4), a.dp(14), a.dp(4));
        test.setContentDescription("Test: does what a tap on this button does");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(40));
        tlp.setMargins(0, 0, a.dp(6), 0);
        head.addView(test, tlp);
        head.addView(a.toggle(b.on ? "On" : "Off", b.on, c -> { b.on = c; save(); a.build(false); }));
        pane.addView(head);

        // live preview
        FrameLayout stage = new FrameLayout(a);
        stage.setBackgroundColor(a.CARD);
        preview = new ScreenBtnView(a, b);
        boolean horiz = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int pw = a.dp(horiz ? b.len : b.depth), ph = a.dp(horiz ? b.depth : b.len);
        int g = b.edge == ScreenBtn.BOTTOM ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                : b.edge == ScreenBtn.TOP ? Gravity.TOP | Gravity.CENTER_HORIZONTAL
                : b.edge == ScreenBtn.LEFT ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.END | Gravity.CENTER_VERTICAL;
        stage.addView(preview, new FrameLayout.LayoutParams(pw, ph, g));
        int stageH = Math.max(a.dp(110), ph + a.dp(20));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stageH);
        slp.setMargins(0, a.dp(6), 0, a.dp(6));
        pane.addView(stage, slp);
        pane.addView(a.text("Preview. Colors that match the screen show your own colors here.", 11, a.MUTED, false));

        // what it does
        LinearLayout act = a.section("sb_act", "What it does", label(b.tap) + " · " + label(b.dbl) + " · " + label(b.hold));
        if (act != null) {
            act.addView(actionRow("Tap", b.tap, code -> { b.tap = code; save(); a.build(false); }));
            act.addView(actionRow("Double tap", b.dbl, code -> { b.dbl = code; save(); a.build(false); }));
            act.addView(actionRow("Hold", b.hold, code -> { b.hold = code; save(); a.build(false); }));
            act.addView(a.text("Tap a row to choose; hold a row to clear it. With a double tap set, a single tap waits a moment to make sure.", 11, a.MUTED, false));
            EditText name = new EditText(a);
            name.setSingleLine(true);
            name.setText(b.name);
            name.setTextColor(a.INK);
            name.setHint("Button name");
            name.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int bf, int c) { }
                @Override public void afterTextChanged(Editable s) { b.name = s.toString().trim().isEmpty() ? "Button" : s.toString().trim(); save(); }
            });
            act.addView(a.text("Name", 13, a.MUTED, false));
            act.addView(name);
        }

        // where
        LinearLayout where = a.section("sb_where", "Edge & position", ScreenBtn.EDGES[b.edge] + " edge · " + b.pos + "%");
        if (where != null) {
            where.addView(a.choices(ScreenBtn.EDGES, b.edge, 4, v -> { b.edge = v; save(); a.build(false); }));
            where.addView(a.slider("Position along the edge", 0, 100, b.pos, v -> v + "%", v -> { b.pos = v; save(); }));
            where.addView(a.slider("Distance from the edge", 0, 200, b.lift, v -> v + " dp", v -> { b.lift = v; save(); }));
            where.addView(a.toggle("Lock position (no dragging)", b.lockPos, c -> { b.lockPos = c; save(); }));
            where.addView(a.text("Drag a button on the screen to slide it along its edge. Side buttons let go on the other half of the screen move to that side.", 11, a.MUTED, false));
            where.addView(a.text("While you type", 13, a.MUTED, false));
            where.addView(a.choices(ScreenBtn.KB, b.kb, 1, v -> { b.kb = v; save(); a.build(false); }));
        }

        // size and touch area
        boolean horiz2 = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int bw = horiz2 ? b.len : b.depth, bh = horiz2 ? b.depth : b.len;
        int tw = horiz2 ? b.touchLen : b.touchDepth, th = horiz2 ? b.touchDepth : b.touchLen;
        if (!sizeOpened) { sizeOpened = true; a.openSection("sb_size"); }
        LinearLayout size = a.section("sb_size", "Size & activation area", bw + "×" + bh + " dp · touch " + tw + "×" + th);
        if (size != null) {
            size.addView(a.text("Button", 14, a.INK, true));
            size.addView(a.slider("Width", 12, 360, bw, v -> v + " dp", v -> { if (horiz2) b.len = v; else b.depth = v; save(); }));
            size.addView(a.slider("Height", 12, 360, bh, v -> v + " dp", v -> { if (horiz2) b.depth = v; else b.len = v; save(); }));
            size.addView(a.text("Activation area", 14, a.INK, true));
            size.addView(a.slider("Width", 8, 400, tw, v -> v + " dp", v -> { if (horiz2) b.touchLen = v; else b.touchDepth = v; save(); }));
            size.addView(a.slider("Height", 8, 400, th, v -> v + " dp", v -> { if (horiz2) b.touchDepth = v; else b.touchLen = v; save(); }));
            size.addView(a.text("The invisible area that catches your finger, centered on the button. It can be bigger or smaller than the button itself.", 11, a.MUTED, false));
            size.addView(a.toggle("Show activation area", b.showArea, c -> { b.showArea = c; save(); }));
            size.addView(a.button("Match the button's size", v -> {
                float[] vis = new ScreenBtnView(a, b).visibleDp();   // the shape as drawn, not its box
                b.touchLen = Math.round(vis[0]);
                b.touchDepth = Math.round(vis[1]);
                save();
                a.build(false);
            }, false));
        }

        // style and symbol
        LinearLayout style = a.section("sb_style", "Style & symbol", ScreenBtn.SHAPES[b.shape] + " · " + (b.symbol.isEmpty() ? "no symbol" : b.symbol));
        if (style != null) {
            style.addView(a.choices(ScreenBtn.SHAPES, b.shape, 2, v -> { b.shape = v; save(); a.build(false); }));
            style.addView(a.button("Symbol:  " + (b.symbol.isEmpty() ? "none" : b.symbol) + "   ▼", v -> pickSymbol(b), true));
            style.addView(a.slider("Symbol size", 30, 200, b.symSize, v -> v + "%", v -> { b.symSize = v; save(); if (preview != null) preview.set(b); }));
            style.addView(a.toggle("Bright yellow while the flashlight is on", b.flashY, c -> { b.flashY = c; save(); }));
            style.addView(a.toggle("Glassy rim", b.rim, c -> { b.rim = c; save(); if (preview != null) preview.set(b); }));
        }

        // FX: colors
        LinearLayout fx = a.section("sb_fx", "FX · colors & see-through", ScreenBtn.COLOR_SRC[b.colorSrc] + " · " + b.opacity + "% solid");
        if (fx != null) {
            fx.addView(a.choices(ScreenBtn.COLOR_SRC, b.colorSrc, 2, v -> pickSource(v, () -> { b.colorSrc = v; save(); a.build(false); })));
            if (b.colorSrc == ScreenBtn.CYCLE) {
                fx.addView(a.text("Look", 13, a.MUTED, false));
                fx.addView(a.choices(ScreenBtn.SCHEMES, b.scheme, 3, v -> { b.scheme = v; save(); a.build(false); }));
            }
            fx.addView(a.text(b.colorSrc == 0 ? "Your own gradient, from the two colors below."
                    : b.colorSrc == 1 ? "Picks up the main colors on the screen every couple of seconds and fades to them. The two colors below are used in the preview."
                    : b.colorSrc == 2 ? "Picks up the keyboard's colors while it's open. The two colors below are used until then."
                    : b.colorSrc == ScreenBtn.CYCLE ? "A glowing gradient that slowly drifts through every color, each button at its own pace. Dark glows softly, Bright is vivid, Glossy adds a shine."
                    : "Frosted, see-through glass with a bright rim. Gradient color 1 adds a faint tint.", 11, a.MUTED, false));
            if (b.colorSrc == 1 || b.colorSrc == 2) fx.addView(matchStatusView());
            fx.addView(a.text("Gradient color 1", 13, a.MUTED, false));
            fx.addView(a.colorSlider(b.c1, c -> { b.c1 = c; save(); }));
            fx.addView(a.text("Gradient color 2", 13, a.MUTED, false));
            fx.addView(a.colorSlider(b.c2, c -> { b.c2 = c; save(); }));
            fx.addView(a.slider("Button see-through", 5, 100, b.opacity, v -> v + "% solid", v -> { b.opacity = v; save(); if (preview != null) preview.set(b); }));
            fx.addView(a.text("Symbol color", 13, a.MUTED, false));
            fx.addView(a.colorSlider(b.symColor, c -> { b.symColor = c; save(); }));
            fx.addView(a.slider("Symbol see-through", 0, 100, b.symOpacity, v -> v == 0 ? "hidden" : v + "% solid", v -> { b.symOpacity = v; save(); if (preview != null) preview.set(b); }));
            fx.addView(a.text("Colored emoji keep their own colors; plain symbols take the symbol color.", 11, a.MUTED, false));
        }

        // animations
        LinearLayout anim = a.section("sb_anim", "Animations", ScreenBtn.IDLE[b.idle] + " · on press: " + ScreenBtn.PRESS[b.press]);
        if (anim != null) {
            anim.addView(a.text("While it waits", 13, a.MUTED, false));
            anim.addView(a.choices(ScreenBtn.IDLE, b.idle, 4, v -> { b.idle = v; save(); a.build(false); }));
            anim.addView(a.slider("Speed", 1, 10, b.idleSpeed, v -> v * 20 + "%", v -> { b.idleSpeed = v; save(); if (preview != null) preview.set(b); }));
            anim.addView(a.text("When you press it", 13, a.MUTED, false));
            anim.addView(a.choices(ScreenBtn.PRESS, b.press, 4, v -> { b.press = v; save(); a.build(false); if (preview != null) preview.post(() -> preview.pressed()); }));
            anim.addView(a.button("Try the press animation", v -> { if (preview != null) preview.pressed(); }, false));
        }

        LinearLayout row = new LinearLayout(a);
        row.addView(a.button("Duplicate", v -> {
            try {
                ScreenBtn c = ScreenBtn.from(b.json());
                c.id = "b" + System.currentTimeMillis();
                c.name = b.name + " copy";
                c.pos = Math.min(100, b.pos + 15);
                list.add(c);
                sel = list.size() - 1;
                save();
                a.build(true);
            } catch (Exception ignored) { }
        }, false), MainActivity.weight(1));
        row.addView(a.button("Delete", v -> a.dialog().setTitle("Delete \"" + b.name + "\"?")
                .setPositiveButton("Delete", (d, w) -> { list.remove(b); sel = Math.max(0, sel - 1); save(); a.build(true); })
                .setNegativeButton("Cancel", null).show(), false), MainActivity.weight(1));
        pane.addView(row);
    }

    /** A live line: what the last screen match picked, or why it couldn't. */
    private View matchStatusView() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, a.dp(6), 0, a.dp(6));
        View s1 = new View(a), s2 = new View(a);
        TextView t = a.text("", 12, a.INK, false);
        row.addView(s1, new LinearLayout.LayoutParams(a.dp(18), a.dp(18)));
        row.addView(s2, new LinearLayout.LayoutParams(a.dp(18), a.dp(18)));
        LinearLayout.LayoutParams tl = MainActivity.weight(1);
        tl.setMargins(a.dp(8), 0, 0, 0);
        row.addView(t, tl);
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!row.isAttachedToWindow() && row.getParent() != null) return;
                String st = ScreenButtons.matchStatus;
                long ago = (System.currentTimeMillis() - ScreenButtons.matchAt) / 1000;
                if (st == null) {
                    t.setText("Matching: nothing yet. Is PyroPhone turned on in Accessibility settings, and this button switched on?");
                    s1.setVisibility(View.GONE); s2.setVisibility(View.GONE);
                } else if (ScreenButtons.matchOk) {
                    t.setText("Matching: last colors picked " + ago + " s ago");
                    s1.setVisibility(View.VISIBLE); s2.setVisibility(View.VISIBLE);
                    s1.setBackgroundColor(ScreenButtons.matchTop);
                    s2.setBackgroundColor(ScreenButtons.matchBottom);
                } else {
                    t.setText("Matching isn't working: " + st + " (" + ago + " s ago)");
                    s1.setVisibility(View.GONE); s2.setVisibility(View.GONE);
                }
                row.postDelayed(this, 1000);
            }
        };
        row.post(tick);
        return row;
    }

    // ---- what shows while the flashlight is on

    private boolean fb(String k, boolean def) { return a.store.p.getBoolean(k, def); }
    private int fi(String k, int def) { return a.store.p.getInt(k, def); }

    private void flashPage(LinearLayout pane) {
        pane.addView(a.text("🔦 Flashlight on", 20, a.INK, true));
        pane.addView(a.text("Signs that the flashlight is on, whatever turned it on (a screen button, the tile, a gesture, another app), so you notice when it was switched on by accident.", 12, a.MUTED, false));
        pane.addView(a.button(Torch.on ? "Turn the flashlight off" : "Turn the flashlight on to try these", v -> {
            Torch.toggle(a);
            pane.postDelayed(() -> a.build(false), 400);
        }, true));

        if (!flashOpened) { flashOpened = true; a.openSection("fl_main"); }
        LinearLayout m = a.section("fl_main", "Glow, status bar & off button", null);
        if (m != null) {
            m.addView(a.text("Color", 13, a.MUTED, false));
            m.addView(a.colorSlider(fi("fl_color", FlashFx.DEF_COLOR), c -> a.store.setInt("fl_color", c)));
            m.addView(a.toggle("Glow around all the edges", fb("fl_glow", true), c -> { a.store.setBool("fl_glow", c); a.build(false); }));
            if (fb("fl_glow", true)) {
                m.addView(a.slider("Glow strength", 5, 100, fi("fl_glow_a", 45), v -> v + "%", v -> a.store.setInt("fl_glow_a", v)));
                m.addView(a.slider("Glow width", 6, 120, fi("fl_glow_w", 26), v -> v + " dp", v -> a.store.setInt("fl_glow_w", v)));
                m.addView(a.toggle("Slow pulse", fb("fl_pulse", true), c -> a.store.setBool("fl_pulse", c)));
            }
            m.addView(a.toggle("Color the status bar", fb("fl_bar", true), c -> { a.store.setBool("fl_bar", c); a.build(false); }));
            if (fb("fl_bar", true))
                m.addView(a.slider("Status bar color strength", 5, 100, fi("fl_bar_a", 55), v -> v + "%", v -> a.store.setInt("fl_bar_a", v)));
            m.addView(a.toggle("\"Tap to turn off\" button at the top", fb("fl_pill", true), c -> a.store.setBool("fl_pill", c)));
        }

        LinearLayout x = a.section("fl_extra", "Scope, blur, flames & sparks", null);
        if (x != null) {
            x.addView(a.toggle("Scope: darker toward the edges, clear in the middle", fb("fl_scope", false), c -> { a.store.setBool("fl_scope", c); a.build(false); }));
            if (fb("fl_scope", false))
                x.addView(a.slider("Scope darkness", 5, 100, fi("fl_scope_a", 55), v -> v + "%", v -> a.store.setInt("fl_scope_a", v)));
            if (Build.VERSION.SDK_INT >= 31) {
                x.addView(a.toggle("Soft blur over the whole screen", fb("fl_blur", false), c -> { a.store.setBool("fl_blur", c); a.build(false); }));
                if (fb("fl_blur", false))
                    x.addView(a.slider("Blur amount", 1, 30, fi("fl_blur_r", 6), v -> v + "", v -> a.store.setInt("fl_blur_r", v)));
                x.addView(a.text("Android only lets an overlay blur the whole screen evenly, not just the edges, so for the gun-scope look use Scope (with or without a light blur).", 11, a.MUTED, false));
            }
            x.addView(a.toggle("Flames", fb("fl_fire", false), c -> { a.store.setBool("fl_fire", c); a.build(false); }));
            if (fb("fl_fire", false)) {
                x.addView(a.slider("Flames see-through", 5, 100, fi("fl_fire_a", 35), v -> v + "% solid", v -> a.store.setInt("fl_fire_a", v)));
                x.addView(a.slider("Flame height", 10, 100, fi("fl_fire_h", 45), v -> v + "% of the screen", v -> a.store.setInt("fl_fire_h", v)));
            }
            x.addView(a.toggle("Rising sparks", fb("fl_sparks", false), c -> a.store.setBool("fl_sparks", c)));
            x.addView(a.text("Flames and sparks keep drawing while the flashlight is on, so they use more battery than the glow.", 11, a.MUTED, false));
        }
        pane.addView(a.text("Screen buttons can also turn bright yellow while it's on: each button's Style & symbol section has a switch for it (on by default for buttons that work the flashlight).", 11, a.MUTED, false));
    }

    private boolean flashOpened;

    /** Matching the screen or keyboard takes screenshots every few seconds: ask first. */
    private void pickSource(int v, Runnable go) {
        if (v != 1 && v != 2) { go.run(); return; }
        a.dialog().setTitle("Uses more battery")
                .setMessage("Matching the " + (v == 1 ? "screen" : "keyboard") + " takes a screenshot every few seconds whenever something on screen changes. "
                        + "Expect roughly 2–5% more battery a day (a rough estimate). Color cycle looks lively and costs very little.")
                .setPositiveButton("Use it anyway", (d, w) -> go.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Change every button at once. */
    private void allPage(LinearLayout pane) {
        pane.addView(a.text("All buttons", 20, a.INK, true));
        pane.addView(a.text("Whatever you set here goes to every screen button at once. You can still change any button on its own afterwards.", 12, a.MUTED, false));
        if (list.isEmpty()) { pane.addView(a.text("No buttons yet.", 13, a.MUTED, false)); return; }
        ScreenBtn first = list.get(0);
        LinearLayout c = a.card();
        c.addView(a.text("Colors", 13, a.MUTED, false));
        c.addView(a.choices(ScreenBtn.COLOR_SRC, first.colorSrc, 2, v -> pickSource(v, () -> { for (ScreenBtn x : list) x.colorSrc = v; save(); a.build(false); })));
        c.addView(a.text("Look (for Color cycle)", 13, a.MUTED, false));
        c.addView(a.choices(ScreenBtn.SCHEMES, first.scheme, 3, v -> { for (ScreenBtn x : list) { x.scheme = v; x.colorSrc = ScreenBtn.CYCLE; } save(); a.build(false); }));
        c.addView(a.slider("Button see-through", 5, 100, first.opacity, v -> v + "% solid", v -> { for (ScreenBtn x : list) x.opacity = v; save(); }));
        c.addView(a.slider("Symbol see-through", 0, 100, first.symOpacity, v -> v == 0 ? "hidden" : v + "% solid", v -> { for (ScreenBtn x : list) x.symOpacity = v; save(); }));
        c.addView(a.text("Shapes and sizes", 13, a.MUTED, false));
        c.addView(a.choices(ScreenBtn.SHAPES, first.shape, 2, v -> { for (ScreenBtn x : list) x.shape = v; save(); a.build(false); }));
        pane.addView(c);
    }

    private String label(String code) {
        return code == null || code.isEmpty() ? "—" : Actions.label(a, code);
    }

    private View actionRow(String what, String code, MainActivity.Pick set) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, a.dp(9), 0, a.dp(9));
        r.addView(a.text(what, 14, a.INK, false), MainActivity.weight(2));
        boolean none = code == null || code.isEmpty();
        TextView val = a.text((none ? "Not set" : Actions.label(a, code)) + "  ›", 13, none ? a.MUTED : a.ACCENT, !none);
        val.setGravity(Gravity.END);
        r.addView(val, MainActivity.weight(3));
        r.setOnClickListener(v -> a.pickAction(set));
        r.setOnLongClickListener(v -> { set.pick(""); return true; });
        return r;
    }

    /** A list of symbols by kind, plus a box to type any symbol or emoji. */
    private void pickSymbol(ScreenBtn b) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        EditText own = new EditText(a);
        own.setSingleLine(true);
        own.setHint("Or type any symbol or emoji");
        box.addView(own);
        final android.app.AlertDialog[] dlg = {null};
        View.OnClickListener pick = v -> {
            b.symbol = (String) v.getTag();
            save();
            if (dlg[0] != null) dlg[0].dismiss();
            a.build(false);
        };
        TextView noneBtn = cell("", "None", pick);
        box.addView(noneBtn);
        for (String[] group : ScreenBtn.SYMBOLS) {
            TextView h = a.text(group[0], 13, a.ACCENT, true);
            h.setPadding(0, a.dp(10), 0, a.dp(4));
            box.addView(h);
            LinearLayout line = null;
            for (int i = 1; i < group.length; i++) {
                if ((i - 1) % 7 == 0) {
                    line = new LinearLayout(a);
                    box.addView(line);
                }
                line.addView(cell(group[i], group[i], pick), new LinearLayout.LayoutParams(0, a.dp(44), 1));
            }
            int rest = (group.length - 1) % 7;
            if (rest != 0 && line != null) for (int k = rest; k < 7; k++) line.addView(new View(a), new LinearLayout.LayoutParams(0, a.dp(44), 1));
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        dlg[0] = a.dialog().setTitle("Choose a symbol").setView(sv)
                .setPositiveButton("Use typed", (d, w) -> {
                    String s = own.getText().toString().trim();
                    if (!s.isEmpty()) {
                        int end = s.offsetByCodePoints(0, Math.min(2, s.codePointCount(0, s.length())));
                        b.symbol = s.substring(0, end);
                        save();
                        a.build(false);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private TextView cell(String sym, String label, View.OnClickListener pick) {
        TextView t = a.text(label, sym.isEmpty() ? 14 : 22, a.INK, false);
        t.setGravity(Gravity.CENTER);
        t.setTag(sym);
        t.setPadding(0, a.dp(4), 0, a.dp(4));
        t.setOnClickListener(pick);
        return t;
    }
}
