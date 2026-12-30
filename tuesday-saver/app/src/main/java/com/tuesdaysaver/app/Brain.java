package com.tuesdaysaver.app;

import java.time.LocalDate;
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
        /** Drags the page by exactly this much, easing to a stop. */
        void drag(int fromY, int toY);
        void back();
        /** The Shell app's screen while it's in front, else null. */
        Item shell();
        /** Opens the Shell app's front page. */
        boolean openShell();
        /** One more of the week's few tries is used up. */
        void shellTried();
        /** Keeps a picture of the screen, named for what's about to happen. */
        void shot(String what);
        /** The newest picture of a choice, for the notification. */
        String lastChoice();
        void sleep(long ms);
        long now();
        boolean stopped();
        void say(String s);
    }

    private static final int MAX_CARDS = 40, MAX_PAGES = 60, MAX_BLANK = 5;
    private static final long MAX_TIME = 15 * 60000;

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

    /** What earlier runs this week, and you, already settled. */
    static final class Known {
        /** Perks that need nothing more. */
        final Set<String> have = new HashSet<>();
        final List<Choice> choices = new ArrayList<>();
        boolean loaded, gas = true, sevenSaved;
        int shellLeft = SHELL_TRIES;
    }

    private final LocalDate week;
    private final Known known;
    /** Questions with no answer yet. */
    final List<Choice> asks = new ArrayList<>();
    int skipped;
    private boolean declined, asked, wantedSeen, takeOther;
    /** The 7-Eleven or Speedway perk that isn't the one you want, in case the wanted one never shows up. */
    private Perk other;
    private String otherSeen = "";
    private final List<Perk> undecided = new ArrayList<>();

    private int shellLeft;
    /** Why Shell didn't work, in plain words. */
    String shellNote = "";

    Brain(Phone p, LocalDate week, Known known) {
        this.p = p;
        this.week = week;
        this.known = known;
        shellLeft = known.shellLeft;
        wantedSeen = known.sevenSaved;
    }

    private static final class Halt extends RuntimeException {
        Halt(String m) { super(m, null, false, false); }
    }

    void run() {
        start = p.now();
        try {
            p.say("Opening T-Life…");
            if (!p.open()) throw new Halt("T-Life isn't installed on this phone");
            findTuesdays();
            p.shot("Tuesdays page");
            walk();
            p.shot("End of the Tuesdays page");
            if (other != null && !wantedSeen) {
                // Only one of the two stores is offered this week, so there's nothing to choose between.
                takeOther = true;
                seen.remove(otherSeen);
                other = null;
                rewind(-1);
                walk();
            }
            pairUp();
            if (perks.isEmpty() && skipped == 0) problem = "Didn't find any perks on T-Life's screen";
        } catch (Halt h) {
            problem = h.getMessage();
            if (!problem.equals("Stopped")) p.shot("SNAG " + problem);
        }
        log("end: " + (problem.isEmpty() ? "ok" : problem) + ", perks " + perks.size() + ", already settled " + skipped);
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
                // Left on some inner page: step back out of it.
                if (step > 1 && named(s, "home") == null) p.back();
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

    private static final int READY = 0, MOVED = 1, NEVER = 2;
    private final Map<String, Integer> moves = new java.util.HashMap<>();

    /**
     * Only things that are completely on the screen, clear of the bars, get pressed. Anything else is scrolled to
     * the middle first (MOVED: read the screen again). What's cut off reports a wrong size, so it can take a few goes.
     */
    private int focus(Item i, Item s, String id) {
        int room = bottom - top, pad = Math.round(room * 0.015f);
        for (Item up = i.parent; up != null; up = up.parent) if (row(up, s)) {
            // Cut off at the side of a row: its turn comes when the row slides along.
            int wide = i.w();
            for (Item x : up.all()) if (x != i && x.click && x.h() > i.h() * 0.7f && x.h() < i.h() * 1.4f) wide = Math.max(wide, x.w());
            if ((i.l <= up.l || i.r >= up.r) && i.w() < wide * 0.95f) return NEVER;
        }
        Item page = null;
        for (Item up = i.parent; up != null && page == null; up = up.parent) if (up.scroll && up.h() > s.h() * 0.4f) page = up;
        boolean low = i.b > bottom || (page != null && i.b >= page.b), high = i.t < top;
        boolean fills = i.h() >= room - 2 * pad || (low && high);
        if (!low && !high || fills && i.t <= top + pad && i.b >= bottom - pad) return READY;
        int n = moves.merge(id, 1, Integer::sum);
        if (n == 6) { log("never fully on screen: " + Rules.hide(id)); p.shot("SNAG could not bring a perk fully into view"); }
        if (n > 5) return NEVER;
        int by;
        boolean cut = i.b >= s.b || (page != null && i.b >= page.b) || i.t <= s.t;
        if (low) by = Math.min(cut ? Integer.MAX_VALUE : (i.t + i.b) / 2 - (top + bottom) / 2, i.t - top - Math.round(room * 0.06f));
        else by = cut ? -Math.round(room * 0.4f) : Math.max((i.t + i.b) / 2 - (top + bottom) / 2, i.b - bottom + pad);
        if (low && by < room * 0.04f) by = Math.max(pad, i.t - top);
        by = Math.max(-Math.round(room * 0.6f), Math.min(Math.round(room * 0.6f), by));
        if (by == 0) return READY;
        int from = by > 0 ? Math.round(bottom - room * 0.15f) : Math.round(top + room * 0.15f);
        p.drag(from, from - by);
        p.sleep(500);
        return MOVED;
    }

    /** T-Life can reopen halfway down, or with a row halfway along. */
    private void rewind(int row) {
        if (row < 0) {
            // The Tuesdays button on top goes straight to the start of the section.
            Item s = settle(3000);
            if (s == null) return;
            frame(s);
            if (!sections.isEmpty()) for (Item i : s.all()) if (Rules.norm(i.text).equals("tuesdays") && i.b <= top) {
                p.tap(i);
                p.sleep(1200);
                return;
            }
        }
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
        for (int guard = 0; guard < 120; guard++) {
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
        // Pieces first; the page fills in the rest.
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
        k.id = Rules.norm(k.name + "|" + k.detail);
        return k;
    }

    private static String key(Perk k) { return k.id(); }

    private void keep(Perk k, String state) {
        k.state = state;
        if (k.name.isEmpty()) k.name = "A perk T-Life didn't name";
        if (k.kind < 0) k.kind = Rules.kind(k.name + " " + k.detail);
        if ((Rules.seven(all(k)) || Rules.speedway(all(k))) && !notWanted(all(k))) wantedSeen = true;
        Perk old = perks.get(key(k));
        if (old == null || !Perk.SAVED.equals(old.state)) perks.put(key(k), k);
        log("perk " + state + ": " + Rules.hide(k.name) + " | " + Rules.hide(k.title()) + " | by " + k.by + " " + k.more);
        if (Perk.SAVED.equals(state)) p.say("Saved: " + Rules.clip(k.title(), 40));
    }

    private boolean saveOne(Item s) {
        for (Item i : s.all()) {
            boolean sv = Rules.save(i);
            if (!sv && !Rules.saved(i) && !Rules.enter(i)) continue;
            if (i.t >= edge) continue;
            if (i.parent != null && Rules.norm(i.parent.text).equals(Rules.norm(i.text))) continue;
            Perk k = describe(i, s);
            if (k.name.isEmpty() && !sv) continue;
            if (seen.contains("b:" + key(k))) continue;
            if (sv && !known.have.contains(key(k)) && !notWanted(all(k)) && !Rules.drawing(k.name + " " + k.detail)) {
                int f = focus(i, s, "b:" + key(k));
                if (f == MOVED) return true;
                if (f == NEVER) continue;
            }
            seen.add("b:" + key(k));
            if (known.have.contains(key(k))) { skip(k); continue; }
            if (notWanted(all(k))) { other = k; otherSeen = "b:" + key(k); continue; }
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
        current = k;
        boolean ok = pressOnce(i, s);
        if (!ok && !declined) {
            // Save on the list may only have opened the perk's own page, with the real Save on it.
            Item now = settle(2500);
            if (now != null && overlap(list, words(now)) < 0.6f) {
                List<Item> again = saves(now);
                if (again.size() == 1) ok = pressOnce(again.get(0), now);
            }
        }
        if (declined) turnedDown(k); else keep(k, ok ? Perk.SAVED : Perk.UNSURE);
        toList(list, null);
    }

    private Perk current = new Perk();

    /** Presses it, answers any "which one", and waits for T-Life to show it as saved. */
    private boolean pressOnce(Item i, Item s) {
        check();
        int saves = saves(s).size(), saved = savedCount(s);
        Set<String> before = words(s);
        log("press " + Rules.clip(Rules.norm(String.join(" ", i.texts())), 30) + " @" + i.l + "," + i.t);
        declined = asked = false;
        p.shot("Before Save - " + current.title());
        boolean picked = false, sure = false;
        if (!p.tap(i)) return false;
        for (int n = 0; n < 14; n++) {
            p.sleep(450);
            check();
            Item now = p.screen();
            if (now == null) continue;
            if (!sure && asksToChoose(now)) {
                sure = true;
                dump("either-or", now);
                p.shot("CHOICE only one of these can be kept - " + current.title());
                if (picked || wants(current)) {
                    p.say("Choosing " + current.title() + "…");
                    log("press Select");
                    p.tap(named(now, "select", "yes, select", "confirm", "continue"));
                    n = 0;
                    continue;
                }
                declined = true;
                Item no = named(now, "cancel");
                if (no != null) p.tap(no); else p.back();
                p.sleep(700);
                return false;
            }
            if (savedCount(now) > saved && (saves(now).size() < saves || savedText(now))) { p.shot("After Save"); return true; }
            if (!picked && !sure && n >= 1) {
                List<Item> o = options(now, before);
                if (o.size() > 1) {
                    Item w = settleChoice(o, now);
                    if (w == null) { declined = asked = true; p.back(); p.sleep(700); return false; }
                    picked = true;
                    p.tap(w);
                    p.sleep(900);
                    Item c = goAhead(p.screen());
                    if (c != null) p.tap(c);
                    n = 0;
                }
            }
        }
        p.shot("SNAG Save not confirmed - " + current.title());
        return false;
    }

    // ---- choosing

    private Choice stores() {
        for (Choice c : known.choices) if (c.key().equals(Choice.stores().key())) return c;
        return Choice.stores();
    }

    private static String all(Perk k) { return k.title() + " " + k.name + " " + k.what(); }

    /** It's from the store you didn't pick. */
    private boolean notWanted(String s) {
        boolean seven = Rules.seven(s), speed = Rules.speedway(s);
        String want = stores().pick;
        return !takeOther && seven != speed && (want.equals(Choice.SEVEN) ? speed : want.equals(Choice.SPEEDWAY) && seven);
    }

    /** How a perk is named among options: just the brand, or with the offer when the brand is the same on both. */
    private static boolean named(String option, Perk k) {
        String o = Rules.norm(option);
        return o.equals(Rules.norm(k.title())) || o.equals(Rules.norm(k.title() + ": " + k.what()));
    }

    /** T-Life keeps only one of two perks: is this the one? */
    private boolean wants(Perk k) {
        String s = all(k);
        if (Rules.seven(s) != Rules.speedway(s)) {
            String want = stores().pick;
            return !want.isEmpty() && want.equals(Rules.seven(s) ? Choice.SEVEN : Choice.SPEEDWAY);
        }
        Choice c = ruleFor(k);
        return c != null && named(c.pick, k);
    }

    private Choice ruleFor(Perk k) {
        for (Choice c : known.choices) if (c.perks && !c.pick.isEmpty()) for (String o : c.options) if (named(o, k)) return c;
        return null;
    }

    private void turnedDown(Perk k) {
        String s = all(k);
        if (asked) { k.more = Perk.CHOOSE; keep(k, Perk.YOU); return; }
        boolean store = Rules.seven(s) != Rules.speedway(s);
        if (store ? !stores().pick.isEmpty() : ruleFor(k) != null) { log("you picked the other one"); keep(k, Perk.PASSED); return; }
        undecided.add(k);
        k.more = Perk.CHOOSE;
        keep(k, Perk.YOU);
    }

    /** Perks that each said "only one can be kept" come in neighboring pairs. */
    private void pairUp() {
        for (int i = 0; i < undecided.size(); i += 2) {
            Perk a = undecided.get(i), b = i + 1 < undecided.size() ? undecided.get(i + 1) : null;
            Choice c = new Choice();
            c.perks = true;
            c.waiting = true;
            c.shot = p.lastChoice();
            if (b != null && Rules.seven(all(a) + all(b)) && Rules.speedway(all(a) + all(b))) {
                c.options.addAll(Choice.stores().options);
                c.question = Choice.stores().question;
            } else {
                boolean same = b != null && Rules.norm(a.title()).equals(Rules.norm(b.title()));
                c.options.add(same ? a.title() + ": " + a.what() : a.title());
                c.options.add(b == null ? "Neither" : same ? b.title() + ": " + b.what() : b.title());
                c.question = "T-Life lets you keep only one";
                c.from = a.what() + (b == null || b.what().equals(a.what()) ? "" : " / " + b.what());
            }
            asks.add(c);
        }
    }

    /** Things to pick between: marked as options, or tappable under words like "Choose your size". */
    private static List<Item> options(Item s, Set<String> not) {
        List<Item> radio = new ArrayList<>(), tap = new ArrayList<>();
        Item seven = null, speed = null, ask = null;
        for (Item i : s.all()) {
            if (ask == null && Rules.prompt(i.text) && !i.click) ask = i;
            String t = String.join(" ", i.texts());
            if (t.length() < 1 || t.length() > 160 || i.h() > s.h() * 0.45f || not.contains(Rules.norm(i.text)) && !i.text.isEmpty()) continue;
            if (i.radio) { radio.add(i); continue; }
            if (!i.click) continue;
            if (Rules.seven(t) && !Rules.speedway(t) && seven == null) seven = i;
            if (Rules.speedway(t) && !Rules.seven(t) && speed == null) speed = i;
            String n = Rules.norm(t);
            if (ask != null && i.t >= ask.t && t.length() >= 2 && !Rules.confirm(i) && !Rules.button(i) && !Rules.nav(n) && !Rules.never(n)
                    && !n.matches("(cancel|terms|see .*|learn .*|share.*|back|view .*|find .*|read .*)") && !not.contains(n)) tap.add(i);
        }
        List<Item> stores = new ArrayList<>();
        if (seven != null && speed != null) { stores.add(seven); stores.add(speed); return stores; }
        return radio.size() > 1 ? radio : tap.size() > 1 && tap.size() <= 12 ? tap : stores;
    }

    private static String label(Item i) { return Rules.clip(String.join(", ", i.texts()), 60); }

    /** The option you want, or null after noting the question. */
    private Item settleChoice(List<Item> o, Item s) {
        Choice c = new Choice();
        boolean seven = false, speed = false;
        for (Item i : o) {
            c.options.add(label(i));
            seven |= Rules.seven(label(i));
            speed |= Rules.speedway(label(i));
        }
        String want = "";
        if (seven && speed && o.size() == 2) {
            want = stores().pick;
            for (Item i : o) if (!want.isEmpty() && (want.equals(Choice.SEVEN) ? Rules.seven(label(i)) : Rules.speedway(label(i)))) { log("pick " + want); return i; }
            c.options = Choice.stores().options;
            c.perks = true;
        }
        for (Choice k : known.choices) if (k.key().equals(c.key())) want = k.pick;
        if (!want.isEmpty()) for (Item i : o) if (Rules.norm(label(i)).equals(Rules.norm(want))) { log("pick " + Rules.hide(want)); return i; }
        for (Item i : s.all()) if (c.question.isEmpty() && Rules.prompt(i.text) && !i.click) c.question = Rules.clip(i.text, 90);
        if (c.question.isEmpty()) c.question = "Which one?";
        c.from = Rules.clip(current.title() + (current.what().isEmpty() ? "" : ": " + current.what()), 90);
        c.waiting = true;
        dump("a choice", s);
        p.shot("CHOICE " + c.from);
        c.shot = p.lastChoice();
        asks.add(c);
        log("choice: " + c.options);
        return null;
    }

    private static Item goAhead(Item s) {
        if (s == null) return null;
        List<Item> sv = saves(s);
        if (!sv.isEmpty()) return sv.get(sv.size() - 1);
        for (Item i : s.all()) if (Rules.confirm(i)) return i;
        return null;
    }

    private void skip(Perk k) {
        skipped++;
        log("already settled: " + Rules.hide(k.name));
        if (k.kind() == Perk.SNACK && !notWanted(all(k))) wantedSeen = true;
    }

    /** "Are you sure? Once you tap Select the other option will no longer be available." */
    private static boolean asksToChoose(Item s) {
        if (named(s, "select", "yes, select", "confirm", "continue") == null) return false;
        for (Item i : s.all()) {
            String n = Rules.norm(i.text);
            if (n.contains("other option") || n.contains("no longer be available")) return true;
        }
        return false;
    }

    /** Titles and buttons, without the long terms, which can name anybody. */
    private static String shorts(Item s) {
        StringBuilder b = new StringBuilder();
        for (String t : s.texts()) if (t.length() < 90) b.append(t).append(" | ");
        return b.toString();
    }

    // ---- Shell: Redeem in T-Life opens the Shell app, which adds the discount by itself; sometimes it takes a second try

    /** Everybody gets 5 cents, so seeing that means the code didn't take. */
    static final int SHELL_TRIES = 3, USUAL = 5;
    private static final java.util.regex.Pattern GOOD = java.util.regex.Pattern.compile(
            "\\b(success(ful(ly)?)?|congrat\\w*|you're all set|has been (added|applied|redeemed)|(code|reward|rewards|offer|savings|discount) (was )?(added|applied|accepted)|already (been )?(used|redeemed|added|applied|claimed))\\b");
    private static final java.util.regex.Pattern BAD = java.util.regex.Pattern.compile("\\b(error|went wrong|try again|unable|couldn't|could not|can't|invalid|not valid|expired|failed)\\b");
    private static final java.util.regex.Pattern LOGIN = java.util.regex.Pattern.compile("\\b(sign in|log in|login)\\b");

    private void shell(Perk k) {
        k.more = Perk.RETRY;
        if (shellLeft <= 0) { shellNote = "Already tried Shell " + SHELL_TRIES + " times this week"; return; }
        for (int go = 1; shellLeft > 0; go++) {
            Item d = settle(6000), b = null;
            if (d == null) { p.open(); p.sleep(2500); d = settle(8000); }
            if (d != null) for (Item i : d.all()) if (Rules.redeem(i)) b = i;
            if (b == null) { shellNote = "T-Life has no Redeem button for Shell"; dump("Shell, no Redeem", d); p.shot("SNAG no Redeem button"); return; }
            p.say("Shell, try " + go + ": redeeming…");
            p.shot("Shell try " + go + " - before Redeem");
            log("press " + Rules.norm(b.text));
            shellLeft--;
            p.shellTried();
            p.tap(b);
            shellNote = "";
            int cents = inShell(go, b);
            log("Shell try " + go + ": " + cents + " " + shellNote);
            p.shot((cents > USUAL || cents < 0 ? "" : "SNAG ") + "Shell try " + go + " - result");
            p.open();
            p.sleep(2500);
            if (cents > USUAL || cents < 0) {
                k.more = Perk.LOADED;
                shellNote = "";
                if (k.cents == 0 && cents > 0) k.cents = cents;
                return;
            }
            if (shellNote.contains("sign")) return;   // more tries can't help
        }
    }

    /**
     * In the Shell app: waits for as long as it's loading, presses Apply Rewards code as soon as that's there, and
     * reads the amount once the screen has stopped changing. Returns the cents a gallon, -1 if it only says the code
     * was applied, 0 if it didn't work.
     */
    private int inShell(int go, Item first) {
        boolean came = false, applied = false, said = false, twice = false;
        int cents = 0;
        long began = p.now(), since = began, quiet = began;
        Set<String> was = null, page = null;
        while (true) {
            p.sleep(400);
            check();
            Item s = p.shell();
            long now = p.now();
            if (s == null) {
                if (!came && !twice && now - began > 5000) {
                    // T-Life may show the code first, with a different Redeem button on it. Never the same one again.
                    twice = true;
                    Item t = p.screen();
                    if (t != null) for (Item i : t.all()) if (Rules.redeem(i) && (!Rules.norm(i.text).equals(Rules.norm(first.text)) || Math.abs(i.t - first.t) > 60)) { p.shot("Shell try " + go + " - Redeem again"); p.tap(i); break; }
                }
                if (now - (came ? quiet : began) > 20000) { shellNote = came ? "The Shell app closed" : "The Shell app didn't open"; return 0; }
                continue;
            }
            if (!came) { came = true; since = quiet = p.now(); p.say("Shell, try " + go + ": waiting for the Shell app…"); p.shot("Shell try " + go + " - Shell app opened"); }
            Item button = null;
            boolean blank = false, good = false, bad = false, login = false;
            for (Item i : s.all()) {
                if (Rules.apply(i)) button = i;
                blank |= i.edit && i.empty;
                login |= i.password;
                String n = Rules.norm(i.text);
                good |= GOOD.matcher(n).find();
                bad |= BAD.matcher(n).find();
            }
            Set<String> w = words(s);
            if (login && !applied) { dump("Shell app", s); shellNote = "The Shell app wants you to sign in"; return 0; }
            boolean loading = (applied || button == null) && Rules.loading(s);
            if (loading || !w.equals(was)) { quiet = p.now(); was = w; }
            long still = p.now() - quiet;
            if (loading) {
                // Loading is never cut short, unless it's plainly stuck.
                if (p.now() - since > 90000) { dump("Shell app, stuck loading", s); shellNote = "The Shell app never finished loading"; return 0; }
                continue;
            }
            if (!applied) {
                if (button != null && !blank) {
                    dump("Shell app, before Apply", s);
                    p.say("Shell, try " + go + ": applying the code…");
                    p.shot("Shell try " + go + " - before Apply");
                    log("press Apply");
                    page = w;
                    p.tap(button);
                    applied = true;
                    was = null;
                    since = quiet = p.now();
                    p.shot("Shell try " + go + " - after Apply");
                } else if (good && still > 3000) {
                    applied = true;   // some versions apply it by themselves
                } else if (still > 10000) {
                    dump("Shell app, no Apply", s);
                    shellNote = blank ? "The code box in the Shell app stayed empty" : "Apply Rewards code never showed up in the Shell app";
                    return 0;
                }
                continue;
            }
            int here = Rules.perGallon(s.texts());
            if (good && !bad && !said) { said = true; dump("Shell app, says applied", s); p.shot("Shell try " + go + " - says applied"); }
            // A few steady seconds, so a half-drawn number isn't taken for the answer.
            if (here > USUAL && still > 2500) { dump("Shell app, worked", s); return here; }
            if (bad && !good && still > 2500) { dump("Shell app, refused", s); shellNote = "The Shell app refused the code"; return 0; }
            if (still > (w.equals(page) ? 12000 : 5000) || p.now() - since > 60000) { cents = here; break; }
        }
        if (cents == 0) {
            // No amount on that page: the front page shows what you save now.
            p.say("Shell, try " + go + ": checking the amount…");
            if (p.openShell()) {
                was = null;
                since = quiet = p.now();
                while (p.now() - since < 60000) {
                    p.sleep(500);
                    check();
                    Item s = p.shell();
                    if (s == null) continue;
                    Set<String> w = words(s);
                    if (Rules.loading(s) || !w.equals(was)) { quiet = p.now(); was = w; }
                    cents = Rules.loading(s) ? 0 : Rules.perGallon(s.texts());
                    if (p.now() - quiet > (cents > 0 ? 2500 : 8000) || p.now() - since > 30000 && cents > 0) break;
                }
            }
            dump("Shell app, front page", p.shell());
            p.shot("Shell try " + go + " - Shell front page");
        }
        if (cents > USUAL) return cents;
        if (cents == 0 && said) return -1;
        shellNote = cents > 0 ? "Shell still shows " + cents + "¢ a gallon" : "The Shell app never said the code was applied";
        return 0;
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
        p.shot("SNAG T-Life is not in front");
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
        // Top to bottom, so scrolling to one never carries an earlier one away.
        List<Item> found = new ArrayList<>();
        for (Item i : s.all()) if (card(i, s)) found.add(i);
        found.sort((x, y) -> x.t - y.t);
        for (Item i : found) {
            if (i.texts().isEmpty()) {
                if (banner(i, s)) return true;
                continue;
            }
            List<String> t = new ArrayList<>();
            for (String x : i.texts()) if (!Rules.nav(x) && !Rules.clock(x)) t.add(x);
            Perk k = perk(t, i.texts());
            String words = String.join(" ", t);
            if (words.length() < 8 || k.name.isEmpty() || seen.contains("c:" + key(k))) continue;
            if (Rules.never(words)) continue;
            if (!known.have.contains(key(k)) && !notWanted(words) && !Rules.drawing(words)) {
                int f = focus(i, s, "c:" + key(k));
                if (f == MOVED) return true;
                if (f == NEVER) continue;
            }
            seen.add("c:" + key(k));
            if (known.have.contains(key(k))) { skip(k); continue; }
            if (notWanted(words)) { other = k; otherSeen = "c:" + key(k); continue; }
            if (Rules.drawing(words)) { keep(k, Perk.DRAWING); return true; }
            cards++;
            look(i, s, k);
            return true;
        }
        return false;
    }

    /** A picture with no words for screen readers, such as a big banner: its own page has the name. */
    private boolean banner(Item i, Item s) {
        if (blanks >= MAX_BLANK || i.h() < s.h() * 0.08f || i.w() < s.w() * 0.4f) return false;
        Item under = null;
        for (Item x : s.all()) if (!x.text.isEmpty() && x.t >= i.b - 20 && x.t < bottom && (under == null || x.t < under.t)) under = x;
        if (under == null) return false;
        Perk pic = new Perk();
        pic.id = "p:" + i.w() + "|" + Rules.norm(under.text);
        if (seen.contains(pic.id)) return false;
        if (known.have.contains(pic.id)) { seen.add(pic.id); skip(pic); return false; }
        int f = focus(i, s, pic.id);
        if (f == MOVED) return true;
        if (f == NEVER) return false;
        seen.add(pic.id);
        cards++;
        blanks++;
        look(i, s, pic);
        return true;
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
        p.shot("Opening - " + (k.name.isEmpty() ? "banner" : k.name));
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
        if (saves(d).isEmpty()) p.shot("Perk page - " + k.name);
        if (cards <= 3 || !decided(d, list) || saves(d).isEmpty()) dump("perk page", d);
        if (k.name.isEmpty()) {
            List<String> t = new ArrayList<>();
            for (Item x : d.all()) if (!x.text.isEmpty() && !Rules.button(x) && !list.contains(Rules.norm(x.text))) t.add(x.text.trim());
            String id = k.id;
            k = perk(t, d.texts());
            if (!id.isEmpty()) k.id = id;
        }
        current = k;
        boolean page = overlap(list, w) < 0.6f;
        if (k.ends.isEmpty()) k.ends = Rules.clip(Rules.ends(d.texts()), 50);
        if (page) fill(k, d);
        if (page && notWanted(k.brand + " " + k.offer)) { other = k; otherSeen = "c:" + key(k); log("left the other store alone"); toList(list, fresh); return; }
        List<Item> o = page ? options(d, list) : new ArrayList<>();
        boolean open = o.size() > 1 && (!decided(d, list) || o.get(0).radio);
        for (Item x : o) open &= !x.checked;
        if (open) {
            Item w1 = settleChoice(o, d);
            if (w1 == null) { asked = true; turnedDown(k); toList(list, fresh); return; }
            for (int n = 0; n < 4 && w1.b > d.b - d.h() * 0.02f; n++) {   // scroll the option fully into view first
                p.drag(Math.round(d.t + d.h() * 0.7f), Math.round(d.t + d.h() * 0.45f));
                Item again = settle(3000);
                if (again == null) break;
                d = again;
                for (Item x : options(d, list)) if (label(x).equals(label(w1))) w1 = x;
            }
            p.tap(w1);
            p.sleep(900);
            Item now = settle(3000), c = goAhead(now);
            boolean ok = c != null ? pressOnce(c, now) : now != null && savedText(now);
            if (declined) turnedDown(k); else keep(k, ok ? Perk.SAVED : Perk.UNSURE);
            toList(list, fresh);
            return;
        }
        boolean gas = k.kind == Perk.GAS;
        List<Item> sv = saves(d);
        if (!sv.isEmpty() && (page || sv.size() > saves(s).size())) {
            // a sheet over the list is drawn last
            boolean ok = pressOnce(sv.get(sv.size() - 1), d);
            if (declined) turnedDown(k);
            else {
                if (ok && gas && known.gas && !known.loaded) load(k, d);
                keep(k, ok ? Perk.SAVED : Perk.UNSURE);
            }
        } else {
            boolean saved = false, redeem = false, enter = false;
            for (Item x : d.all()) {
                if (list.contains(Rules.norm(x.text))) continue;
                saved |= Rules.saved(x);
                redeem |= Rules.redeem(x);
                enter |= Rules.enter(x);
            }
            if (gas && redeem) {
                if (known.loaded) k.more = Perk.LOADED; else if (known.gas) load(k, d);
                keep(k, Perk.SAVED);
            } else if (saved) keep(k, Perk.SAVED);
            else if (enter) keep(k, Perk.DRAWING);
            else { if (redeem) k.more = Perk.READY; keep(k, Perk.YOU); }
        }
        toList(list, fresh);
    }

    private void load(Perk k, Item d) {
        shell(k);
        if (Perk.LOADED.equals(k.more)) k.by = Rules.by(d.texts(), week, true);
    }

    /** Who it's from, the offer, the amount and the last day, from the perk's own page. */
    private void fill(Perk k, Item d) {
        List<String> t = new ArrayList<>();
        for (Item x : d.all()) {
            String s = x.text.trim();
            if (s.length() >= 2 && s.length() <= 90 && !Rules.button(x) && !Rules.clock(s) && !Rules.norm(s).startsWith("save by") && !t.contains(s)) t.add(s);
        }
        if (!t.isEmpty() && t.get(0).length() <= 32) {
            k.brand = t.get(0).replaceAll("[®™]", "").trim();
            if (t.size() > 1) k.offer = t.get(1);
        } else if (!t.isEmpty()) k.offer = t.get(0);
        int kind = Rules.kind(k.brand + " | " + k.offer);
        if (kind == Perk.OTHER) kind = Rules.kind(k.name + " " + k.detail);
        if (kind == Perk.OTHER) kind = Rules.kind(String.join(" | ", t));
        k.kind = kind;
        if (kind == Perk.GAS) {
            List<String> all = new ArrayList<>();
            all.add(k.name + " " + k.detail);
            all.addAll(t);
            all.addAll(d.texts());
            k.cents = Rules.cents(all);
        }
        k.by = Rules.by(d.texts(), week, false);
        // Good for the first day or so only: say so at once instead of leaving it on the widget.
        if (kind != Perk.GAS && !k.by.isEmpty() && k.by.compareTo(week.plusDays(1).toString()) <= 0) k.more = Perk.TODAY;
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
