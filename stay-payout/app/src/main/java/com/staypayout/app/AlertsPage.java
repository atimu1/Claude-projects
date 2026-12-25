package com.staypayout.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Settings for each kind of alert: widget colour and flashing, when to highlight, and the
 * notification days, sound, vibration and pop-up. Lives on the Widget tab.
 */
final class AlertsPage {
    private static final int REQ = 4100;

    private final Activity a;
    private final SharedPreferences p;
    private final LinearLayout root;
    private final Runnable onChange;
    private String open;
    private int bg, ink, mute, acc;

    AlertsPage(Activity a, SharedPreferences p, LinearLayout root, Runnable onChange) {
        this.a = a;
        this.p = p;
        this.root = root;
        this.onChange = onChange;
    }

    void render() {
        bg = Look.appBg(p);
        ink = Look.ink(bg);
        mute = Look.mute(bg);
        acc = Look.accentOn(Look.appAccent(p), bg);
        root.removeAllViews();
        TextView t = text("Alerts", ink, 20);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(20), 0, 0);
        root.addView(t);
        root.addView(text("Colour, flashing, notification days, sound and vibration for each kind of alert. Tap one to change it.", mute, 13));
        for (String k : Alerts.KINDS) {
            root.addView(header(k));
            if (k.equals(open)) root.addView(details(k));
        }
    }

    private View header(String k) {
        int color = Alerts.color(p, k);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(12);
        row.setPadding(pad, pad, pad, pad);
        row.setBackground(Ui.round(a, Look.chip(bg), 12, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        View dot = new View(a);
        dot.setBackground(Ui.round(a, color, 9, 0));
        row.addView(dot, new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMarginStart(dp(12));
        TextView n = text(Alerts.title(k), ink, 15);
        n.setTypeface(null, Typeface.BOLD);
        col.addView(n);
        String sub = Alerts.EFFECT_NAMES[Alerts.effect(p, k)]
                + (Alerts.within(p, k) < 0 ? " · always" : " · within " + Alerts.within(p, k) + " days")
                + (Alerts.notify(p, k) ? " · notify " + Alerts.daysText(p, k) + " days before · "
                + (Alerts.sound(p, k).isEmpty() ? "silent" : Alerts.soundName(p, k)) : " · no notifications");
        col.addView(text(sub, mute, 12));
        row.addView(col, cl);
        row.addView(text(k.equals(open) ? "▴" : "▾", mute, 18));
        row.setOnClickListener(v -> { open = k.equals(open) ? null : k; render(); });
        return row;
    }

    private View details(String k) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(Ui.round(a, Look.field(bg), 12, Look.line(bg)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        box.setLayoutParams(lp);

        // --- Widget look ---
        box.addView(section("On the widget"));
        box.addView(label("Colour"));
        SeekBar color = ColorSlider.make(a, Alerts.color(p, k),
                c -> Alerts.put(p, k, "color", c), this::changed);
        box.addView(color, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));

        box.addView(label("Effect when it needs you"));
        int eff = Alerts.effect(p, k);
        box.addView(chips(Alerts.EFFECT_NAMES, eff, i -> { Alerts.put(p, k, "effect", i); changed(); }));

        box.addView(label("Highlight"));
        int within = Alerts.within(p, k);
        box.addView(chips(new String[]{"Always", "Near " + Alerts.dateWord(k)}, within < 0 ? 0 : 1, i -> {
            Alerts.put(p, k, "within", i == 0 ? -1 : 3);
            changed();
        }));
        if (within >= 0) {
            box.addView(label("Start highlighting this many days before"));
            EditText w = field(String.valueOf(within), InputType.TYPE_CLASS_NUMBER);
            box.addView(w);
            w.setOnFocusChangeListener((v, has) -> {
                if (has) return;
                int d = (int) Calc.parse(w.getText().toString(), within);
                Alerts.put(p, k, "within", Math.max(0, Math.min(365, d)));
                changed();
            });
        }

        // --- Notifications ---
        box.addView(section("Notifications"));
        boolean notify = Alerts.notify(p, k);
        box.addView(toggle("Send notifications", notify, on -> { Alerts.put(p, k, "notify", on); changed(); }));
        if (notify) {
            box.addView(label("Days before " + Alerts.dateWord(k) + " (0 = on the day). Separate with commas."));
            EditText days = field(Alerts.daysText(p, k), InputType.TYPE_CLASS_TEXT);
            box.addView(days);
            days.setOnFocusChangeListener((v, has) -> {
                if (has) return;
                Alerts.put(p, k, "days", days.getText().toString().trim());
                changed();
            });
            if (Rooms.WAITING.equals(k)) {
                box.addView(toggle("Every day while overdue", Alerts.overdueDaily(p, k),
                        on -> { Alerts.put(p, k, "overdue", on); changed(); }));
            }
            box.addView(label("Sound"));
            TextView sound = button(Alerts.sound(p, k).isEmpty() ? "Silent" : Alerts.soundName(p, k), false);
            box.addView(sound, lp(44, 4));
            sound.setOnClickListener(v -> pickSound(k));

            box.addView(label("Vibration"));
            box.addView(chips(Alerts.VIBE_NAMES, Alerts.vibe(p, k), i -> { Alerts.put(p, k, "vibe", i); changed(); }));

            box.addView(toggle("Pop up on screen", Alerts.popup(p, k), on -> { Alerts.put(p, k, "popup", on); changed(); }));

            TextView test = button("Test this alert", true);
            box.addView(test, lp(44, 12));
            test.setOnClickListener(v -> {
                if (!Notifier.allowed(a)) {
                    test.setText("Turn on alerts on the Rooms tab first");
                    return;
                }
                Notifier.test(a, k);
            });
        }

        TextView reset = text("Reset this alert to default", mute, 13);
        reset.setPadding(0, dp(14), 0, 0);
        box.addView(reset);
        reset.setOnClickListener(v -> { Alerts.reset(p, k); changed(); });
        return box;
    }

    // ---- Sound picker ----

    private void pickSound(String k) {
        String cur = Alerts.sound(p, k);
        Uri existing = cur.isEmpty() ? null
                : Alerts.SOUND_DEFAULT.equals(cur) ? Settings.System.DEFAULT_NOTIFICATION_URI : Uri.parse(cur);
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Sound for " + Alerts.title(k))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing);
        int idx = java.util.Arrays.asList(Alerts.KINDS).indexOf(k);
        try {
            a.startActivityForResult(i, REQ + idx);
        } catch (RuntimeException e) {
            // no sound picker on this phone
        }
    }

    /** From MainActivity.onActivityResult. True if it was ours. */
    @SuppressWarnings("deprecation")
    boolean onResult(int req, int res, Intent data) {
        int idx = req - REQ;
        if (idx < 0 || idx >= Alerts.KINDS.length) return false;
        if (res != Activity.RESULT_OK || data == null) return true;
        String k = Alerts.KINDS[idx];
        Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if (u == null) {
            Alerts.put(p, k, "sound", "");
            Alerts.put(p, k, "soundName", "Silent");
        } else if (u.equals(Settings.System.DEFAULT_NOTIFICATION_URI)) {
            Alerts.put(p, k, "sound", Alerts.SOUND_DEFAULT);
            Alerts.put(p, k, "soundName", "Default sound");
        } else {
            String name = "Custom sound";
            try {
                Ringtone r = RingtoneManager.getRingtone(a, u);
                if (r != null) name = r.getTitle(a);
            } catch (RuntimeException ignored) {
                // keep the generic name
            }
            Alerts.put(p, k, "sound", u.toString());
            Alerts.put(p, k, "soundName", name);
        }
        changed();
        return true;
    }

    private void changed() {
        render();
        PayoutWidget.updateAll(a);
        if (onChange != null) onChange.run();
    }

    // ---- View helpers ----

    private interface Pick { void pick(int i); }
    private interface Toggle { void set(boolean on); }

    private View chips(String[] names, int selected, Pick pick) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < names.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(a);
                wrap.addView(row);
            }
            final int idx = i;
            boolean on = i == selected;
            TextView c = text(names[i], on ? Look.onAccent(acc) : ink, 13);
            c.setGravity(Gravity.CENTER);
            c.setMaxLines(1);
            c.setBackground(Ui.round(a, on ? acc : Look.chip(bg), 16, 0));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(36), 1f);
            cl.topMargin = dp(6);
            if (i % 3 != 0) cl.setMarginStart(dp(6));
            row.addView(c, cl);
            c.setOnClickListener(v -> pick.pick(idx));
        }
        // keep the last row's chips the same width as the others
        int rest = names.length % 3;
        for (int i = rest; i > 0 && i < 3; i++) {
            View pad = new View(a);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(36), 1f);
            cl.setMarginStart(dp(6));
            row.addView(pad, cl);
        }
        return wrap;
    }

    private View toggle(String label, boolean on, Toggle t) {
        TextView v = button((on ? "☑  " : "☐  ") + label, false);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(14), 0, 0, 0);
        v.setLayoutParams(lp(44, 10));
        v.setOnClickListener(x -> t.set(!on));
        return v;
    }

    private TextView section(String s) {
        TextView t = text(s, ink, 15);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(14), 0, 0);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, mute, 12);
        t.setPadding(0, dp(10), 0, dp(2));
        return t;
    }

    private int dp(float v) { return Ui.dp(a, v); }

    private TextView text(String s, int color, float sp) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        return t;
    }

    private TextView button(String s, boolean primary) {
        TextView t = text(s, primary ? Look.onAccent(acc) : ink, 14);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(null, Typeface.BOLD);
        t.setBackground(Ui.round(a, primary ? acc : Look.chip(bg), 22, 0));
        return t;
    }

    private EditText field(String value, int type) {
        EditText e = new EditText(a);
        e.setText(value);
        e.setInputType(type);
        e.setSingleLine();
        e.setTextColor(ink);
        e.setBackground(Ui.round(a, Look.chip(bg), 10, Look.line(bg)));
        e.setPadding(dp(12), dp(8), dp(12), dp(8));
        return e;
    }

    private LinearLayout.LayoutParams lp(int heightDp, int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp));
        l.topMargin = dp(topDp);
        return l;
    }
}
