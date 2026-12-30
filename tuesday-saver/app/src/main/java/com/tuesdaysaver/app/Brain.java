package com.tuesdaysaver.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the Tuesdays page and presses Save on each perk. It only ever presses Save: never Redeem (some codes
 * start a short timer), never Enter (prize drawings are for people), never anything that buys.
 */
final class Brain {
    interface Phone {
        /** T-Life's screen, or null when something else is in front. */
        Item screen();
        boolean open();
        boolean tap(Item i);
        /** Down or up the page, or along a row. i may be null for the whole page. */
        void scroll(Item i, boolean sideways, boolean forward);
        /** Drags the page up by exactly this much, with no fling. */
        void drag(int fromY, int toY);
        void back();
        void sleep(long ms);
        long now();
        boolean stopped();
        void say(String s);
    }

    private static final int MAX_CARDS = 40, MAX_PAGES = 60, MAX_BLANK = 5;
    private static final long MAX_TIME = 10 * 60000;

    final Map<String, Perk> perks = new LinkedHashMap<>();
    final Map<String, Perk> soon = new LinkedHashMap<>();
    final StringBuilder log = new StringBuilder();
    /** Empty when it went through the whole page. */
    String problem = "";

    private final Phone p;
    private final Set<String> seen = new HashSet<>();
    private long start;
    private int cards, blanks;
    /** The part of the screen between T-Life's top buttons and its bottom bar, and where the next section starts. */
    private int top, bottom, edge;
    private final Set<String> sections = new HashSet<>();

    Brain(Phone p) { this.p = p; }

    private static final class Halt extends RuntimeException {
        Halt(String m) { super(m, null, false, false); }
    }

    void run() {
        start = p.now();
        try {
            p.say("Opening T-Life…");
            if (!p.open()) throw new Halt("T-Life isn't installed on this phone");
            findTuesdays();
            walk();
            if (perks.isEmpty()) problem = "Didn't find any perks on T-Life's screen";
        } catch (Halt h) {
            problem = h.getMessage();
        }
        log("end: " + (problem.isEmpty() ? "ok" : problem) + ", perks " + perks.size());
    }

    private void log(String s) { if (log.length() < 60000) log.append(s).append('\n'); }

    private void check() {
        if (p.stopped()) throw new Halt("Stopped");
        if (p.now() - start > MAX_TIME) throw new Halt("Took too long, so it stopped");
    }

    // ---- reading

    /** Words that identify a screen, without countdowns. */
    private static Set<String> words(Item s) {
        Set<String> out = new LinkedHashSet<>();
        if (s != null) for (String t : s.texts()) if (!Rules.clock(t)) out.add(Rules.norm(t));
        return out;
    }

    /** Waits until the screen stops changing. Null when T-Life isn't in front. */
    private Item settle(long max) {
        long end = p.now() + max;
        Item last = null;
        Set<String> was = null;
        do {
            check();
            Item s = p.screen();
            Set<String> w = words(s);
            if (s != null && w.size() > 1 && w.equals(was)) return s;
            last = s;
            was = w;
            p.sleep(450);
        } while (p.now() < end);
        return last;
    }

    private static float overlap(Set<String> a, Set<String> b) {
        if (a.isEmpty()) return 0;
        int n = 0;
        for (String s : a) if (b.contains(s)) n++;
        return n / (float) a.size();
    }

    private static List<Item> saves(Item s) {
        List<Item> out = new ArrayList<>();
        for (Item i : s.all()) if (Rules.save(i) && (i.parent == null || !Rules.save(i.parent))) out.add(i);
        return out;
    }

    private static int savedCount(Item s) {
        int n = 0;
        for (Item i : s.all()) if ((Rules.saved(i) || Rules.redeem(i)) && !(i.parent != null && (Rules.saved(i.parent) || Rules.redeem(i.parent)))) n++;
        return n;
    }

    private static Item named(Item s, String... names) {
        Item best = null;
        for (String n : names) {
            for (Item i : s.all()) if (Rules.norm(i.text).equals(n) || Rules.norm(i.text).startsWith(n + ", ")) {
                if (best == null || i.t > best.t) best = i;   // the tab bar is at the bottom
            }
            if (best != null) return best;
        }
        return null;
    }

    private void dump(String title, Item s) {
        log("-- " + title);
        if (s == null) { log("   (not T-Life)"); return; }
        int n = 0;
        for (Item i : s.all()) {
            boolean blank = i.click && i.h() > s.h() * 0.04f && i.texts().isEmpty();
            if (i.text.isEmpty() && !i.scroll && !blank) continue;
            if (n++ > 70) break;
            log("   " + (i.click ? "[tap] " : "") + (i.scroll ? "[scroll] " : "") + (blank ? "(no words) " : "") + Rules.hide(i.text) + " @" + i.l + "," + i.t + "-" + i.r + "," + i.b);
        }
    }

