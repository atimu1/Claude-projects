package com.tuesdaysaver.app;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the words on T-Life's screens mean, and when a Tuesday starts and ends. */
final class Rules {
    static final ZoneId NY = ZoneId.of("America/New_York");

    private static final Set<String> SAVE = set("save", "save to my stuff", "save offer", "save perk", "save deal",
            "save this offer", "save this perk", "save this deal", "save for later", "save it", "save button", "add to my stuff");
    private static final Set<String> SAVED = set("saved", "saved to my stuff", "in my stuff", "view in my stuff", "added to my stuff",
            "go to my stuff", "see in my stuff", "already saved", "offer saved", "perk saved");
    private static final Set<String> REDEEM = set("redeem", "redeem now", "redeem offer", "redeem perk", "get code", "view code");
    private static final Set<String> ENTER = set("enter", "enter now", "enter to win", "play", "play now", "enter sweepstakes", "enter for a chance to win");
    private static final Set<String> LOGIN = set("log in", "login", "sign in", "log in with t-mobile id", "sign in with t-mobile id", "log in or sign up", "get started");
    private static final Set<String> POPUP = set("not now", "no thanks", "no, thanks", "maybe later", "skip", "dismiss", "remind me later", "got it", "close", "later");
    private static final Set<String> NAV = set("home", "tuesdays", "t-mobile tuesdays", "shop", "account", "manage", "benefits", "status", "my stuff",
            "search", "menu", "back", "profile", "help", "support", "chat", "notifications", "settings", "see all", "view all", "terms",
            "services", "search with ai", "share offer", "bookmark image", "see full terms", "get full terms", "terms and conditions", "magenta status", "more", "close", "navigate up", "bill", "faq");
    private static final Pattern DRAW = Pattern.compile("sweepstakes|enter (now )?(to|for a chance to) win|chance to win|enter to win|grand prize|instant win");
    private static final Pattern NEVER = Pattern.compile("\\b(buy now|order now|shop now|upgrade|pay (now|bill)|add a line|checkout|call us|trade[ -]in)\\b");
    private static final Pattern SOON = Pattern.compile("\\b(coming soon|coming up|coming next|next tuesday|next week|starts (on )?(next |tuesday|\\d|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec))");
    private static final Pattern ENDS = Pattern.compile("(?i)\\b(ends|expires|exp\\.?|use by|redeem by|save by|valid (through|thru|until))\\b.{0,40}");
    private static final Pattern CLOCK = Pattern.compile("^[\\d\\s:.dhms/|-]*$|^(ends|expires) in\\b.*|.*\\b\\d+ ?(h|hr|hrs|hours|m|min|mins|minutes|s|sec|secs|seconds|days?) (left|remaining)\\b.*|^\\d{1,2}:\\d{2}.*");

    private Rules() { }

    private static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }

    static String norm(String s) {
        String n = s.toLowerCase(Locale.US).replace('’', '\'').replaceAll("\\s+", " ").trim();
        return n.replaceAll("[.!]+$", "").replaceAll(",? (button|tab)$", "").trim();
    }

    static boolean save(Item i) { return SAVE.contains(norm(i.text)); }
    static boolean saved(Item i) { return SAVED.contains(norm(i.text)); }
    static boolean redeem(Item i) { return REDEEM.contains(norm(i.text)); }
    static boolean enter(Item i) { return ENTER.contains(norm(i.text)); }
    static boolean login(Item i) { return LOGIN.contains(norm(i.text)); }
    static boolean popup(Item i) { return POPUP.contains(norm(i.text)); }
    static boolean nav(String s) { return NAV.contains(norm(s).replaceAll("^selected, ?|, ?selected$|, tab \\d.*$", "")); }
    static boolean drawing(String s) { return DRAW.matcher(norm(s)).find(); }
    static boolean never(String s) { return NEVER.matcher(norm(s)).find(); }
    static boolean soon(String s) { return SOON.matcher(norm(s)).find(); }
    /** A countdown or bare number: changes by itself, so it says nothing about which screen this is. */
    static boolean clock(String s) { return CLOCK.matcher(norm(s)).matches(); }
    static boolean button(Item i) { return save(i) || saved(i) || redeem(i) || enter(i) || popup(i) || nav(i.text); }

    static String ends(Iterable<String> texts) {
        for (String s : texts) {
            Matcher m = ENDS.matcher(s);
            if (m.find()) return m.group().trim();
        }
        return "";
    }

    /** T-Life reads a whole card as one line: "IHOP, 3 free PanCoins, Sweeten up your holiday., Tap for terms." */
    static String[] split(String s) {
        s = s.replaceAll("\\s+", " ").replaceAll("(?i),? ?tap( for terms\\.?|…)$", "").trim();
        int i = s.indexOf(", ");
        return i < 2 || i > 60 ? new String[]{s, ""} : new String[]{s.substring(0, i).trim(), s.substring(i + 2).trim()};
    }

    static String clip(String s, int n) {
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() <= n ? s : s.substring(0, n - 1).trim() + "…";
    }

    /** For the problem report: no phone numbers, codes, emails or names in greetings. */
    static String hide(String s) {
        return clip(s, 90).replaceAll("\\S+@\\S+", "<email>")
                .replaceAll("(?i)\\b(hi|hello|hey|welcome|welcome back|good (morning|afternoon|evening)),? +[^!.|]{1,40}", "$1 <name>")
                .replaceAll("\\+?\\d[\\d() .-]{5,}\\d", "<number>").replaceAll("\\b(?=\\w*\\d)[A-Z0-9]{6,}\\b", "<code>");
    }

    // ---- A week of perks runs from 5:00 a.m. Tuesday to 4:59 a.m. the next Tuesday, New York time

    private static LocalDateTime shifted(long now) { return LocalDateTime.ofInstant(Instant.ofEpochMilli(now), NY).minusHours(5); }

    /** The Tuesday whose perks are current. */
    static LocalDate tuesday(long now) { return shifted(now).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.TUESDAY)); }

    /** Tuesday past the hour he picked (5 to 22), or any later day of that week if Tuesday was missed. */
    static boolean late(long now, int hour) { return shifted(now).getDayOfWeek() != DayOfWeek.TUESDAY || shifted(now).getHour() >= hour - 5; }

    static long nextStart(long now, int hour) {
        LocalDate d = shifted(now).toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY));
        long at = d.atTime(hour, 0).atZone(NY).toInstant().toEpochMilli();
        return at > now ? at : d.plusWeeks(1).atTime(hour, 0).atZone(NY).toInstant().toEpochMilli();
    }
}
