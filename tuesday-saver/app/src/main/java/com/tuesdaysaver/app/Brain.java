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
        /** Drags the page up by exactly this much, with no fling. */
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

    private final LocalDate week;
    /** Shell's discount is already in the Shell app this week. */
    private final boolean loaded;
    private boolean declined, sevenSeen;
    private Perk speedway;

    private int shellLeft;
    /** Why Shell didn't work, in plain words. */
    String shellNote = "";

    Brain(Phone p, LocalDate week, boolean loaded, int shellLeft) { this.p = p; this.week = week; this.loaded = loaded; this.shellLeft = shellLeft; }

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
            if (speedway != null && !sevenSeen) { speedway.more = Perk.CHOOSE; keep(speedway, Perk.YOU); }
            if (perks.isEmpty()) problem = "Didn't find any perks on T-Life's screen";
        } catch (Halt h) {
            problem = h.getMessage();
            if (!problem.equals("Stopped")) p.shot("SNAG " + problem);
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
        if (k.kind == Perk.SNACK && Rules.seven(k.title() + " " + k.name + " " + k.what())) sevenSeen = true;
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
            if (!seen.add("b:" + key(k))) continue;
            if (justSpeedway(k.name + " " + k.detail)) { speedway = k; continue; }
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
        if (declined) turnedDown(k); else keep(k, ok ? Perk.SAVED : Perk.UNSURE);
        toList(list, null);
    }

    private boolean pressOnce(Item i, Item s) {
        check();
        int saves = saves(s).size(), saved = savedCount(s);
        log("press Save @" + i.l + "," + i.t);
        declined = false;
        p.shot("Before Save - " + shorts(s).split(" \\| ")[0]);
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
                p.shot("Either-or question");
                String who = shorts(s) + " | " + shorts(now);
                if (picked || (Rules.seven(who) && !Rules.speedway(who))) {
                    p.say("Choosing 7-Eleven…");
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
            if (!picked && !sure) {
                Item seven = sevenOption(now);
                if (seven != null) { picked = true; log("pick 7-Eleven"); p.tap(seven); n = 0; continue; }
            }
            if (savedCount(now) > saved && (saves(now).size() < saves || savedText(now))) { p.shot("After Save"); return true; }
        }
        p.shot("SNAG Save not confirmed");
        return false;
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

    private static boolean justSpeedway(String s) { return Rules.speedway(s) && !Rules.seven(s); }

    /** Where 7-Eleven and Speedway are offered side by side, the 7-Eleven one. */
    private static Item sevenOption(Item s) {
        Item seven = null, speed = null;
        for (Item i : s.all()) {
            if (!i.click || i.h() > s.h() * 0.45f) continue;
            String t = String.join(" ", i.texts());
            if (t.length() > 160) continue;
            if (Rules.seven(t) && !Rules.speedway(t) && seven == null) seven = i;
            if (justSpeedway(t)) speed = i;
        }
        return speed == null ? null : seven;
    }

    private void turnedDown(Perk k) {
        if (justSpeedway(k.title() + " " + k.name + " " + k.what())) { speedway = k; log("left Speedway alone"); return; }
        k.more = Perk.CHOOSE;
        keep(k, Perk.YOU);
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
     * In the Shell app: waits for it to load, presses Apply Rewards code, and reads what it says. Returns the cents
     * a gallon it ends up showing, -1 if it only says the code was applied, 0 if it didn't work.
     */
    private int inShell(int go, Item first) {
        boolean came = false, applied = false, said = false, twice = false;
        int cents = 0;
        long began = p.now(), since = began;
        while (p.now() - since < (applied ? 45000 : came ? 60000 : 40000)) {
            p.sleep(800);
            check();
            Item s = p.shell();
            if (s == null) {
                // T-Life may show the code first, with a different Redeem button on it. Never the same one again.
                if (!came && !twice && p.now() - began > 6000) {
                    twice = true;
                    Item t = p.screen();
                    if (t != null) for (Item i : t.all()) if (Rules.redeem(i) && (!Rules.norm(i.text).equals(Rules.norm(first.text)) || Math.abs(i.t - first.t) > 60)) { p.shot("Shell try " + go + " - Redeem again"); p.tap(i); break; }
                }
                continue;
            }
            if (!came) { came = true; since = p.now(); p.say("Shell, try " + go + ": waiting for the Shell app…"); p.shot("Shell try " + go + " - Shell app opened"); }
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
            if (!applied && login) { dump("Shell app", s); shellNote = "The Shell app wants you to sign in"; return 0; }
            if (!applied && button != null) {
                if (blank) { shellNote = "The code box in the Shell app stayed empty"; continue; }
                shellNote = "";
                dump("Shell app, before Apply", s);
                p.say("Shell, try " + go + ": applying the code…");
                p.shot("Shell try " + go + " - before Apply");
                log("press Apply");
                p.tap(button);
                applied = true;
                since = p.now();
                p.sleep(2500);
                p.shot("Shell try " + go + " - after Apply");
                continue;
            }
            if (!applied) {
                // Older versions apply it by themselves.
                if (good && p.now() - since > 15000) { applied = true; since = p.now(); }
                continue;
            }
            cents = Math.max(cents, Rules.perGallon(s.texts()));
            if (cents > USUAL) { dump("Shell app, worked", s); return cents; }
            if (bad && !good && p.now() - since > 5000) { dump("Shell app, refused", s); shellNote = "The Shell app refused the code"; return 0; }
            if (good && !bad && !said) { said = true; dump("Shell app, says applied", s); p.shot("Shell try " + go + " - says applied"); since = Math.max(since, p.now() - 33000); }
        }
        if (!came) { shellNote = "The Shell app didn't open"; return 0; }
        if (!applied) {
            dump("Shell app, no Apply", p.shell());
            if (shellNote.isEmpty()) shellNote = "Apply Rewards code never showed up in the Shell app";
            return 0;
        }
        if (cents == 0) {
            // Nothing on that page: the front page shows what you save now.
            p.say("Shell, try " + go + ": checking the amount…");
            if (p.openShell()) for (long end = p.now() + 30000; p.now() < end && cents <= USUAL; ) {
                p.sleep(1200);
                check();
                Item s = p.shell();
                if (s != null) cents = Math.max(cents, Rules.perGallon(s.texts()));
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
        for (Item i : s.all()) {
            if (!card(i, s)) continue;
            List<String> t = new ArrayList<>();
            for (String x : i.texts()) if (!Rules.nav(x) && !Rules.clock(x)) t.add(x);
            Perk k = perk(t, i.texts());
            String words = String.join(" ", t);
            if (words.length() < 8 || k.name.isEmpty() || !seen.add("c:" + key(k))) continue;
            if (Rules.never(words)) continue;
            if (justSpeedway(words)) { speedway = k; continue; }   // 7-Eleven is the one to keep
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
            k = perk(t, d.texts());
        }
        boolean page = overlap(list, w) < 0.6f;
        if (k.ends.isEmpty()) k.ends = Rules.clip(Rules.ends(d.texts()), 50);
        if (page) fill(k, d);
        if (page && justSpeedway(k.brand + " " + k.offer)) { speedway = k; log("left Speedway alone"); toList(list, fresh); return; }
        if (page && !decided(d, list)) {
            Item seven = sevenOption(d);
            if (seven != null) {
                log("pick 7-Eleven");
                boolean ok = pressOnce(seven, d);
                Item now = settle(3000);
                if (!ok && !declined && now != null && saves(now).size() == 1) ok = pressOnce(saves(now).get(0), now);
                if (now != null) fill(k, now);
                if (declined) turnedDown(k); else keep(k, ok ? Perk.SAVED : Perk.UNSURE);
                toList(list, fresh);
                return;
            }
        }
        boolean gas = k.kind == Perk.GAS;
        List<Item> sv = saves(d);
        if (!sv.isEmpty() && (page || sv.size() > saves(s).size())) {
            // a sheet over the list is drawn last
            boolean ok = pressOnce(sv.get(sv.size() - 1), d);
            if (declined) turnedDown(k);
            else {
                if (ok && gas && !loaded) load(k, d);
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
                if (!loaded) load(k, d); else k.more = Perk.LOADED;
                keep(k, Perk.SAVED);
            } else if (saved) keep(k, Perk.SAVED);
            else if (enter) keep(k, Perk.DRAWING);
            else keep(k, Perk.YOU);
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
        int kind = Rules.kind(k.name + " " + k.detail);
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
