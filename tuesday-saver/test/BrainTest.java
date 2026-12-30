package com.tuesdaysaver.app;

import java.time.*;
import java.util.*;

/** Runs the tapping logic against pretend versions of T-Life. Run: test/run.sh */
public class BrainTest {
    static final LocalDate WEEK = LocalDate.of(2026, 12, 29);
    static int bad, left = 3;
    static Brain.Known known(int left) { Brain.Known k = new Brain.Known(); k.shellLeft = left; k.choices.addAll(rules); return k; }
    static List<Choice> rules = new ArrayList<>();
    static void ok(boolean b, String what) { System.out.println((b ? "ok   " : "FAIL ") + what); if (!b) bad++; }

    static Item it(String text, boolean click, int l, int t, int r, int b) {
        Item i = new Item(); i.text = text; i.click = click; i.l = l; i.t = t; i.r = r; i.b = b; return i;
    }

    /** style: 0 Save on the list; 1 cards that open a page; 2 cards that open a sheet; 3 sideways row of cards that open. */
    static class Fake implements Brain.Phone {
        final int style; final String[][] perks; final Set<Integer> saved = new TreeSet<>();
        String tab = "home"; int open = -1, off, side; boolean front, popup = true, signedOut, stop, underBenefits, dead, vanish; long t;
        final List<String> taps = new ArrayList<>(); int count;
        Fake(int style, String[][] perks) { this.style = style; this.perks = perks; }
        public boolean open() { front = true; t += 500; return true; }
        public void sleep(long ms) { t += ms; }
        public long now() { return t; }
        public boolean stopped() { return stop; }
        public void say(String s) { }
        public Item shell() { return null; }
        public boolean openShell() { return false; }
        public void shellTried() { }
        public void shot(String w) { }
        public String lastChoice() { return ""; }
        public void back() { if (popup) popup = false; else if (!front) front = true; else if (open >= 0) open = -1; else front = false; }
        public void scroll(Item i, boolean sideways, boolean forward) {
            if (open >= 0) return;
            if (!forward) { if (sideways) side = Math.max(0, side - 1); else off = Math.max(0, off - 3); return; }
            if (sideways) { if (side < perks.length - 2) side++; }
            else if (style != 3 && off + 4 < perks.length) off = Math.min(off + 3, perks.length - 4);
        }
        public void drag(int a, int b) { scroll(null, false, a > b); }
        void page(Item root) {
            String[] k = perks[open];
            Item pg = it("", false, 0, 300, 1000, 1900);
            pg.add(it(k[0], false, 0, 400, 1000, 460)).add(it("All about " + k[1], false, 0, 500, 1000, 600))
              .add(it("Redeem by Jan 5, 2027", false, 0, 620, 1000, 660)).add(it("See full terms", true, 0, 700, 400, 740));
            pg.add(it(k[2].equals("save") ? (saved.contains(open) ? "Redeem" : "Save") : k[2], true, 100, 1700, 900, 1800));
            if (k[2].equals("save") && saved.contains(open)) pg.add(it("Saved to My Stuff", false, 0, 1600, 900, 1650));
            root.add(pg);
        }
        public Item screen() {
            if (!front) return null;
            Item root = it("", false, 0, 0, 1000, 2000);
            count++;
            if (signedOut) return root.add(it("Welcome to T-Life", false, 0, 100, 900, 200)).add(it("Log in", true, 0, 900, 900, 1000));
            if (popup) return root.add(it("Turn on notifications?", false, 0, 800, 900, 900)).add(it("Not now", true, 100, 1000, 400, 1100)).add(it("Turn on", true, 500, 1000, 900, 1100));
            boolean list = tab.equals("tuesdays") && !(open >= 0 && style != 2);
            if (tab.equals("home")) root.add(it("Hi, Someone", false, 0, 100, 900, 160)).add(it("Shop the newest phones today", true, 0, 300, 1000, 700));
            if (tab.equals("benefits")) { root.add(it("Your benefits are here", false, 0, 100, 900, 160)); }
            if (list) {
                root.add(it("Ends in 09:" + (10 + count % 50) + ":11", false, 0, 60, 900, 100));
                Item sc = it("", false, 0, 200, 1000, 1800); sc.scroll = style != 3;
                Item box = sc;
                if (style == 3) { box = it("", false, 0, 300, 1000, 800); box.scroll = true; sc.add(box); sc.add(it("More for members", false, 0, 900, 900, 950)); }
                int from = style == 3 ? side : off, n = style == 3 ? 2 : 4;
                for (int j = from; j < Math.min(perks.length, from + n); j++) {
                    int y = style == 3 ? 320 : 210 + (j - from) * 390, x = style == 3 ? (j - from) * 500 : 0, w = style == 3 ? 480 : 1000;
                    Item c = it("", style != 0, x, y, x + w, y + 380);
                    c.add(it(perks[j][0], false, x, y, x + w, y + 50)).add(it(perks[j][1], false, x, y + 60, x + w, y + 120));
                    if (style == 0) c.add(it(perks[j][2].equals("save") ? (saved.contains(j) ? "Saved" : "SAVE") : perks[j][2], true, x + 100, y + 250, x + 400, y + 330));
                    box.add(c);
                }
                if (style != 3 && off + 4 >= perks.length) sc.add(it("Coming next Tuesday: free Test Donut from Dunkin", false, 0, 1770, 900, 1795));
                root.add(sc);
            }
            if (tab.equals("tuesdays") && open >= 0) page(root);
            Item nav = it("", false, 0, 1900, 1000, 2000);
            nav.add(it("Home", true, 0, 1900, 200, 2000)).add(it("Shop", true, 200, 1900, 400, 2000)).add(it("Benefits", true, 600, 1900, 800, 2000));
            if (!underBenefits) nav.add(it("Tuesdays", true, 400, 1900, 600, 2000));
            else if (tab.equals("benefits")) root.add(it("T-Mobile Tuesdays", true, 0, 400, 900, 600));
            return root.add(nav);
        }
        public boolean tap(Item i) {
            String n = Rules.norm(i.text); taps.add(n); t += 100;
            if (popup) { if (n.equals("not now")) popup = false; return true; }
            if (n.equals("tuesdays") || n.equals("t-mobile tuesdays")) { tab = "tuesdays"; return true; }
            if (n.equals("benefits") || n.equals("home")) { tab = n; return true; }
            if (n.equals("save") && dead) return true;
            if (n.equals("save") && open >= 0) { saved.add(open); return true; }
            if (n.equals("save")) { saved.add(find(i.parent.kids.get(0).text, i.parent.kids.get(1).text)); return true; }
            if (n.equals("redeem") && open >= 0 && perks[open][0].equals("Shell")) return true;
            if (n.equals("redeem") || n.startsWith("enter")) throw new AssertionError("pressed " + n);
            if (!i.kids.isEmpty() && tab.equals("tuesdays") && open < 0) { open = find(i.kids.get(0).text, i.kids.get(1).text); if (vanish && open == 1) { front = false; open = -1; vanish = false; } }
            return true;
        }
        int find(String a, String b) { for (int j = 0; j < perks.length; j++) if (perks[j][0].equals(a) && perks[j][1].equals(b)) return j; throw new AssertionError(a); }
    }

