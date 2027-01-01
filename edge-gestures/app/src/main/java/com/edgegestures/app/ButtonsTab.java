package com.edgegestures.app;

import android.Manifest;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.appwidget.AppWidgetManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import rikka.shizuku.Shizuku;

/** The Button Mapping side of the app: what each button, tap and motion does, with the screen on and off. */
final class ButtonsTab {
    private static final String[] TABS = {"Flashlight", "Volume down", "Volume up", "Both volumes", "Power",
            "Back taps", "Motion", "Screen", "Other buttons", "Feel & setup", "TV"};
    /** The order the tabs are shown in: the two ready-made buttons first. */
    private static final int[] ORDER = {0, 10, 1, 2, 3, 4, 5, 6, 7, 8, 9};
    private static final int LIGHT = 0, SETUP = 9;
    static final int TV = 10;

    private final MainActivity a;
    int tab = LIGHT;

    private final TvPane tv;

    ButtonsTab(MainActivity a) { this.a = a; tv = new TvPane(a); }

    private Store store() { return a.store; }

    void rail(LinearLayout rail) {
        Switch all = new Switch(a);
        all.setText("All on");
        all.setTextColor(a.INK);
        all.setTextSize(13);
        all.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        all.setChecked(store().p.getBoolean("btn_master", true));
        all.setPadding(a.dp(4), a.dp(6), 0, a.dp(10));
        all.setOnCheckedChangeListener((b, c) -> store().setBool("btn_master", c));
        rail.addView(all);
        for (int i : ORDER) {
            final int t = i;
            int n = 0;
            if (i > LIGHT && i < SETUP) for (Btn b : Btn.group(store(), i)) n += count(b);
            rail.addView(a.plainTab(TABS[i] + (n > 0 ? "  · " + n : ""), tab == i, v -> { tab = t; a.build(true); }));
        }
    }

    private int count(Btn b) {
        return (b.on && !store().btn(b.id, true).isEmpty() ? 1 : 0) + (b.off && !store().btn(b.id, false).isEmpty() ? 1 : 0);
    }

    void pane(LinearLayout pane) {
        if (tab == LIGHT) { light(pane); return; }
        if (tab == SETUP) { setup(pane); return; }
        if (tab == TV) { tv.pane(pane); return; }
        pane.addView(a.text(TABS[tab], 20, a.INK, true));
        String intro = intro();
        if (intro != null) pane.addView(a.text(intro, 12, a.MUTED, false));
        if (tab <= Btn.G_COMBO) shizuku(pane, false);
        if (tab == Btn.G_BACK) {
            boolean bon = store().p.getBoolean("bt_on", false);
            pane.addView(a.toggle("Back taps", bon, c -> {
                if (!c) { store().setBool("bt_on", false); a.build(false); return; }
                a.dialog().setTitle("Turn on back taps?")
                        .setMessage("To feel taps on the back, the phone's motion sensor has to run all the time, even with the screen off. "
                                + "Expect roughly 3–8% more battery a day (a rough estimate; it depends on the phone).")
                        .setPositiveButton("Turn on", (d, w) -> { store().setBool("bt_on", true); a.build(false); })
                        .setNegativeButton("Keep off", (d, w) -> a.build(false))
                        .setOnCancelListener(d -> a.build(false))
                        .show();
            }));
            if (!bon) pane.addView(a.text("Off to save battery. Your back-tap actions are kept and come back when you turn this on.", 11, a.MUTED, false));
        }
        if (tab == Btn.G_MOTION) {
            boolean mon = store().p.getBoolean("mo_on", false);
            pane.addView(a.toggle("Shake and twist", mon, c -> { store().setBool("mo_on", c); a.build(false); }));
            pane.addView(a.text(mon ? "On. They only use battery once an action is set below." : "Off to save battery. Anything you set for them below waits until you turn this on.", 11, a.MUTED, false));
        }
        for (Btn b : Btn.group(store(), tab)) card(pane, b);
        if (tab == Btn.G_POWER) {
            pane.addView(a.button("Choose the phone's assistant app", v -> openSettings(Settings.ACTION_VOICE_INPUT_SETTINGS), false));
        } else if (tab == Btn.G_BACK) {
            LinearLayout c = a.card();
            c.addView(a.slider("Tap force needed", 0, 100, store().p.getInt("tap_force", 50), v -> v < 30 ? "light taps" : v > 70 ? "hard taps" : "firm taps",
                    v -> store().setInt("tap_force", v)));
            c.addView(a.text("Raise this if it goes off by itself. Taps while the phone is moving around are ignored. If another app or Honor already does something on a back tap, turn that one off or both will run.", 11, a.MUTED, false));
            pane.addView(c);
            battery(pane);
        } else if (tab == Btn.G_MOTION) {
            LinearLayout c = a.card();
            c.addView(a.slider("Shake strength needed", 0, 100, store().p.getInt("shake_force", 50), v -> v < 30 ? "gentle" : v > 70 ? "hard" : "medium",
                    v -> store().setInt("shake_force", v)));
            pane.addView(c);
            battery(pane);
        } else if (tab == Btn.G_SCREEN) screen(pane);
        else if (tab == Btn.G_OTHER) other(pane);
    }

