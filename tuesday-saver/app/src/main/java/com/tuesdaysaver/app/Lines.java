package com.tuesdaysaver.app;

import android.content.Context;
import android.text.format.DateUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The rows the app and the widget both show. */
final class Lines {
    static final class Line {
        final boolean head;
        final String mark, name, note, link;
        final boolean strong;
        Line(boolean head, String mark, String name, String note, String link, boolean strong) {
            this.head = head; this.mark = mark; this.name = name; this.note = note; this.link = link; this.strong = strong;
        }
    }

    private Lines() { }

    static String day(LocalDate d) { return d.format(DateTimeFormatter.ofPattern("MMM d", Locale.US)); }

    static Line perk(Perk k) {
        String what = k.detail;
        if (!k.ends.isEmpty()) what += (what.isEmpty() ? "" : " · ") + k.ends;
        String tail = Perk.UNSURE.equals(k.state) ? "Tapped Save, but couldn't confirm. Check My Stuff."
                : Perk.YOU.equals(k.state) ? "No Save button. Use it yourself in T-Life."
                : Perk.DRAWING.equals(k.state) ? "Prize drawing. Enter it yourself." : "";
        boolean saved = Perk.SAVED.equals(k.state);
        return new Line(false, saved ? "✓" : Perk.DRAWING.equals(k.state) ? "★" : Perk.YOU.equals(k.state) ? "→" : "?", k.name,
                tail.isEmpty() ? what : what.isEmpty() ? tail : tail + " " + what, "", saved);
    }

    static List<Line> all(Context c) {
        Store s = new Store(c);
        LocalDate t = Store.week();
        List<Line> out = new ArrayList<>();
        List<Perk> l = s.perks(t);
        int n = Store.count(l, Perk.SAVED);
        out.add(new Line(true, "", "This week, " + day(t), n == 0 ? "" : n + " saved", "", true));
        for (String st : new String[]{Perk.SAVED, Perk.UNSURE, Perk.YOU, Perk.DRAWING}) for (Perk k : l) if (st.equals(k.state)) out.add(perk(k));
        if (l.isEmpty()) out.add(new Line(false, "·", Rules.open(System.currentTimeMillis()) ? "Nothing saved yet" : "Nothing was saved this week", "", "", false));

        out.add(new Line(true, "", "Next week, " + day(t.plusWeeks(1)), "", "", true));
        for (Perk k : s.soon()) out.add(new Line(false, "◷", k.name, "Shown in T-Life" + (k.detail.isEmpty() ? "" : " · " + k.detail), "", true));
        for (Perk k : s.news()) out.add(new Line(false, "◷", k.name, "TmoNews, " + k.ends + " · not official", k.detail, true));
        if (s.soon().isEmpty() && s.news().isEmpty()) out.add(new Line(false, "·", "No early word yet", "T-Mobile usually shows new perks on the day", "", false));
        out.add(new Line(false, "↻", "The usual ones", "Shell gas discount, monthly 7-Eleven drink, monthly $5 movie ticket", "", false));
        return out;
    }

    static String status(Context c) {
        if (Saver.busy()) return "Saving perks now…";
        Store s = new Store(c);
        if (Saver.on == null) return "Off. Tap to turn it on.";
        if (!s.problem().isEmpty() && !s.done(Store.week()) && System.currentTimeMillis() - s.ran() < 2 * 86400000L) return s.problem();
        if (s.done(Store.week())) return "Done " + DateUtils.getRelativeTimeSpanString(s.ran(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        if (!s.auto()) return "Runs only when you tap";
        if (Rules.late(System.currentTimeMillis(), s.hour())) return "Runs next time you unlock";
        return "Next run: " + DateUtils.formatDateTime(c, Rules.nextStart(System.currentTimeMillis(), s.hour()),
                DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL);
    }
}
