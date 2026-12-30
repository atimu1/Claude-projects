package com.edgegestures.app;

import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.List;

/** Button Mapping → TV: connect the living room TV once, then put its on/off button wherever it's wanted. */
final class TvPane {
    private final MainActivity a;
    private boolean working;
    private String note;
    private List<String[]> found;

    TvPane(MainActivity a) { this.a = a; }

    void pane(LinearLayout pane) {
        pane.addView(a.text(Tv.NAME, 20, a.INK, true));
        pane.addView(a.text("Turns the Google TV in your living room, and the TV it's plugged into, on or off over your home Wi-Fi.", 12, a.MUTED, false));
        boolean paired = Tv.paired(a);

        LinearLayout c = a.card();
        if (paired) {
            c.addView(a.text("✓ Connected", 15, a.ACCENT, true));
            c.addView(a.button("Turn the TV on / off", v -> Tv.toggle(a), true));
            c.addView(a.button("Connect a different TV", v -> { Tv.forget(a); TvWidget.refresh(a); note = null; found = null; a.build(false); }, false));
            c.addView(a.text("If only the Google TV turns off and the screen stays lit, turn on HDMI-CEC in the Google TV's settings (Display & sound) and in the TV's own settings, where the brand may call it something else.", 11, a.MUTED, false));
        } else {
            c.addView(a.text("Connect it (one time)", 15, a.ACCENT, true));
            c.addView(a.text("1. Turn the TV on.\n2. Have this phone on the same Wi-Fi.\n3. Tap Find my TV, pick it, and type the code the TV shows.", 13, a.INK, false));
            if (!working) c.addView(a.button(found == null ? "Find my TV" : "Look again", v -> find(), found == null || found.isEmpty()));
            if (note != null) c.addView(a.text(note, 13, a.INK, false));
            if (!working && found != null) {
                for (String[] t : found) c.addView(a.button(t[1] + "\n" + t[0], v -> pair(t[0]), true));
                if (found.isEmpty()) c.addView(a.button("Type the TV's IP address", v -> typeAddress(), false));
            }
        }
        pane.addView(c);

        LinearLayout w = a.card();
        w.addView(a.text("Where the button goes", 15, a.ACCENT, true));
        w.addView(a.text("Panels: hold an empty spot in an apps panel, tap +, and pick \"" + Tv.NAME + "\". The widget can go in a panel too.\n\n"
                + "Swipes, volume buttons and screen buttons: pick \"" + Tv.NAME + " on/off\" from the list of actions.", 12, a.INK, false));
        w.addView(a.button("Add TV widget to the Home Screen", v -> pinWidget(), true));
        w.addView(a.button("Add TV Home Screen shortcut", v -> pinShortcut(), false));
        pane.addView(w);

        LinearLayout l = a.card();
        l.addView(a.text("Widget look", 15, a.ACCENT, true));
        l.addView(a.colorSlider(Tv.prefs(a).getInt("color", TvWidget.COLOR), v -> {
            Tv.prefs(a).edit().putInt("color", v).apply();
            TvWidget.refresh(a);
        }));
        l.addView(a.slider("See-through", 0, 100, Tv.prefs(a).getInt("solid", TvWidget.SOLID), v -> v == 0 ? "invisible" : v + "% solid", v -> {
            Tv.prefs(a).edit().putInt("solid", v).apply();
            TvWidget.refresh(a);
        }));
        pane.addView(l);
    }

    private interface Job { void run() throws Exception; }

    /** Runs something slow off the screen's thread, then redraws. */
    private void work(String busyNote, Job job) {
        if (working) return;
        working = true;
        note = busyNote;
        a.build(false);
        new Thread(() -> {
            String err = null;
            try { job.run(); } catch (Exception e) { err = explain(e); }
            String out = err;
            a.runOnUiThread(() -> {
                working = false;
                if (out != null) note = out;
                if (!a.isDestroyed()) a.build(false);
            });
        }).start();
    }

    private String explain(Exception e) {
        if (!Tv.onWifi(a)) return "This phone isn't on Wi-Fi. Join your home Wi-Fi and try again.";
        if (e instanceof AtvLink.WrongCode) return "That code didn't match. Pick the TV again to get a new one.";
        return "The TV didn't answer (" + e.getMessage() + "). Make sure it's on, then try again.";
    }