    static final String[][] P = {{"KFC", "Free 2-piece chicken combo with $1 purchase", "save"}, {"7-Eleven", "Free large Slurpee or Big Gulp", "save"},
            {"7-Eleven", "Free Hostess snack", "save"}, {"NOBULL", "Save 40% sitewide", "save"}, {"Win a trip", "Enter for a chance to win $10,000", "Enter now"},
            {"Shell", "$0.20 off per gallon", "save"}, {"Atom", "$5 movie ticket", "save"}, {"BJ's", "$10 one-year membership", "Redeem"}};

    /** The Benefits page as a real run reported it: 1060x2376, one long list, buttons on top that jump to sections. */
    static boolean extra, onlySpeedway;
    static class Real implements Brain.Phone {
        String size = "";
        static final int H = 2376, TOP = 330, BAR = 2136;
        final List<String[]> rows = new ArrayList<>(); final List<Integer> ys = new ArrayList<>();
        final Set<String> saved = new TreeSet<>(), opened = new TreeSet<>(); int off, len, open = -1; long t, loaded; boolean front;
        boolean ask, choosing; int inShell = -1, tries, failFirst = 1, redeemed; boolean speedwayPicked;
        void row(String text, String kind, int h) { rows.add(new String[]{text, kind, "" + h}); ys.add(len); len += h + 40; }
        Real() {
            len = 380;
            row("", "banner", 1300); row("Your Perks", "head", 60);
            for (String s : new String[]{"Fandango Stream, Rent a movie on us, 'Tis the season to stream.", "IHop, 3 free PanCoins®, Sweeten up your holiday.", "Popeyes, Free Chicken Wrap, With $2 purchase.",
                    "Speedway, Free snack, Grab one.", "Snack time, On us, Grab one.", "NOBULL, Save 40% sitewide, Train hard.", "BJ's, $10 membership, Stock up.", "Last call for bonus savings, Fill up, Every Tuesday.", "Atom, $5 movie ticket, Any movie."})
                row(s + ", Tap for terms.", "save", 500);
            if (extra) { row("Jamba, Free smoothie, Yum., Tap for terms.", "save", 500); row("Smoothie King, Free smoothie, Yum., Tap for terms.", "save", 500); row("FreePrints, Free poster, Hang it., Tap for terms.", "save", 500); }
            if (onlySpeedway) { rows.removeIf(x -> x[0].startsWith("Snack time")); ys.clear(); len = 380; for (String[] x : rows) { ys.add(len); len += Integer.parseInt(x[2]) + 40; } }
            row("Win big, Enter for a chance to win $5,000, Good luck., Tap for terms.", "draw", 500);
            row("Travel", "head", 90); row("Hotels, Up to 40% off, Book it., Tap for terms.", "other", 700);
            row("Dining", "head", 90); row("Check out restaurants near you, Tap for a map of 20,000+ participating restaurants.", "other", 900);
            row("Entertainment", "head", 90); row("Catch Netflix on us, New movies and shows now streaming.", "other", 900);
        }
        public boolean open() { front = true; inShell = -1; home = applied = false; return true; }
        public void sleep(long ms) { t += ms; }
        public long now() { return t; }
        public boolean stopped() { return false; }
        public void say(String s) { }
        final List<String> shots = new ArrayList<>(); boolean applied, home, silent, signIn, neverOpens; int shows = 20;
        public void shot(String w) { shots.add(w); t += 500; }
        public String lastChoice() { return "pic.jpg"; }
        public void shellTried() { }
        public boolean openShell() { inShell = 1; home = true; loaded = t; return true; }
        /** Slow to load; the code is filled in; nothing happens until Apply is tapped. */
        public Item shell() {
            if (inShell < 0) return null;
            Item root = it("", false, 0, 0, 1060, H);
            if (t - loaded < (applied && !home ? 9000 : 20000)) return root.add(it("Loading", false, 0, 300, 900, 360));
            if (signIn) { Item pw = it("", false, 0, 500, 900, 560); pw.password = pw.edit = true; return root.add(it("Welcome back", false, 0, 300, 900, 360)).add(pw); }
            if (home) return root.add(it("Regular $2.999", false, 0, 100, 500, 160)).add(it("$0." + (shows < 10 ? "0" : "") + shows, false, 0, 200, 300, 260)).add(it("off per gallon", false, 300, 200, 600, 260));
            if (!applied) { Item box = it("", false, 48, 500, 1012, 575); box.edit = true;
                return root.add(it("Rewards Code", false, 48, 290, 470, 350)).add(it("Rewards code", false, 48, 440, 230, 480)).add(box).add(it("Apply Rewards code", true, 48, 690, 1012, 832)); }
            if (silent) return root.add(it("Rewards Code", false, 48, 290, 470, 350)).add(it("Thanks for being a member", false, 48, 400, 470, 450));
            return root.add(it(tries <= failFirst ? "You save 0.05 per gallon" : "You save 0.20 per gallon", false, 0, 300, 900, 360));
        }
        public void back() { if (inShell >= 0) inShell = -1; else if (choosing) choosing = false; else if (open >= 0) open = -1; else front = false; }
        void to(int y) { off = Math.max(0, Math.min(len - BAR, y)); }
        public void scroll(Item i, boolean side, boolean fwd) { to(off + (fwd ? H : -H)); }
        public void drag(int a, int b) { if (open < 0) to(off + a - b); }
        String name(int r) { if (rows.get(r)[0].startsWith("Snack time")) return "7-Eleven"; if (rows.get(r)[0].startsWith("Last call")) return "Shell"; return rows.get(r)[1].equals("banner") ? "Hero Donuts" : rows.get(r)[0].split(", ")[0]; }
        public Item screen() {
            if (!front || inShell >= 0) return null;
            Item root = it("", false, 0, 0, 1060, H);
            if (open >= 0) {
                String n = name(open); boolean s = saved.contains(n);
                Item sc = it("", false, 0, 285, 1060, 1968); sc.scroll = true;
                sc.add(it(n, false, 0, 285, 1060, 1671)).add(it(n.equals("Shell") ? "$0.20 off per gallon" : "The offer from " + n, false, 72, 1188, 988, 1275)).add(it("Terms", false, 72, 1470, 188, 1521))
                  .add(it("Save and redeem within T-Mobile Tuesdays by January 5, 2027, at 4:59am ET", false, 72, 1545, 988, 2012));
                root.add(sc).add(it("Save by Tues, Jan 5th, 4:59am ET", false, 317, 2053, 840, 2099));
                if (n.equals("FreePrints") && !s) {
                    root.add(it("Choose your size", false, 72, 1300, 900, 1360));
                    for (String z : new String[]{"8x10", "16x20"}) root.add(it("", true, 72, z.equals("8x10") ? 1400 : 1500, 988, z.equals("8x10") ? 1490 : 1590).add(it(z, false, 80, z.equals("8x10") ? 1400 : 1500, 500, z.equals("8x10") ? 1490 : 1590)));
                    if (!size.isEmpty()) root.add(it("Continue", true, 72, 2160, 988, 2304));
                } else if (t - loaded > 2500) root.add(it("", true, 72, 2160, 988, 2304).add(it(s ? "Redeem" : "Save to My Stuff", false, 72, 2160, 988, 2304)));
                if (choosing) root.add(it("Are you sure?", false, 72, 1880, 500, 1950)).add(it("Once you tap \"Select\" the other option will no longer be available.", false, 72, 1980, 988, 2090))
                    .add(it("Cancel", true, 72, 2160, 506, 2304)).add(it("Select", true, 554, 2160, 988, 2304));
                return root.add(it("", true, 40, 130, 150, 250).add(it("Back", false, 60, 153, 132, 225))).add(it("Share offer", true, 928, 153, 1000, 225));
            }
            Item sc = it("", false, 0, 0, 1060, H); sc.scroll = true;
            if (t > 6000) for (int r = 0; r < rows.size(); r++) {
                int y = ys.get(r) - off, h = Integer.parseInt(rows.get(r)[2]);
                if (y >= H || y + h <= 0) continue;
                boolean head = rows.get(r)[1].equals("head"); int a = Math.max(0, y), b = Math.min(H, y + h);
                if (head) sc.add(it(rows.get(r)[0], false, 72, a, 500, b));
                else { Item c = it("", true, 72, a, 988, b); c.add(it(rows.get(r)[0], false, 72, a, 988, b)); c.kids.get(0).node = r; c.node = r; sc.add(c); }
            }
            root.add(sc).add(it("Benefits", false, 72, 144, 278, 211)).add(it("My Stuff 1 item double tap to activate", true, 724, 105, 868, 249)).add(it("Search", true, 904, 105, 1020, 249));
            String[] chip = {"Tuesdays", "Travel", "Dining", "Entertainment"};
            for (int k = 0; k < 4; k++) root.add(it("", true, 72 + k * 220, 250, 280 + k * 220, 346).add(it(chip[k], false, 108 + k * 220, 278, 240 + k * 220, 317)));
            String[] nav = {"Home", "Benefits", "Services", "Shop", "Account", "Search with AI"};
            for (int k = 0; k < 6; k++) root.add(it(nav[k], true, 84 + k * 140, BAR, 224 + k * 140, 2304));
            return root;
        }
        public boolean tap(Item i) {
            String n = Rules.norm(String.join("", i.texts()));
            if (n.equals("tuesdays")) { off = 0; return true; }
            if (n.equals("benefits")) return true;
            if (n.equals("save to my stuff") && name(open).matches("7-Eleven|Speedway|Jamba|Smoothie King")) { choosing = true; return true; }
            if (n.equals("8x10") || n.equals("16x20")) { size = n; return true; }
            if (n.equals("continue")) { saved.add(name(open) + " " + size); saved.add(name(open)); return true; }
            if (n.equals("cancel")) { choosing = false; return true; }
            if (n.equals("select")) { choosing = false; saved.add(name(open)); return true; }
            if (n.equals("redeem")) { if (!name(open).equals("Shell")) throw new AssertionError("redeemed " + name(open)); if (neverOpens) { tries++; return true; } inShell = 1; tries++; loaded = t; return true; }
            if (n.equals("apply rewards code")) { applied = true; loaded = t; return true; }
            if (n.equals("save to my stuff")) { saved.add(name(open)); return true; }
            if (i.node == null) throw new AssertionError("tapped " + n);
            int r = (Integer) i.node; int y = ys.get(r) - off, e = y + Integer.parseInt(rows.get(r)[2]);
            if (y < 346 || e > BAR) throw new AssertionError("pressed while partly off screen: " + n + " " + y + "-" + e);
            opened.add(name(r)); if (rows.get(r)[1].equals("other")) throw new AssertionError("left Tuesdays: " + n);
            open = r; loaded = t; return true;
        }
    }

