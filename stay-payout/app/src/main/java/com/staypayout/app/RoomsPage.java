package com.staypayout.app;

import android.Manifest;
import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The Rooms tab: talk button, every room with its status, and editing by hand. */
final class RoomsPage {
    private final Activity a;
    private final SharedPreferences p;
    private final LinearLayout root;
    private String open; // id of the room whose details are showing
    private String removeArmed;
    private int bg, ink, mute, acc;

    RoomsPage(Activity a, SharedPreferences p, LinearLayout root) {
        this.a = a;
        this.p = p;
        this.root = root;
    }

    void render() {
        bg = Look.appBg(p);
        ink = Look.ink(bg);
        mute = Look.mute(bg);
        acc = Look.accentOn(Look.appAccent(p), bg);
        root.removeAllViews();

        TextView title = text("Rooms", ink, 20);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);
        root.addView(text("Tell me what's going on and I'll keep track, remind you, and show it on the widget.", mute, 13));

        boolean hasKey = !Brain.key(p).isEmpty();
        if (hasKey) {
            TextView talk = button("🎤  Tell me what's going on", true);
            root.addView(talk, lp(64, 14));
            talk.setOnClickListener(v -> a.startActivity(new Intent(a, RecordActivity.class)
                    .putExtra(RecordActivity.EXTRA_AUTO, true)));
            TextView type = button("Type an update instead", false);
            root.addView(type, lp(44, 8));
            type.setOnClickListener(v -> a.startActivity(new Intent(a, RecordActivity.class)));
        } else {
            keySetup();
        }