    private void find() {
        found = null;
        work("Looking for TVs on your Wi-Fi…", () -> {
            List<String[]> f = Tv.find(a);
            found = f;
            if (!f.isEmpty()) note = f.size() == 1 ? "Found it. Tap to connect:" : "Tap your living room TV:";
            else note = Tv.onWifi(a)
                    ? "No Google TV found. Check the TV is on and on this same Wi-Fi, not a guest network. An older Chromecast without its own remote can't be controlled this way."
                    : "This phone isn't on Wi-Fi. Join your home Wi-Fi and try again.";
        });
    }

    private void typeAddress() {
        EditText e = field("192.168.1.50");
        e.setInputType(InputType.TYPE_CLASS_PHONE);
        a.dialog().setTitle("TV's IP address").setMessage("On the TV: Settings → Network & internet → your Wi-Fi.")
                .setView(wrap(e)).setNegativeButton("Cancel", null)
                .setPositiveButton("Connect", (d, w) -> {
                    String h = e.getText().toString().trim();
                    if (h.matches("\\d{1,3}(\\.\\d{1,3}){3}")) pair(h);
                    else Toast.makeText(a, "That doesn't look like an IP address", Toast.LENGTH_LONG).show();
                }).show();
    }

    private void pair(String host) {
        work("Asking the TV for a code…", () -> {
            AtvLink.Pairing p = new AtvLink.Pairing(Tv.id(a), host);
            a.runOnUiThread(() -> {
                note = "Type the code on the TV.";
                if (a.isDestroyed()) close(p); else askCode(p, host, null);
            });
        });
    }

    private void askCode(AtvLink.Pairing p, String host, String problem) {
        EditText e = field("6 letters and numbers");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6), new InputFilter.AllCaps()});
        AlertDialog d = a.dialog().setTitle("Code on the TV")
                .setMessage(problem == null ? "Type the code showing on your TV." : problem)
                .setView(wrap(e))
                .setNegativeButton("Cancel", (x, w) -> { note = null; close(p); a.build(false); })
                .setPositiveButton("Connect", (x, w) -> {
                    String code = e.getText().toString();
                    work("Connecting…", () -> {
                        try {
                            p.finish(code);
                        } catch (AtvLink.WrongCode bad) {
                            if (p.usable()) {
                                a.runOnUiThread(() -> { if (a.isDestroyed()) close(p); else askCode(p, host, "That code didn't match. Check it and try again."); });
                                return;
                            }
                            p.close();
                            throw bad;
                        } catch (Exception other) {
                            p.close();
                            throw other;
                        }
                        p.close();
                        Tv.remember(a, host, p.certName);
                        TvWidget.refresh(a);
                        note = null;
                    });
                }).create();
        d.setCanceledOnTouchOutside(false);
        d.setOnCancelListener(x -> { note = null; close(p); a.build(false); });
        d.show();
        e.requestFocus();
    }

    /** Closing says goodbye over the network, which Android doesn't allow on the screen's thread. */
    private static void close(AtvLink.Pairing p) { new Thread(p::close).start(); }

    private EditText field(String hint) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(20);
        e.setGravity(Gravity.CENTER);
        return e;
    }

    private LinearLayout wrap(EditText e) {
        LinearLayout box = new LinearLayout(a);
        box.setPadding(a.dp(22), a.dp(6), a.dp(22), 0);
        box.addView(e, MainActivity.weight(1));
        return box;
    }

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(a);
        if (m.isRequestPinAppWidgetSupported()) m.requestPinAppWidget(new ComponentName(a, TvWidget.class), null, null);
        else Toast.makeText(a, "Long-press your Home Screen → Widgets → " + Store.name(a), Toast.LENGTH_LONG).show();
    }

    private void pinShortcut() {
        ShortcutManager sm = a.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(a, "Your launcher doesn't allow adding shortcuts from apps", Toast.LENGTH_LONG).show();
            return;
        }
        sm.requestPinShortcut(new ShortcutInfo.Builder(a, "tv")
                .setShortLabel(Tv.NAME)
                .setIcon(Icon.createWithResource(a, R.drawable.ic_tv_app))
                .setIntent(new Intent(a, TvActivity.class).setAction(Intent.ACTION_MAIN))
                .build(), null);
    }
}