    private String intro() {
        switch (tab) {
            case Btn.G_DOWN: case Btn.G_UP:
                return "A normal press still changes the volume. If you set something for screen on, apps that use this button themselves (like the camera's shutter) won't get it.";
            case Btn.G_COMBO: return "Combinations are the hardest to trigger by accident.";
            case Btn.G_POWER: return "Android keeps the power button mostly to itself. These are the ways around it.";
            case Btn.G_BACK: return "Taps on the back of the phone, felt by its motion sensor.";
            case Btn.G_MOTION: return "Ways of moving the phone.";
            case Btn.G_SCREEN: return "With the screen on you can tap a spot or swipe an edge. With it off, the phone hides touches from every app, except its own double-tap to wake.";
            case Btn.G_OTHER: return "Headset buttons, extra side buttons, or anything else that sends a signal.";
            default: return null;
        }
    }

    private void battery(LinearLayout pane) {
        pane.addView(a.text("Screen off: the phone has to stay awake to feel these, so they use extra battery. Volume buttons use much less.", 11, a.MUTED, false));
    }

    private void card(LinearLayout pane, Btn b) {
        LinearLayout c = a.card();
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(a.text(b.label, 15, a.ACCENT, true), MainActivity.weight(1));
        if (b.group == Btn.G_OTHER) {
            TextView x = a.text("✕", 16, a.MUTED, true);
            x.setPadding(a.dp(12), a.dp(6), a.dp(4), a.dp(6));
            x.setContentDescription("Remove " + b.label);
            x.setOnClickListener(v -> {
                store().setBtn(b.id, true, "");
                store().setBtn(b.id, false, "");
                List<Integer> l = store().learned();
                l.remove(Integer.valueOf(b.id.substring(1)));
                store().saveLearned(l);
                a.build(false);
            });
            head.addView(x);
        }
        c.addView(head);
        if (b.on) row(c, b, true, b.off ? "Screen on" : "Does");
        if (b.off) row(c, b, false, "Screen off");
        if (b.note != null) c.addView(a.text(b.note, 11, a.MUTED, false));
        pane.addView(c);
    }