    // ---- getting there

    private void findTuesdays() {
        Set<String> tried = new HashSet<>();
        int empty = 0;
        for (int step = 0; step < 14; step++) {
            Item s = settle(step == 0 ? 25000 : 8000);
            dump("step " + step, s);
            if (s == null) {
                if (++empty > 3) throw new Halt("Couldn't keep T-Life on the screen");
                p.open();
                p.sleep(2500);
                continue;
            }
            Item pop = null;
            for (Item i : s.all()) if (Rules.popup(i) && i.b < s.b * 0.97f) pop = i;
            Item tab = named(s, "tuesdays", "t-mobile tuesdays");
            if (tab != null && !tried.contains("tuesdays")) {
                p.say("Opening Tuesdays…");
                tried.add("tuesdays");
                p.tap(tab);
                p.sleep(1500);
                continue;
            }
            if (!saves(s).isEmpty() || tried.contains("tuesdays")) {
                if (pop != null && saves(s).isEmpty() && tried.add("pop" + step) && step < 10) { p.tap(pop); p.sleep(900); }
                return;
            }
            if (pop != null && tried.add("pop:" + words(s).hashCode())) { p.tap(pop); p.sleep(1000); continue; }
            boolean pass = false, login = false, accept = false;
            for (Item i : s.all()) {
                pass |= i.password;
                login |= Rules.login(i);
                String n = Rules.norm(i.text);
                accept |= n.equals("accept") || n.equals("agree") || n.equals("i agree") || n.equals("accept all") || n.equals("accept & continue");
            }
            if (accept) throw new Halt("T-Life is asking you to accept something. Open it once and answer.");
            Item other = null;
            String which = null;
            for (String n : new String[]{"benefits", "status", "magenta status", "perks", "rewards"}) {
                if (tried.contains(n)) continue;
                other = named(s, n);
                if (other != null) { which = n; break; }
            }
            if (other != null) {
                tried.add(which);
                p.tap(other);
                p.sleep(1500);
            } else if (pass || login) {
                throw new Halt("T-Life is signed out. Open it and sign in once.");
            } else if (tried.contains("benefits") || tried.contains("status")) {
                return;   // some versions show the perks right there
            } else {
                p.sleep(1500);
            }
        }
        throw new Halt("Couldn't find the Tuesdays page in T-Life");
    }

    // ---- going through the page

    /**
     * T-Life's Benefits page is one long list with buttons on top (Tuesdays, Travel, Dining…) that jump to their
     * sections. Those buttons are not perks, and the Tuesdays section ends where the next heading starts.
     */
    private void frame(Item s) {
        Item tab = null, home = null;
        for (Item i : s.all()) {
            String n = Rules.norm(i.text);
            if (n.equals("tuesdays") && i.t < s.t + s.h() * 0.45f && tab == null) tab = i;
            if (n.equals("home") && i.t > s.t + s.h() * 0.8f) home = i;
        }
        bottom = home != null ? home.t : Math.round(s.b - s.h() * 0.09f);
        if (tab != null) {
            int row = 0;
            for (Item i : s.all()) if (sameRow(i, tab, s)) row++;
            if (row > 0) {
                top = Math.round(tab.b + s.h() * 0.02f);
                for (Item i : s.all()) if (sameRow(i, tab, s)) sections.add(Rules.norm(i.text));
            }
        }
        edge = Integer.MAX_VALUE;
        for (Item i : s.all()) if (i.t >= top && i.t < bottom && sections.contains(Rules.norm(i.text))) edge = Math.min(edge, i.t);
    }

    private static boolean sameRow(Item i, Item tab, Item s) {
        return i != tab && !i.text.isEmpty() && !Rules.norm(i.text).equals("tuesdays") && Math.abs(i.t - tab.t) < s.h() * 0.012f;
    }

    private boolean inView(Item i, Item s) {
        return i.t < edge && Math.min(i.b, bottom) - Math.max(i.t, top) >= s.h() * 0.02f;
    }

    /** The page can show its buttons well before its perks. */
    private void waitForPerks() {
        long end = p.now() + 15000;
        while (p.now() < end) {
            Item s = settle(4000);
            if (s != null) {
                frame(s);
                if (!saves(s).isEmpty()) return;
                for (Item i : s.all()) if (card(i, s) && String.join("", i.texts()).length() >= 8) return;
            }
            p.sleep(700);
        }
    }

