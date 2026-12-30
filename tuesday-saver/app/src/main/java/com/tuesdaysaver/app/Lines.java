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

    /** "Last day", "2 days left"; empty when the perk's page gave no date. */
    static String left(Perk k) {
        if (k.by.isEmpty()) return "";
        long d = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(Rules.NY), LocalDate.parse(k.by));
        return d < 0 ? "Over" : d == 0 ? "Last day" : d == 1 ? "1 day left" : d > 30 ? "to " + day(LocalDate.parse(k.by)) : d + " days left";
    }

    /** Anything still for you to do. */
    static String todo(Perk k) {
        if (Perk.CHOOSE.equals(k.more)) return "Waiting for your pick in Choices";
        if (k.kind() == Perk.GAS) {
            if (Perk.LOADED.equals(k.more)) return "In your Shell app";
            if (Perk.RETRY.equals(k.more)) return "Didn't go through. Redeem it yourself in T-Life";
        }
        return Perk.UNSURE.equals(k.state) ? "Tapped Save, but couldn't confirm. Check My Stuff"
                : Perk.YOU.equals(k.state) ? Perk.READY.equals(k.more) ? "Ready to redeem in T-Life" : "Couldn't find a Save button. Check T-Life"
                : Perk.DRAWING.equals(k.state) ? "Prize drawing. Enter it yourself" : "";
    }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) if (!s.isEmpty()) b.append(b.length() > 0 ? " · " : "").append(s);
        return b.toString();
    }

    static Line perk(Perk k) {
        boolean saved = Perk.SAVED.equals(k.state);
        String until = k.by.isEmpty() ? k.ends : "Use by " + LocalDate.parse(k.by).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US));
        return new Line(false, saved ? "✓" : Perk.DRAWING.equals(k.state) ? "★" : Perk.YOU.equals(k.state) ? "→" : "?", k.title(),
                join(k.what(), todo(k), until), "", saved);
    }

    static List<Line> all(Context c) {
        Store s = new Store(c);
        LocalDate t = Store.week();
        List<Line> out = new ArrayList<>();
        List<Perk> l = Store.sort(s.perks(t));
        l.removeIf(k -> Perk.PASSED.equals(k.state));
        int n = Store.count(l, Perk.SAVED);
        out.add(new Line(true, "", "This week, " + day(t), n == 0 ? "" : n + " saved", "", true));
        for (Perk k : l) if (!Perk.DRAWING.equals(k.state)) out.add(perk(k));
        for (Perk k : l) if (Perk.DRAWING.equals(k.state)) out.add(perk(k));
        if (l.isEmpty()) out.add(new Line(false, "·", "Nothing saved yet", "", "", false));

        out.add(new Line(true, "", "Next week, " + day(t.plusWeeks(1)), "", "", true));
        for (Perk k : s.next()) out.add(new Line(false, "◷", k.title(), k.what(), "", true));
        for (Perk k : s.soon()) out.add(new Line(false, "◷", k.name, "Shown in T-Life", "", true));
        for (Perk k : s.news()) out.add(new Line(false, "◷", k.name, "TmoNews, " + k.ends, k.detail, true));
        boolean none = s.next().isEmpty() && s.soon().isEmpty() && s.news().isEmpty();
        out.add(new Line(false, "·", none ? "Not out yet" : "Early word, so it can change",
                none ? "Lineups often leak a few days before Tuesday" : s.next().isEmpty() ? "" : "Lineup from " + s.nextFrom(), "", false));
        return out;
    }

    static final class Tile {
        static final int HEAD = 0, BIG = 1, SMALL = 2;
        final int size;
        final String name, note, tag;
        final boolean hot;
        Tile(int size, String name, String note, String tag, boolean hot) { this.size = size; this.name = name; this.note = note; this.tag = tag; this.hot = hot; }
    }

    /** The widget: food, gas and 7-Eleven large, everything else small, then next week in the same order. */
    static List<Tile> tiles(Context c) {
        Store s = new Store(c);
        List<Tile> out = new ArrayList<>();
        List<Perk> l = s.live();
        out.add(new Tile(Tile.HEAD, "Ready to use", "", "", false));
        for (Perk k : l) {
            String left = left(k);
            boolean hot = left.equals("Last day") || left.equals("1 day left");
            if (k.kind() == Perk.OTHER) out.add(new Tile(Tile.SMALL, join(k.title(), k.what(), todo(k), k.far ? "spare phone" : ""), "", left, hot));
            else out.add(new Tile(Tile.BIG, k.title(), join(k.what(), todo(k), k.far ? "Spare phone" : ""), left, hot));
        }
        if (l.isEmpty()) out.add(new Tile(Tile.SMALL, "Nothing saved yet", "", "", false));
        out.add(new Tile(Tile.HEAD, "Next Tuesday, " + day(Store.week().plusWeeks(1)), "", "", false));
        List<Perk> next = s.next(), soon = s.soon(), news = s.news();
        for (Perk k : next) {
            if (k.kind() == Perk.OTHER) out.add(new Tile(Tile.SMALL, join(k.title(), k.what()), "", "", false));
            else out.add(new Tile(Tile.BIG, k.title(), k.what(), "", false));
        }
        for (Perk k : soon) out.add(new Tile(Tile.SMALL, k.name, "", "", false));
        for (Perk k : news) out.add(new Tile(Tile.SMALL, "TmoNews: " + k.name, "", "", false));
        if (next.isEmpty() && soon.isEmpty() && news.isEmpty()) out.add(new Tile(Tile.SMALL, "Not out yet", "", "", false));
        return out;
    }

    static String status(Context c) {
        if (Saver.busy()) return "Saving perks now…";
        Store s = new Store(c);
        for (Choice k : s.choices()) if (k.waiting) return "Needs your pick: " + String.join(" or ", k.options);
        if (Saver.on == null && !s.spareCode().isEmpty()) {
            long ran = s.spare().optLong("ran");
            String alert = s.spare().optString("alert");
            if (s.spareSeen() < System.currentTimeMillis() - 86400000L) return "Can't reach the spare phone";
            return !alert.isEmpty() ? "Spare phone: " + alert : ran == 0 ? "Spare phone: hasn't run yet"
                    : "Spare phone ran " + DateUtils.getRelativeTimeSpanString(ran, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        }
        if (Saver.on == null) return "Off. Tap to turn it on.";
        if (!s.problem().isEmpty() && !s.done(Store.week()) && System.currentTimeMillis() - s.ran() < 2 * 86400000L) return s.problem();
        if (s.done(Store.week()) && !s.alert().isEmpty()) return s.alert();
        if (s.done(Store.week())) return "Done " + DateUtils.getRelativeTimeSpanString(s.ran(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        if (!s.auto()) return "Runs only when you tap";
        if (Rules.late(System.currentTimeMillis(), s.hour())) return "Runs next time you unlock";
        return "Next run: " + DateUtils.formatDateTime(c, Rules.nextStart(System.currentTimeMillis(), s.hour()),
                DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL);
    }
}
