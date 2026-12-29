package com.tuesdaysaver.app;

import java.time.*;
import java.util.*;

/** Runs the tapping logic against pretend versions of T-Life. Run: test/run.sh */
public class BrainTest {
    static int bad;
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
        public void back() { if (popup) popup = false; else if (!front) front = true; else if (open >= 0) open = -1; else front = false; }
        public void scroll(Item i, boolean sideways, boolean forward) {
            if (open >= 0) return;
            if (!forward) { if (sideways) side = Math.max(0, side - 1); else off = Math.max(0, off - 3); return; }
            if (sideways) { if (side < perks.length - 2) side++; }
            else if (style != 3 && off + 4 < perks.length) off = Math.min(off + 3, perks.length - 4);
        }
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
            if (n.equals("redeem") || n.startsWith("enter")) throw new AssertionError("pressed " + n);
            if (!i.kids.isEmpty() && tab.equals("tuesdays") && open < 0) { open = find(i.kids.get(0).text, i.kids.get(1).text); if (vanish && open == 1) { front = false; open = -1; vanish = false; } }
            return true;
        }
        int find(String a, String b) { for (int j = 0; j < perks.length; j++) if (perks[j][0].equals(a) && perks[j][1].equals(b)) return j; throw new AssertionError(a); }
    }

    static final String[][] P = {{"KFC", "Free 2-piece chicken combo with $1 purchase", "save"}, {"7-Eleven", "Free large Slurpee or Big Gulp", "save"},
            {"7-Eleven", "Free Hostess snack", "save"}, {"NOBULL", "Save 40% sitewide", "save"}, {"Win a trip", "Enter for a chance to win $10,000", "Enter now"},
            {"Shell", "$0.20 off per gallon", "save"}, {"Atom", "$5 movie ticket", "save"}, {"BJ's", "$10 one-year membership", "Redeem"}};

    static Brain go(Fake f) { Brain b = new Brain(f); b.run(); return b; }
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
        ok(Rules.open(tue) && Rules.tuesday(tue).toString().equals("2026-12-29"), "today is a Tuesday");
        ok(!Rules.open(tue - 9 * h) && Rules.tuesday(tue - 9 * h).toString().equals("2026-12-22"), "4:20 a.m. Tuesday is still last week");
        ok(Rules.open(tue + 14 * h) && Rules.late(tue + 14 * h, 9), "3:20 a.m. Wednesday still counts");
        ok(!Rules.open(tue + 16 * h), "5:20 a.m. Wednesday doesn't");
        ok(!Rules.late(tue - 5 * h, 9) && Rules.late(tue, 9), "start hour");
        ok(Instant.ofEpochMilli(Rules.nextStart(tue, 9)).atZone(ny).toString().startsWith("2027-01-05T09:00"), "next start");
        for (String s : new String[]{"Save $5", "Save 40% sitewide", "Save up to $100"}) ok(!Rules.save(it(s, true, 0, 0, 1, 1)), "not a button: " + s);
        System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