    private void walk() {
        waitForPerks();
        rewind(-1);
        int same = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            Item s = settle(6000);
            if (s == null) { s = recover(null); }
            if (page < 14) dump("page " + page, s);
            visible();
            s = settle(4000);
            if (s == null) s = recover(null);
            // rows that slide sideways
            int rows = 0;
            for (Item i : s.all()) if (row(i, s)) rows++;
            for (int k = 0; k < rows; k++) {
                rewind(k);
                visible();
                for (int n = 0; n < 10; n++) {
                    Item cur = settle(3000);
                    if (cur == null) break;
                    List<Item> list = new ArrayList<>();
                    for (Item i : cur.all()) if (row(i, cur)) list.add(i);
                    if (k >= list.size()) break;
                    Set<String> before = words(cur);
                    p.scroll(list.get(k), true, true);
                    p.sleep(500);
                    Item after = settle(3000);
                    if (after == null || words(after).equals(before)) break;
                    visible();
                }
            }
            s = settle(3000);
            if (s == null) s = recover(null);
            frame(s);
            if (edge < Integer.MAX_VALUE) { log("next section @" + edge); return; }
            Set<String> before = words(s);
            // About half a screen at a time, so nothing slips by under the bars.
            int room = bottom - top, from = Math.round(bottom - room * 0.12f);
            p.drag(from, Math.round(from - room * 0.5f));
            p.sleep(400);
            Set<String> after = words(settle(4000));
            if (after.equals(before)) { if (++same >= 2) return; } else same = 0;
        }
    }

    private static Item big(Item s) {
        Item big = null;
        for (Item i : s.all()) if (i.scroll && i.h() > s.h() * 0.4f && (big == null || i.h() > big.h())) big = i;
        return big;
    }

    /** T-Life can reopen halfway down, or with a row halfway along. */
    private void rewind(int row) {
        for (int n = 0; n < 15; n++) {
            Item s = settle(3000);
            if (s == null) return;
            List<Item> list = new ArrayList<>();
            for (Item i : s.all()) if (row(i, s)) list.add(i);
            if (row >= list.size()) return;
            Item it = row < 0 ? big(s) : list.get(row);
            if (it == null) return;
            Set<String> before = words(s);
            p.scroll(it, row >= 0, false);
            p.sleep(500);
            Item after = settle(3000);
            if (after == null || words(after).equals(before)) return;
        }
    }

    private static boolean row(Item i, Item s) { return i.scroll && i.h() < s.h() * 0.45f && i.w() > s.w() * 0.5f && i.h() < i.w() * 1.3f; }

    /** Handles everything on this part of the page. */
    private void visible() {
        for (int guard = 0; guard < 40; guard++) {
            Item s = settle(4000);
            if (s == null) s = recover(null);
            frame(s);
            noteSoon(s);
            if (saveOne(s)) continue;
            if (openOne(s)) continue;
            return;
        }
    }

    /** The perk a button belongs to: the smallest box around it that also has words. */
    private static Perk describe(Item button, Item s) {
        Item box = button;
        List<String> best = new ArrayList<>();
        for (Item up = button.parent; up != null; up = up.parent) {
            int buttons = 0;
            List<String> t = new ArrayList<>();
            for (Item i : up.all()) {
                if (i.text.isEmpty()) continue;
                if (Rules.save(i) || Rules.saved(i) || Rules.enter(i)) { if (!inside(button, i) && !inside(i, button)) buttons++; continue; }
                if (!Rules.button(i) && !Rules.clock(i.text) && !t.contains(i.text.trim())) t.add(i.text.trim());
            }
            if (buttons > 0) break;
            if (best.size() >= 2 && (up.h() > s.h() * 0.6f || t.size() > 8)) break;
            if (t.size() > best.size()) { best = t; box = up; }
        }
        return perk(best, box.texts());
    }

    private static boolean inside(Item in, Item out) {
        for (Item i = in; i != null; i = i.parent) if (i == out) return true;
        return false;
    }

    private static Perk perk(List<String> texts, List<String> all) {
        Perk k = new Perk();
        k.ends = Rules.clip(Rules.ends(all), 50);
        for (String t : texts) {
            if (t.length() < 3 || Rules.clock(t) || (!k.ends.isEmpty() && t.startsWith(k.ends))) continue;
            if (k.name.isEmpty()) k.name = Rules.clip(t, 70);
            else if (k.detail.isEmpty()) k.detail = Rules.clip(t, 110);
        }
        if (k.detail.isEmpty() && !texts.isEmpty()) {
            for (String t : texts) if (Rules.clip(t, 70).equals(k.name)) {
                String[] n = Rules.split(t);
                k.name = Rules.clip(n[0], 70);
                k.detail = Rules.clip(n[1], 110);
                break;
            }
        }
        return k;
    }

    private static String key(Perk k) { return Rules.norm(k.name + "|" + k.detail); }

    private void keep(Perk k, String state) {
        k.state = state;
        if (k.name.isEmpty()) k.name = "A perk T-Life didn't name";
        Perk old = perks.get(key(k));
        if (old == null || !Perk.SAVED.equals(old.state)) perks.put(key(k), k);
        log("perk " + state + ": " + Rules.hide(k.name));
        if (Perk.SAVED.equals(state)) p.say("Saved: " + Rules.clip(k.name, 40));
    }

    private boolean saveOne(Item s) {
        for (Item i : s.all()) {
            boolean sv = Rules.save(i);
            if (!sv && !Rules.saved(i) && !Rules.enter(i)) continue;
            if (i.t >= edge) continue;
            if (i.parent != null && Rules.norm(i.parent.text).equals(Rules.norm(i.text))) continue;
            Perk k = describe(i, s);
            if (k.name.isEmpty() && !sv) continue;
            if (!seen.add("b:" + key(k))) continue;
            if (Rules.enter(i) || (!Rules.saved(i) && Rules.drawing(k.name + " " + k.detail))) { keep(k, Perk.DRAWING); return true; }
            if (!sv) { keep(k, Perk.SAVED); return true; }
            press(i, s, k);
            return true;
        }
        return false;
    }

    /** Presses Save and looks for proof. */
    private void press(Item i, Item s, Perk k) {
        Set<String> list = words(s);
        boolean ok = pressOnce(i, s);
        if (!ok) {
            // Save on the list may only have opened the perk's own page, with the real Save on it.
            Item now = settle(2500);
            if (now != null && overlap(list, words(now)) < 0.6f) {
                List<Item> again = saves(now);
                if (again.size() == 1) ok = pressOnce(again.get(0), now);
            }
        }
        keep(k, ok ? Perk.SAVED : Perk.UNSURE);
        toList(list, null);
    }

    private boolean pressOnce(Item i, Item s) {
        check();
        int saves = saves(s).size(), saved = savedCount(s);
        log("press Save @" + i.l + "," + i.t);
        if (!p.tap(i)) return false;
        for (int n = 0; n < 12; n++) {
            p.sleep(450);
            check();
            Item now = p.screen();
            if (now == null) continue;
            if (savedCount(now) > saved && (saves(now).size() < saves || savedText(now))) return true;
        }
        return false;
    }

    private static boolean savedText(Item s) {
        for (Item i : s.all()) if (Rules.saved(i)) return true;
        return false;
    }

    /** Back to the list we came from, from a page, sheet or pop-up. */
    private void toList(Set<String> list, Set<String> opened) {
        for (int n = 0; n < 4; n++) {
            Item s = settle(3000);
            if (s == null) { recover(list); return; }
            Set<String> w = words(s);
            int extra = 0;
            for (String x : w) if (!list.contains(x)) extra++;
            if (overlap(list, w) >= 0.6f && (opened == null ? extra <= 3 : overlap(opened, w) < 0.4f)) return;
            Item close = null;
            for (Item i : s.all()) if (Rules.popup(i) && !list.contains(Rules.norm(i.text))) close = i;
            if (close != null && n == 0) p.tap(close); else p.back();
            p.sleep(900);
        }
    }

    /** T-Life went behind something (a browser, the Home Screen): bring it back. */
    private Item recover(Set<String> list) {
        log("lost T-Life");
        for (int n = 0; n < 3; n++) {
            p.back();
            p.sleep(1200);
            Item s = settle(3000);
            if (s != null) return s;
            p.open();
            p.sleep(2500);
            s = settle(8000);
            if (s != null) {
                if (list == null || overlap(list, words(s)) < 0.5f) findTuesdays();
                s = settle(4000);
                if (s != null) return s;
            }
        }
        throw new Halt("Couldn't keep T-Life on the screen");
    }

    /** Opens a perk that shows no button on the list. */
    private boolean openOne(Item s) {
        if (cards >= MAX_CARDS) return false;
        for (Item i : s.all()) {
            if (!card(i, s)) continue;
            List<String> t = new ArrayList<>();
            for (String x : i.texts()) if (!Rules.nav(x) && !Rules.clock(x)) t.add(x);
            Perk k = perk(t, i.texts());
            String words = String.join(" ", t);
            if (words.length() < 8 || k.name.isEmpty() || !seen.add("c:" + key(k))) continue;
            if (Rules.never(words)) continue;
            if (Rules.drawing(words)) { keep(k, Perk.DRAWING); return true; }
            cards++;
            look(i, s, k);
            return true;
        }
        // A picture with no words for screen readers, such as a big banner: its own page has the name.
        for (Item i : s.all()) {
            if (blanks >= MAX_BLANK) break;
            if (!card(i, s) || !i.texts().isEmpty() || i.h() < s.h() * 0.08f || i.w() < s.w() * 0.4f) continue;
            Item under = null;
            for (Item x : s.all()) if (!x.text.isEmpty() && x.t >= i.b - 20 && x.t < bottom && (under == null || x.t < under.t)) under = x;
            if (under == null || !seen.add("p:" + i.w() + "x" + i.h() + Rules.norm(under.text))) continue;
            cards++;
            blanks++;
            look(i, s, new Perk());
            return true;
        }
        return false;
    }

    private boolean card(Item i, Item s) {
        if (!i.click || i.h() > s.h() * 0.7f || i.h() < s.h() * 0.03f || !inView(i, s)) return false;
        for (Item k : i.all()) if (Rules.save(k) || Rules.saved(k) || Rules.enter(k)) return false;
        for (Item up = i.parent; up != null; up = up.parent) if (up.click && up.h() <= s.h() * 0.7f) return false;
        return !Rules.nav(i.text) && !Rules.button(i);
    }

    private static boolean decided(Item d, Set<String> list) {
        for (Item x : d.all()) if ((Rules.save(x) || Rules.saved(x) || Rules.redeem(x) || Rules.enter(x)) && !list.contains(Rules.norm(x.text))) return true;
        return false;
    }

    private void look(Item i, Item s, Perk k) {
        Set<String> list = words(s);
        log("open: " + (k.name.isEmpty() ? "(no words)" : Rules.hide(k.name + ", " + k.detail)));
        if (!p.tap(i)) return;
        p.sleep(1100);
        Item d = settle(7000);
        if (d == null) { if (!k.name.isEmpty()) keep(k, Perk.YOU); recover(list); return; }   // it opens a website or another app
        Set<String> w = words(d);
        Set<String> fresh = new LinkedHashSet<>();
        for (String x : w) if (!list.contains(x)) fresh.add(x);
        if (fresh.size() < 2) return;   // nothing opened
        // The button can load after the rest.
        for (int n = 0; n < 5 && !decided(d, list); n++) {
            p.sleep(900);
            Item more = settle(2500);
            if (more == null) break;
            d = more;
        }
        w = words(d);
        if (cards <= 3 || !decided(d, list) || saves(d).isEmpty()) dump("perk page", d);
        if (k.name.isEmpty()) {
            List<String> t = new ArrayList<>();
            for (Item x : d.all()) if (!x.text.isEmpty() && !Rules.button(x) && !list.contains(Rules.norm(x.text))) t.add(x.text.trim());
            k = perk(t, d.texts());
        }
        boolean page = overlap(list, w) < 0.6f;
        if (k.ends.isEmpty()) k.ends = Rules.clip(Rules.ends(d.texts()), 50);
        List<Item> sv = saves(d);
        if (!sv.isEmpty() && (page || sv.size() > saves(s).size())) {
            // a sheet over the list is drawn last
            keep(k, pressOnce(sv.get(sv.size() - 1), d) ? Perk.SAVED : Perk.UNSURE);
        } else {
            boolean saved = false, redeem = false, enter = false;
            for (Item x : d.all()) {
                if (list.contains(Rules.norm(x.text))) continue;
                saved |= Rules.saved(x);
                redeem |= Rules.redeem(x);
                enter |= Rules.enter(x);
            }
            if (saved) keep(k, Perk.SAVED);
            else if (enter) keep(k, Perk.DRAWING);
            else keep(k, Perk.YOU);
        }
        toList(list, fresh);
    }

    /** Anything T-Life itself says is coming. */
    private void noteSoon(Item s) {
        for (Item i : s.all()) {
            if (i.text.isEmpty() || !Rules.soon(i.text)) continue;
            Perk k = i.text.length() > 28 ? perk(java.util.Collections.singletonList(i.text), i.texts()) : describe(i, s);
            if (Rules.soon(k.name) && !k.detail.isEmpty() && k.name.length() < 28) { k.name = k.detail; k.detail = Rules.clip(i.text, 60); }
            if (k.name.isEmpty()) continue;
            k.state = "soon";
            if (soon.size() < 12) soon.putIfAbsent(Rules.norm(k.name), k);
        }
    }
}
