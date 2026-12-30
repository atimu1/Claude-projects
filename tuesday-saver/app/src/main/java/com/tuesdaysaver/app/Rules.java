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
    private static final Set<String> REDEEM = set("redeem", "redeem now", "redeem offer", "redeem perk", "get code", "view code", "copy & redeem", "copy and redeem",
            "copy code & redeem", "copy code and redeem", "redeem in shell app", "redeem in the shell app", "redeem again");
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
        String n = s.toLowerCase(Locale.US).replace('’', '\'').replaceAll("[\u2010\u2011\u2013]", "-").replace('\u00a0', ' ').replaceAll("[®™]", "").replaceAll("\\s+", " ").trim();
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

    // ---- what kind of perk, how much, and until when

    private static final Pattern SNACK = Pattern.compile("\\b(7-+eleven|7 eleven|7-11|7-select|speedway|slurpee|big gulp)\\b");
    private static final Pattern GAS = Pattern.compile("\\b(shell|fuel rewards|(per|a) gal(lon)?|/ ?gal(lon)?)\\b");
    private static final Pattern FOOD = Pattern.compile("\\b(popeyes|qdoba|ihop|kfc|burger king|whopper|taco bell|wendy'?s|mcdonald'?s|little caesars|pizza|domino'?s|papa johns|"
            + "dunkin'?|donuts?|doughnuts?|chipotle|panda express|subway|jersey mike'?s|firehouse subs|jimmy john'?s|arby'?s|sonic|dairy queen|dq|blizzard|panera|wingstop|"
            + "buffalo wild wings|denny'?s|applebee'?s|chili'?s|krispy kreme|auntie anne'?s|cinnabon|jamba|starbucks|baskin|carl'?s jr|hardee'?s|del taco|el pollo loco|"
            + "jack in the box|white castle|zaxby'?s|bojangles|church'?s|moe'?s|noodles|smoothies?|shake shack|shackburger|kung fu tea|celsius|"
            + "burgers?|sandwich(es)?|chicken|tenders|nuggets|wraps?|fries|tacos?|burritos?|entr[eé]es?|pancakes?|pancoins|wings|ice cream|"
            + "bowls?|meals?|breakfast|coffee|cookies?|pretzels?|bagels?|appetizers?|restaurants?|food|snacks?)\\b");
    private static final Pattern NOT_FOOD = Pattern.compile("\\b(movie|print|photo|poster|canvas|ticket|subscription|stream|hotel|dog food|pet food)");
    private static final Pattern CENTS = Pattern.compile("(?:\\$ ?0?\\.(\\d{2})|\\b0\\.(\\d{2})|\\b(\\d{1,2}) ?(?:¢|cents?))");
    private static final Pattern DATE = Pattern.compile("\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? (\\d{1,2})(?:st|nd|rd|th)?\\b(?:,? (20\\d\\d))?|\\b(\\d{1,2})/(\\d{1,2})/(?:20)?(\\d\\d)\\b");
    private static final String MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec";

    static int kind(String s) {
        String n = norm(s);
        if (SNACK.matcher(n).find()) return Perk.SNACK;
        if (GAS.matcher(n).find()) return Perk.GAS;
        return FOOD.matcher(n).find() && !NOT_FOOD.matcher(n).find() ? Perk.FOOD : Perk.OTHER;
    }

    private static final Pattern GAL = Pattern.compile("(?<![\\d.])0?\\.(\\d{1,2})(?!\\d)|(?<![\\d.])(\\d{1,2}) ?(?:¢|cents?\\b)");

    /** The biggest cents-per-gallon amount on a Shell screen, or 0. Pump prices like $2.999 don't count. */
    static int perGallon(Iterable<String> texts) {
        int best = 0;
        String all = String.join(" ", texts).toLowerCase(Locale.US);
        if (!all.contains("gal")) return 0;
        for (String s : texts) {
            Matcher m = GAL.matcher(s);
            while (m.find()) {
                String c = m.group(1);
                best = Math.max(best, c == null ? Integer.parseInt(m.group(2)) : c.length() == 1 ? Integer.parseInt(c) * 10 : Integer.parseInt(c));
            }
        }
        return best;
    }

    private static final Pattern PROMPT = Pattern.compile("\\b(choose|select|pick)\\b.{0,40}\\b(one|your|an?|which|options?|size|flavou?r|store|item|location)\\b|\\bwhich (one|would you)\\b");

    /** "Choose your size", "Pick one". */
    static boolean prompt(String s) { return s.length() <= 120 && PROMPT.matcher(norm(s)).find(); }

    static boolean confirm(Item i) { return norm(i.text).matches("select|yes,? select|confirm|continue|submit|next|done"); }

    static boolean loading(Item s) {
        int words = 0, letters = 0;
        for (Item i : s.all()) {
            if (i.busy || norm(i.text).matches("(loading|please wait|just a moment|hang tight|one moment).{0,30}")) return true;
            if (!i.text.isEmpty()) { words++; letters += i.text.length(); }
        }
        return words < 2 && letters < 16;   // blank, or just a logo
    }

    static boolean apply(Item i) { return norm(i.text).matches("apply( (the )?(rewards? )?code)?"); }

    static boolean seven(String s) { return norm(s).matches(".*\\b(7-+eleven|7 eleven|7-11|7-select)\\b.*"); }
    static boolean speedway(String s) { return norm(s).contains("speedway"); }

    /** Cents off a gallon: the first amount that isn't dollars. 0 if there is none. */
    static int cents(Iterable<String> texts) {
        for (String s : texts) {
            Matcher m = CENTS.matcher(s);
            while (m.find()) {
                int c = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3));
                if (c > 0 && c < 100) return c;
            }
        }
        return 0;
    }

    /**
     * The last full day a perk works, from the dates in its terms: the earliest one, since missing that one
     * loses it, or the latest once it's loaded elsewhere. "January 5 at 4:59am" means January 4.
     */
    static String by(Iterable<String> texts, LocalDate week, boolean latest) {
        LocalDate best = null;
        for (String raw : texts) {
            String s = norm(raw);
            Matcher m = DATE.matcher(s);
            while (m.find()) {
                String lead = s.substring(Math.max(0, m.start() - 70), m.start());
                if (lead.contains("save") && !lead.matches(".*\\b(redeem|use|expires?|valid)\\b.*")) continue;   // only the deadline for saving
                if (s.substring(Math.max(0, m.start() - 22), m.start()).matches(".*\\b(starting|starts|from|begins|beginning|after|between)\\b.*")) continue;
                LocalDate d;
                try {
                    int mo = m.group(1) != null ? MONTHS.indexOf(m.group(1)) / 3 + 1 : Integer.parseInt(m.group(4));
                    int day = Integer.parseInt(m.group(1) != null ? m.group(2) : m.group(5));
                    String y = m.group(1) != null ? m.group(3) : "20" + m.group(6);
                    d = LocalDate.of(y != null ? Integer.parseInt(y) : week.getYear(), mo, day);
                    if (y == null && d.isBefore(week.minusDays(60))) d = d.plusYears(1);
                } catch (RuntimeException e) { continue; }
                if (s.substring(m.end(), Math.min(s.length(), m.end() + 26)).matches("[^\\d]*4:59(:59)? ?a.*")) d = d.minusDays(1);
                if (d.isBefore(week) || d.isAfter(week.plusDays(200))) continue;
                if (best == null || (latest ? d.isAfter(best) : d.isBefore(best))) best = d;
            }
        }
        return best == null ? "" : best.toString();
    }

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