    private void row(LinearLayout c, Btn b, boolean on, String label) {
        String cur = store().btn(b.id, on);
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, a.dp(9), 0, a.dp(9));
        r.addView(a.text(label, 14, a.INK, false), MainActivity.weight(2));
        TextView val = a.text((cur.isEmpty() ? "Not set" : Actions.label(a, cur)) + "  ›", 13, cur.isEmpty() ? a.MUTED : a.ACCENT, !cur.isEmpty());
        val.setGravity(Gravity.END);
        r.addView(val, MainActivity.weight(3));
        r.setOnClickListener(v -> a.pickAction(code -> { store().setBtn(b.id, on, code); a.build(false); }));
        c.addView(r);
    }

    // ---------------------------------------------------------------- flashlight: every way in one place

    private void light(LinearLayout pane) {
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(a.text("Flashlight", 20, a.INK, true), MainActivity.weight(1));
        TextView tryIt = a.text("Try it", 14, a.INK, true);
        tryIt.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(a.dp(18));
        g.setStroke(a.dp(1), a.MUTED);
        tryIt.setBackground(g);
        tryIt.setOnClickListener(v -> Torch.toggle(a));
        head.addView(tryIt);
        pane.addView(head);
        pane.addView(a.text("Every way to switch it. Turn on as many as you like; the same move turns it off again.", 12, a.MUTED, false));
        shizuku(pane, false);

        ways(pane, false, "Screen off", "Best: Hold volume down.");
        ways(pane, true, "Screen on", "You can also set any edge swipe to Flashlight.");
        pane.addView(a.button("Set an edge swipe", v -> a.openMode(MainActivity.GESTURES), false));

        LinearLayout more = a.card();
        more.addView(a.text("One-tap buttons", 15, a.ACCENT, true));
        more.addView(a.toggle("Button in notifications and on the lock screen", store().p.getBoolean("flash_note", false), c -> {
            if (c && Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 81);
            }
            store().setBool("flash_note", c);
        }));
        more.addView(a.button("Add flashlight widget", v -> pinWidget(), false));
        more.addView(a.button("Add flashlight Home Screen shortcut", v -> pinShortcut(), false));
        if (Build.VERSION.SDK_INT >= 33) more.addView(a.button("Add flashlight Quick Settings tile", v -> addTile(), false));
        more.addView(a.text("Already on your phone: swipe up from the bottom of the lock screen and tap the flashlight, or ask your voice assistant.", 11, a.MUTED, false));
        pane.addView(more);

        LinearLayout c = a.card();
        c.addView(a.text("Safety & brightness", 15, a.ACCENT, true));
        c.addView(a.toggle("Pocket guard", store().p.getBoolean("pocket_guard", true), v -> store().setBool("pocket_guard", v)));
        c.addView(a.text("With the screen off, the light won't turn on while something covers the top of the screen. It can always be turned off.", 11, a.MUTED, false));
        c.addView(a.slider("Turn off by itself", 0, 60, store().p.getInt("torch_off_min", 0), v -> v == 0 ? "never" : "after " + v + " min",
                v -> store().setInt("torch_off_min", v)));
        if (Torch.dimmable(a)) c.addView(a.slider("Brightness", 1, 100, store().p.getInt("torch_bright", 100), v -> v + "%",
                v -> store().setInt("torch_bright", v)));
        pane.addView(c);
    }

    private void ways(LinearLayout pane, boolean on, String title, String tip) {
        LinearLayout c = a.card();
        c.addView(a.text(title, 15, a.ACCENT, true));
        c.addView(a.text(tip, 11, a.MUTED, false));
        for (Btn b : Btn.all(store())) {
            if (on ? !b.on : !b.off) continue;
            String cur = store().btn(b.id, on);
            boolean mine = "flash".equals(cur);
            String label = b.label + (!mine && !cur.isEmpty() ? "\nnow: " + Actions.label(a, cur) : "");
            if (b.group == Btn.G_BACK && !store().p.getBoolean("bt_on", false)) label += "\nswitched off in the Back taps tab";
            if ((b.id.equals("SH") || b.id.equals("TW")) && !store().p.getBoolean("mo_on", false)) label += "\nswitched off in the Motion tab";
            c.addView(a.toggle(label, mine, v -> { store().setBtn(b.id, on, v ? "flash" : ""); a.build(false); }));
        }
        pane.addView(c);
    }

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(a);
        if (m.isRequestPinAppWidgetSupported()) m.requestPinAppWidget(new ComponentName(a, FlashWidget.class), null, null);
        else Toast.makeText(a, "Long-press your Home Screen → Widgets → " + Store.name(a), Toast.LENGTH_LONG).show();
    }

    private void pinShortcut() {
        ShortcutManager sm = a.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(a, "Your launcher doesn't allow adding shortcuts from apps", Toast.LENGTH_LONG).show();
            return;
        }
        sm.requestPinShortcut(new ShortcutInfo.Builder(a, "flash")
                .setShortLabel("Flashlight")
                .setIcon(Icon.createWithResource(a, R.drawable.ic_flash_app))
                .setIntent(new Intent(a, DoActivity.class).setAction(FlashWidget.ACTION_FLASH))
                .build(), null);
    }

    private void addTile() {
        if (Build.VERSION.SDK_INT < 33) return;
        a.getSystemService(StatusBarManager.class).requestAddTileService(new ComponentName(a, FlashTile.class),
                "PyroPhone light", Icon.createWithResource(a, R.drawable.ic_flash), a.getMainExecutor(), r -> { });
    }

    // ---------------------------------------------------------------- screen

    private void screen(LinearLayout pane) {
        LinearLayout c = a.card();
        c.addView(a.text("Tap spot", 15, a.ACCENT, true));
        c.addView(a.text("Shows once something is set for it above.", 11, a.MUTED, false));
        spot(c, "Left to right", "spot_x", 0, 100, 50, "%");
        spot(c, "Top to bottom", "spot_y", 0, 100, 4, "%");
        spot(c, "Width", "spot_w", 24, 240, 90, " dp");
        spot(c, "Height", "spot_h", 16, 160, 28, " dp");
        c.addView(a.text("Color", 13, a.MUTED, false));
        c.addView(a.colorSlider(store().p.getInt("spot_color", 0xFFF2B705), v -> store().setInt("spot_color", v)));
        c.addView(a.slider("See-through", 0, 100, store().p.getInt("spot_solid", 25), v -> v == 0 ? "invisible" : v + "% solid", v -> store().setInt("spot_solid", v)));
        pane.addView(c);
        pane.addView(a.button("Swipes: open Edge Gestures", v -> a.openMode(MainActivity.GESTURES), false));
        pane.addView(a.button("Honor's double-tap to wake (Accessibility features)", v -> openSettings(Settings.ACTION_SETTINGS), false));
    }

    private void spot(LinearLayout c, String name, String key, int min, int max, int def, String unit) {
        c.addView(a.slider(name, min, max, store().p.getInt(key, def), v -> v + unit, v -> store().setInt(key, v)));
    }

    // ---------------------------------------------------------------- other buttons

    private void other(LinearLayout pane) {
        LinearLayout c = a.card();
        boolean on = ButtonEngine.learning;
        c.addView(a.text("Find a button", 15, a.ACCENT, true));
        c.addView(a.text(on ? "Looking. Press the button now. To find a screen-off gesture, turn the screen off, do it, then come back here."
                : "Press a button once and it shows up here, ready to map. This also finds dark-screen gestures, if your phone reports them.", 12, a.INK, false));
        c.addView(a.button(on ? "Done" : "Start looking", v -> {
            ButtonEngine.learning = !on;
            if (EdgeService.instance != null && EdgeService.instance.buttons != null) EdgeService.instance.buttons.refresh();
            else Toast.makeText(a, "Turn on " + Store.name(a) + " in Accessibility settings first", Toast.LENGTH_LONG).show();
            a.build(false);
        }, true));
        pane.addView(c);
        shizuku(pane, false);
    }

    // ---------------------------------------------------------------- feel & setup

    private void setup(LinearLayout pane) {
        pane.addView(a.text("Feel & setup", 20, a.INK, true));
        shizuku(pane, true);
        LinearLayout c = a.card();
        c.addView(a.text("Feel", 15, a.ACCENT, true));
        c.addView(a.slider("Hold time", 300, 3000, store().p.getInt("btn_hold", 900), v -> v + " ms", v -> store().setInt("btn_hold", v)));
        c.addView(a.text("How long a button is held before it counts. Longer = fewer accidents.", 11, a.MUTED, false));
        c.addView(a.slider("Time between presses", 150, 800, store().p.getInt("btn_gap", 350), v -> v + " ms", v -> store().setInt("btn_gap", v)));
        c.addView(a.text("For double and triple presses.", 11, a.MUTED, false));
        c.addView(a.toggle("Vibrate when it works", store().vibrate(), v -> store().setBool("vibrate", v)));
        c.addView(a.toggle("Stay extra alert with the screen off", store().p.getBoolean("btn_alert", false), v -> store().setBool("btn_alert", v)));
        c.addView(a.text("Only turn this on if screen-off buttons are slow or get missed. It uses more battery.", 11, a.MUTED, false));
        pane.addView(c);

        LinearLayout l = a.card();
        l.addView(a.text("What it noticed", 15, a.ACCENT, true));
        l.addView(a.text("Screen-off listening: " + ButtonEngine.readerStatus, 12, a.INK, false));
        synchronized (ButtonEngine.LOG) {
            if (ButtonEngine.LOG.isEmpty()) l.addView(a.text("Nothing yet.", 12, a.MUTED, false));
            for (String s : ButtonEngine.LOG) l.addView(a.text(s, 12, a.MUTED, false));
        }
        l.addView(a.button("Refresh", v -> a.build(false), false));
        pane.addView(l);
    }

    /** Shizuku's state, and the one button that moves it forward. Hidden when all is well, unless asked for. */
    private void shizuku(LinearLayout pane, boolean always) {
        int st = Shell.state(a);
        if (st == Shell.READY && !always) return;
        LinearLayout c = a.card();
        if (st == Shell.READY) {
            c.addView(a.text("✓ Shizuku is running and allowed", 15, a.ACCENT, true));
            c.addView(a.text("Volume and other buttons work with the screen off. Start Shizuku again after the phone restarts.", 11, a.MUTED, false));
            c.addView(a.button("Stop the phone from putting this app to sleep", v -> new Thread(() -> {
                String r;
                try { r = Shell.run("cmd deviceidle whitelist +" + a.getPackageName()); } catch (Exception e) { r = "Didn't work: " + e.getMessage(); }
                final String out = r;
                a.runOnUiThread(() -> Toast.makeText(a, out.startsWith("Added") ? "Done" : out.isEmpty() ? "Already done" : out, Toast.LENGTH_LONG).show());
            }).start(), false));
        } else {
            c.addView(a.text("Screen-off buttons need Shizuku", 15, a.ACCENT, true));
            if (st == Shell.NO_PERMISSION) {
                c.addView(a.text("It's running. Just let this app use it.", 13, a.INK, false));
                c.addView(a.button("Allow in Shizuku", v -> { try { Shizuku.requestPermission(5); } catch (RuntimeException e) { a.build(false); } }, true));
            } else if (st == Shell.NOT_RUNNING) {
                c.addView(a.text("Open it and tap Start. It needs this after each phone restart.", 13, a.INK, false));
                c.addView(a.button("Open Shizuku", v -> {
                    Intent i = a.getPackageManager().getLaunchIntentForPackage(Shell.PKG);
                    if (i != null) a.startActivity(i);
                }, true));
            } else {
                c.addView(a.text("A free app that gives this one ADB rights without a computer.", 13, a.INK, false));
                c.addView(a.button("Get Shizuku", v -> {
                    try {
                        a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + Shell.PKG)));
                    } catch (RuntimeException ignored) { }
                }, true));
            }
        }
        pane.addView(c);
    }

    private void openSettings(String action) {
        try {
            a.startActivity(new Intent(action));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