    static Brain go(Real f) { Brain b = new Brain(f, WEEK, known(left)); b.run(); return b; }

    static Brain go(Fake f) { Brain b = new Brain(f, WEEK, known(left)); b.run(); return b; }
    static int n(Brain b, String st) { int n = 0; for (Perk k : b.perks.values()) if (k.state.equals(st)) n++; return n; }

    public static void main(String[] a) {
        String[] names = {"Save on the list", "opens a page", "opens a sheet", "sideways row"};
        for (int style = 0; style < 4; style++) {
            Fake f = new Fake(style, P);
            Brain b = go(f);
            ok(b.problem.isEmpty() && f.saved.size() == 6 && n(b, Perk.SAVED) == 6, names[style] + ": all 6 saved, got " + f.saved + " " + n(b, Perk.SAVED) + " " + b.problem + " in " + f.t / 1000 + "s");
            ok(n(b, Perk.DRAWING) == 1, names[style] + ": drawing left alone");
            if (style > 0) ok(n(b, Perk.YOU) == 1, names[style] + ": Redeem-only perk listed, not pressed");
            if (style != 3) ok(b.soon.size() == 1 && b.soon.values().iterator().next().name.contains("Test Donut"), names[style] + ": upcoming noticed " + b.soon.keySet());
            Brain again = go(f);
            ok(again.problem.isEmpty() && n(again, Perk.SAVED) == (style == 0 ? 6 : n(again, Perk.SAVED)) && n(again, Perk.SAVED) == 6, names[style] + ": second run sees them as saved, got " + n(again, Perk.SAVED));
        }
        Fake f = new Fake(1, P); f.underBenefits = true; Brain b = go(f);
        ok(f.saved.size() == 6, "Tuesdays under Benefits " + b.problem);
        f = new Fake(1, P); f.vanish = true; b = go(f);
        ok(f.saved.size() >= 5 && b.problem.isEmpty(), "a perk that jumps to a browser: carries on " + f.saved + b.problem);
        f = new Fake(0, P); f.dead = true; b = go(f);
        ok(n(b, Perk.SAVED) == 0 && n(b, Perk.UNSURE) == 6, "Save that does nothing is never reported as saved " + n(b, Perk.UNSURE));
        f = new Fake(0, P); f.popup = false; f.signedOut = true; b = go(f);
        ok(b.problem.contains("signed out"), "signed out: " + b.problem);
        f = new Fake(0, P); f.stop = true; ok(go(f).problem.equals("Stopped"), "stop");
        f = new Fake(1, new String[0][]); ok(!go(f).problem.isEmpty(), "empty page is a problem");
        ok(!go(new Fake(1, P)).log.toString().contains("Someone"), "report hides the greeting name");

        ZoneId ny = Rules.NY;
        long tue = ZonedDateTime.of(2026, 12, 29, 13, 20, 0, 0, ny).toInstant().toEpochMilli(), h = 3600000;
        Real r = new Real(); b = go(r);
        ok(r.saved.size() == 9 && n(b, Perk.SAVED) == 9 && b.problem.isEmpty(), "real layout: 8 perks and the wordless banner saved " + r.saved + " " + b.problem + " in " + r.t / 1000 + "s");
        ok(n(b, Perk.DRAWING) == 1 && !r.opened.contains("Win big"), "real layout: drawing left alone, other sections untouched " + r.opened);
        ok(b.perks.values().stream().anyMatch(k -> k.name.equals("IHop") && k.detail.startsWith("3 free PanCoins®")), "real layout: tidy names " );
        ok(r.saved.contains("7-Eleven") && !r.opened.contains("Speedway"), "7-Eleven or Speedway: picked 7-Eleven all the way");
        Perk gas = b.perks.values().stream().filter(k -> k.kind == Perk.GAS).findFirst().get();
        ok(gas.title().equals("Shell: 20¢ off a gallon") && gas.more.equals(Perk.LOADED) && r.tries == 2, "Shell: found behind a vague name, loaded on the second try: " + gas.title() + " " + gas.more + " " + r.tries);
        for (String need : new String[]{"before Redeem", "Shell app opened", "before Apply", "after Apply", "result", "CHOICE only one", "After Save", "Tuesdays page"})
            ok(r.shots.stream().anyMatch(x -> x.contains(need)), "screenshot: " + need);
        System.out.println("     " + r.shots.size() + " screenshots");
        Real q1 = new Real(); q1.failFirst = 0; q1.silent = true; ok(go(q1).perks.values().stream().anyMatch(k -> k.more.equals(Perk.LOADED)) && q1.tries == 1, "Shell says nothing, front page shows 20: worked");
        Real q2 = new Real(); q2.silent = true; q2.shows = 5; Brain b2 = go(q2); ok(q2.tries == 3 && b2.shellNote.contains("still shows 5¢"), "front page still 5: stops after 3, " + b2.shellNote);
        Real q3 = new Real(); q3.signIn = true; Brain b3 = go(q3); ok(q3.tries == 1 && b3.shellNote.contains("sign in"), "Shell signed out: one try only, " + b3.shellNote);
        Real q4 = new Real(); q4.neverOpens = true; Brain b4 = go(q4); ok(b4.problem.isEmpty() && b4.shellNote.contains("didn't open") && q4.tries == 3, "Shell never opens, " + b4.shellNote + " " + q4.tries);
        left = 0; Real q5 = new Real(); go(q5); ok(q5.tries == 0 && q5.saved.size() == 9, "tries used up this week: never touches Redeem"); left = 3;
        ok(Rules.perGallon(Arrays.asList("0.2 cents per gallon")) == 20 && Rules.perGallon(Arrays.asList("$2.999 /gal")) == 0 && Rules.perGallon(Arrays.asList("10¢", "/gal")) == 10 && Rules.perGallon(Arrays.asList("0.05 gal")) == 5, "cents on Shell screens");
        Real stuck = new Real(); stuck.failFirst = 99; Brain sb = go(stuck);
        ok(stuck.tries == 3 && sb.problem.isEmpty() && sb.perks.values().stream().noneMatch(k -> k.more.equals(Perk.LOADED)) && stuck.saved.size() == 9, "Shell never works: gives up after 3, says so, saves the rest " + stuck.tries + sb.problem + stuck.saved);
        ok(b.perks.values().stream().filter(k -> k.state.equals(Perk.SAVED)).allMatch(k -> k.by.equals("2027-01-04")), "last full day is Jan 4 for 'Jan 5 at 4:59am'");
        ok(Rules.by(Arrays.asList("Redeem starting December 30, 2026 through Jan 2nd"), WEEK, false).equals("2027-01-02"), "start dates aren't end dates");
        // second run: only what's missing
        Real again = new Real(); again.saved.addAll(r.saved); Brain.Known kn = known(3); kn.loaded = true; kn.sevenSaved = true;
        for (Perk k : b.perks.values()) if (k.state.equals(Perk.SAVED) && !k.title().equals("Popeyes")) kn.have.add(k.id());
        Brain ab = new Brain(again, WEEK, kn); ab.run();
        ok(again.opened.equals(new TreeSet<>(Arrays.asList("Popeyes"))) && ab.problem.isEmpty() && ab.skipped == 8, "second run opens only the unsaved one " + again.opened + " skipped " + ab.skipped + " in " + again.t / 1000 + "s");
        for (Perk k : b.perks.values()) kn.have.add(k.id());
        again = new Real(); ab = new Brain(again, WEEK, kn); ab.run(); ok(again.opened.isEmpty() && ab.problem.isEmpty(), "everything settled: opens nothing, no problem");

        extra = true; Real x1 = new Real(); Brain xb = go(x1);
        ok(x1.saved.size() == 9 && xb.asks.size() == 2 && xb.problem.isEmpty(), "new choices are left alone and asked about " + xb.asks.size() + " " + x1.saved);
        Choice size = xb.asks.stream().filter(c -> !c.perks).findFirst().get(), pair = xb.asks.stream().filter(c -> c.perks).findFirst().get();
        ok(size.options.equals(Arrays.asList("8x10", "16x20")) && size.question.equals("Choose your size") && size.from.startsWith("FreePrints"), "reads the options: " + size.question + " " + size.options + " " + size.from);
        ok(pair.options.equals(Arrays.asList("Jamba", "Smoothie King")), "pairs up either-or perks " + pair.options);
        size.pick = "16x20"; pair.pick = "Smoothie King"; rules.add(size); rules.add(pair);
        Real x2 = new Real(); xb = go(x2);
        ok(x2.saved.contains("FreePrints 16x20") && x2.saved.contains("Smoothie King") && !x2.saved.contains("Jamba") && xb.asks.isEmpty(), "your answers are used " + x2.saved);
        ok(xb.perks.values().stream().anyMatch(k -> k.title().equals("Jamba") && k.state.equals(Perk.PASSED)), "the one you didn't pick is settled too");
        extra = false; rules.clear();
        Choice sp = Choice.stores(); sp.pick = Choice.SPEEDWAY; rules.add(sp); Real x3 = new Real(); go(x3); ok(x3.saved.contains("Speedway") && !x3.saved.contains("7-Eleven"), "switched to Speedway"); 
        sp.pick = ""; Real x4 = new Real(); Brain x4b = go(x4); ok(!x4.saved.contains("Speedway") && !x4.saved.contains("7-Eleven") && x4b.asks.size() == 1 && x4b.asks.get(0).key().equals(sp.key()), "7-Eleven or Speedway set to ask"); rules.clear();
        ok(Rules.by(Arrays.asList("Save by Tues, Jan 5th, 4:59am ET"), WEEK, false).isEmpty(), "a deadline for saving isn't a use-by date");

        String[] ks = {"Popeyes Free Chicken Wrap", "Qdoba $5 off any entrée", "Shell $0.10 off", "7-Eleven Free Slurpee", "Fandango Stream Rent a movie on us", "FreePrints 2 free photo strips", "Atom $5 movie ticket", "NOBULL 40% off sitewide"};
        int[] kw = {0, 0, 1, 2, 3, 3, 3, 3};
        for (int q = 0; q < ks.length; q++) ok(Rules.kind(ks[q]) == kw[q], "kind: " + ks[q] + " = " + Rules.kind(ks[q]));
        ok(Rules.cents(Arrays.asList("10¢ off")) == 10 && Rules.cents(Arrays.asList("0.20 off per gallon")) == 20 && Rules.cents(Arrays.asList("15 cents")) == 15 && Rules.cents(Arrays.asList("$5 off")) == 0, "cents");
        String[] old = Rules.split("Fandango Stream, Rent a movie on us, 'Tis the season to stream., Tap…");
        ok(b.perks.values().stream().anyMatch(k -> k.name.equals(old[0]) && k.detail.equals(old[1])), "a perk saved by the first version matches " + old[1]);
        ok( Rules.tuesday(tue).toString().equals("2026-12-29"), "today is a Tuesday");
        ok(Rules.tuesday(tue - 9 * h).toString().equals("2026-12-22"), "4:20 a.m. Tuesday is still last week");
        ok(Rules.late(tue + 14 * h, 9), "3:20 a.m. Wednesday still counts");
        ok(Rules.late(tue + 48 * h, 9) && Rules.tuesday(tue + 150 * h).toString().equals("2026-12-29"), "a missed Tuesday can run later that week");
        ok(!Rules.late(tue - 5 * h, 9) && Rules.late(tue, 9), "start hour");
        ok(Instant.ofEpochMilli(Rules.nextStart(tue, 9)).atZone(ny).toString().startsWith("2027-01-05T09:00"), "next start");
        for (String s : new String[]{"Save $5", "Save 40% sitewide", "Save up to $100"}) ok(!Rules.save(it(s, true, 0, 0, 1, 1)), "not a button: " + s);
        System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