        if (!Notifier.allowed(a) && Build.VERSION.SDK_INT >= 33) {
            TextView notif = button("Turn on alerts (notifications)", false);
            root.addView(notif, lp(46, 10));
            notif.setOnClickListener(v -> a.requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7));
        }

        List<Rooms.Room> rooms = Rooms.sorted(p);
        TextView head = text(rooms.isEmpty() ? "No rooms yet" : rooms.size() + " rooms", mute, 13);
        head.setPadding(0, dp(20), 0, 0);
        root.addView(head);
        java.util.Set<String> off = new java.util.HashSet<>();
        for (Cal.Listing l : Cal.listings(p)) if (l.off) off.add(l.id);
        for (Rooms.Room r : rooms) {
            // Switched-off Airbnb listings stay hidden unless you've given them a status.
            if (r.listingId != null && off.contains(r.listingId)
                    && (r.status == null || r.status.isEmpty())) continue;
            root.addView(card(r, Rooms.urgent(p, r)));
            if (r.id.equals(open)) root.addView(details(r));
        }

        // Add a room by hand
        TextView addLabel = text("Add a room (or just say it)", mute, 13);
        addLabel.setPadding(0, dp(20), 0, dp(4));
        root.addView(addLabel);
        EditText name = field("", "e.g. 225R2 or Wanamaker room 3");
        root.addView(name);
        TextView add = button("Add room", false);
        root.addView(add, lp(44, 8));
        add.setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) return;
            List<Rooms.Room> all = Rooms.all(p);
            Rooms.Room r = Rooms.add(all, n);
            Rooms.log(r, "Added by hand");
            Rooms.save(p, all);
            open = r.id;
            changed();
        });

        // Settings
        TextView sl = text("Alert timing, colours, flashing, sounds and vibration for each kind of room are on the Widget tab, under Alerts.", mute, 13);
        sl.setPadding(0, dp(20), 0, dp(4));
        root.addView(sl);
        boolean calm = Rooms.showCalm(p);
        TextView calmT = button((calm ? "☑  " : "☐  ") + "Show long-term tenants on the widget", false);
        calmT.setGravity(Gravity.CENTER_VERTICAL);
        calmT.setPadding(dp(14), 0, 0, 0);
        root.addView(calmT, lp(46, 10));
        calmT.setOnClickListener(v -> { p.edit().putBoolean("roomShowCalm", !calm).apply(); changed(); });

        if (hasKey) {
            TextView k = text("Groq key saved · tap to change", mute, 12);
            k.setPadding(0, dp(16), 0, 0);
            k.setOnClickListener(v -> { Brain.setKey(p, ""); render(); });
            root.addView(k);
        }
    }

    // ---- Groq key ----

    private void keySetup() {
        TextView t = text("To talk to it, add a free Groq key (the same one your Voice Type app uses works).", ink, 14);
        t.setPadding(0, dp(14), 0, dp(6));
        root.addView(t);
        EditText key = field("", "Paste key (starts with gsk_)");
        root.addView(key);
        LinearLayout row = new LinearLayout(a);
        TextView save = button("Save key", true);
        TextView get = button("Get a free key", false);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        l1.topMargin = l2.topMargin = dp(8);
        l2.setMarginStart(dp(8));
        row.addView(save, l1);
        row.addView(get, l2);
        root.addView(row);
        save.setOnClickListener(v -> {
            String k = key.getText().toString().trim();
            if (k.length() < 20) { t.setText("That doesn't look like a Groq key. It starts with gsk_."); return; }
            Brain.setKey(p, k);
            render();
        });
        get.setOnClickListener(v -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys"))); }
            catch (RuntimeException ignored) { }
        });
    }

    // ---- One room ----

    private View card(Rooms.Room r, boolean urgent) {
        int color = colorOf(r.status);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(12);
        row.setPadding(pad, pad, pad, pad);
        boolean calm = Rooms.LONG_TERM.equals(r.status) && !urgent;
        row.setBackground(Ui.round(a, urgent ? (color & 0x33FFFFFF) : Look.chip(bg), 12,
                urgent ? color : (calm ? (color & 0x88FFFFFF) : 0)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        TextView tag = text(Rooms.tag(r.status), 0xFFFFFFFF, 11);
        tag.setTypeface(null, Typeface.BOLD);
        tag.setBackground(Ui.round(a, color, 6, 0));
        tag.setPadding(dp(6), dp(2), dp(6), dp(2));
        row.addView(tag);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMarginStart(dp(10));
        TextView n = text(r.name + (r.listingId != null ? "  · Airbnb" : ""), ink, 15);
        n.setTypeface(null, Typeface.BOLD);
        col.addView(n);
        col.addView(text(Rooms.summary(r), mute, 12));
        if (r.note != null && !r.note.isEmpty()) col.addView(text(r.note, ink, 13));
        row.addView(col, cl);

        TextView chev = text(r.id.equals(open) ? "▴" : "▾", mute, 18);
        chev.setPadding(dp(8), 0, 0, 0);
        row.addView(chev);
        row.setOnClickListener(v -> { open = r.id.equals(open) ? null : r.id; render(); });
        return row;
    }

    private View details(Rooms.Room r) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(Ui.round(a, Look.field(bg), 12, Look.line(bg)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        box.setLayoutParams(lp);

        // Status
        box.addView(text("Status", mute, 12));
        LinearLayout r1 = new LinearLayout(a), r2 = new LinearLayout(a);
        String[] order = {Rooms.WAITING, Rooms.VACANT, Rooms.SHOWING, Rooms.OCCUPIED, Rooms.LONG_TERM, Rooms.NONE};
        String[] names = {"Waiting", "Vacant", "Showing", "Occupied", "Long-term", "None"};
        for (int i = 0; i < order.length; i++) {
            final String s = order[i];
            boolean on = s.equals(r.status == null ? "" : r.status);
            TextView c = text(names[i], on ? 0xFFFFFFFF : ink, 13);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.round(a, on ? colorOf(s) : Look.chip(bg), 16, 0));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(36), 1f);
            cl.topMargin = dp(6);
            if (i % 3 != 0) cl.setMarginStart(dp(6));
            (i < 3 ? r1 : r2).addView(c, cl);
            c.setOnClickListener(v -> edit(r, x -> {
                x.status = s;
                if (Rooms.WAITING.equals(s)) x.remind = true;
                Rooms.log(x, "Status set to " + Rooms.label(s) + " by hand");
            }));
        }
        box.addView(r1);
        box.addView(r2);

        // Date
        TextView dl = text(Rooms.dateLabel(r.status), mute, 12);
        dl.setPadding(0, dp(12), 0, 0);
        box.addView(dl);
        LinearLayout dr = new LinearLayout(a);
        TextView pick = button(r.date == null ? "Pick a date" : Cal.day(r.date) + " · " + r.date, false);
        TextView clear = button("Clear", false);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, dp(42), 1f);
        LinearLayout.LayoutParams cl2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
        pl.topMargin = cl2.topMargin = dp(6);
        cl2.setMarginStart(dp(8));
        clear.setPadding(dp(16), 0, dp(16), 0);
        dr.addView(pick, pl);
        dr.addView(clear, cl2);
        box.addView(dr);
        pick.setOnClickListener(v -> {
            LocalDate d = r.date != null ? r.date : LocalDate.now();
            new DatePickerDialog(a, (dp, y, m, day) -> edit(r, x -> {
                x.date = LocalDate.of(y, m + 1, day);
                Rooms.log(x, Rooms.dateLabel(x.status) + " set to " + x.date + " by hand");
            }), d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show();
        });
        clear.setOnClickListener(v -> edit(r, x -> x.date = null));

        // Reminders
        if (Rooms.WAITING.equals(r.status)) {
            TextView rem = button((r.remind ? "☑  " : "☐  ") + "Still waiting · keep reminding me", false);
            rem.setGravity(Gravity.CENTER_VERTICAL);
            rem.setPadding(dp(14), 0, 0, 0);
            box.addView(rem, lp(44, 10));
            rem.setOnClickListener(v -> edit(r, x -> {
                x.remind = !x.remind;
                Rooms.log(x, x.remind ? "Reminders turned on" : "Reminders turned off");
            }));
        }

        // Note
        TextView nl = text("Note", mute, 12);
        nl.setPadding(0, dp(12), 0, 0);
        box.addView(nl);
        EditText note = field(r.note == null ? "" : r.note, "Short note");
        box.addView(note);
        TextView saveNote = button("Save note", false);
        box.addView(saveNote, lp(40, 6));
        saveNote.setOnClickListener(v -> edit(r, x -> {
            x.note = note.getText().toString().trim();
            Rooms.log(x, "Note: " + x.note);
        }));

        // History
        if (!r.history.isEmpty()) {
            TextView hl = text("History", mute, 12);
            hl.setPadding(0, dp(12), 0, dp(2));
            box.addView(hl);
            SimpleDateFormat f = new SimpleDateFormat("MMM d, h:mm a", Locale.US);
            for (int i = r.history.size() - 1, shown = 0; i >= 0 && shown < 10; i--, shown++) {
                Rooms.Entry e = r.history.get(i);
                TextView t = text(f.format(new Date(e.at)) + " · " + e.text, ink, 13);
                t.setPadding(0, dp(3), 0, 0);
                box.addView(t);
            }
        }

        // Remove (rooms you added; Airbnb rooms go when their calendar is removed)
        if (r.listingId == null) {
            boolean armed = r.id.equals(removeArmed);
            TextView rm = text(armed ? "Tap again to remove this room" : "Remove room", 0xFFE11D48, 13);
            rm.setPadding(0, dp(14), 0, 0);
            box.addView(rm);
            rm.setOnClickListener(v -> {
                if (!r.id.equals(removeArmed)) { removeArmed = r.id; render(); return; }
                List<Rooms.Room> all = Rooms.all(p);
                all.removeIf(x -> x.id.equals(r.id));
                Rooms.save(p, all);
                removeArmed = null;
                open = null;
                changed();
            });
        }
        return box;
    }

    private interface Change { void apply(Rooms.Room r); }

    /** Load fresh, change one room, save, redraw everything. */
    private void edit(Rooms.Room r, Change c) {
        List<Rooms.Room> all = Rooms.all(p);
        Rooms.Room x = Rooms.find(all, r.id);
        if (x == null) return;
        c.apply(x);
        x.updated = System.currentTimeMillis();
        Rooms.save(p, all);
        changed();
    }

    private void changed() {
        render();
        PayoutWidget.updateAll(a);
        Notifier.check(a, false);
    }

    /** The colour you chose for this status on the Widget tab's Alerts. */
    private int colorOf(String status) {
        return status == null || status.isEmpty() ? Rooms.color("") : Alerts.color(p, status);
    }

    // ---- View helpers ----

    private int dp(float v) { return Ui.dp(a, v); }

    private TextView text(String s, int color, float sp) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        return t;
    }

    private TextView button(String s, boolean primary) {
        TextView t = text(s, primary ? Look.onAccent(acc) : ink, primary ? 17 : 14);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(null, Typeface.BOLD);
        t.setBackground(Ui.round(a, primary ? acc : Look.chip(bg), 24, 0));
        return t;
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(a);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine();
        e.setTextColor(ink);
        e.setHintTextColor(mute);
        e.setBackground(Ui.round(a, Look.field(bg), 12, Look.line(bg)));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private LinearLayout.LayoutParams lp(int heightDp, int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp));
        l.topMargin = dp(topDp);
        return l;
    }
}
