package com.staypayout.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads each listing's Airbnb calendar export (.ics) and works out check-ins,
 * check-outs and vacant nights. Airbnb's export has reservations ("Reserved") and
 * blocked nights ("Not available"); guest names are not in it.
 */
final class Cal {
    static final class Listing {
        String id, name, url, error;
        String pageId; // Airbnb listing ID for its calendar page; not in the export link
        boolean off;   // switched off (e.g. unlisted): left out of vacancies, stays and alerts
    }

    static final class Booking {
        String listingId, uid, code, phone;
        LocalDate start, end; // end = check-out day (the night before is the last one)
        boolean blocked;
    }

    static final class Event {
        Booking b;
        String listingName;
        boolean checkIn;
        LocalDate date;
        String key() { return b.uid + (checkIn ? "|in" : "|out"); }
    }

    static final class Vacancy {
        String listingName, calendarUrl, listingId;
        boolean hasPage; // false: no listing ID yet, so the link opens all calendars
        LocalDate from;
        LocalDate until; // next booked or blocked night; null if none ahead
        boolean now;
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MMM d", Locale.US);

    private Cal() {}

    // ---- Settings ----

    static int stayDays(SharedPreferences p)  { return p.getInt("stayDays", 3); }
    static int vacDays(SharedPreferences p)   { return p.getInt("vacDays", 14); }
    static int vacFlashDays(SharedPreferences p) { return p.getInt("vacFlashDays", 3); }
    static long lastSync(SharedPreferences p) { return p.getLong("calSynced", 0); }

    // ---- Listings ----

    static List<Listing> listings(SharedPreferences p) {
        List<Listing> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("listings", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Listing l = new Listing();
                l.id = o.optString("id");
                l.name = o.optString("name");
                l.url = o.optString("url");
                l.error = o.optString("error", null);
                l.pageId = o.optString("pid", "");
                l.off = o.optBoolean("off", false);
                if (l.error != null && l.error.isEmpty()) l.error = null;
                out.add(l);
            }
        } catch (Exception ignored) {
            // damaged list: start empty
        }
        return out;
    }

    static void saveListings(SharedPreferences p, List<Listing> ls) {
        JSONArray a = new JSONArray();
        try {
            for (Listing l : ls) {
                JSONObject o = new JSONObject();
                o.put("id", l.id);
                o.put("name", l.name);
                o.put("url", l.url);
                if (l.pageId != null && !l.pageId.isEmpty()) o.put("pid", l.pageId);
                if (l.off) o.put("off", true);
                if (l.error != null) o.put("error", l.error);
                a.put(o);
            }
        } catch (Exception ignored) {
            // JSONObject.put only fails on bad numbers
        }
        p.edit().putString("listings", a.toString()).apply();
    }

    static void addListing(SharedPreferences p, String name, String url) {
        List<Listing> ls = listings(p);
        Listing l = new Listing();
        l.id = UUID.randomUUID().toString();
        l.name = name;
        l.url = url;
        ls.add(l);
        saveListings(p, ls);
    }

    private static final Pattern LINK = Pattern.compile("(?:https?|webcal)://\\S+");

    /**
     * Adds every calendar link found in the text. A name written before a link on the
     * same line is used ("Room A, https://…"); otherwise it becomes "Listing N". A line can
     * also carry the listing's calendar-page link ("Room A, <ical link>, <multicalendar link>").
     * Links already added are skipped. A calendar-page link (airbnb.com/multicalendar/ID)
     * whose name matches a listing you already have sets that listing's ID instead.
     * Returns {added, linked}.
     */
    /** What addMany would do, without saving: {would add, would update}. */
    static int[] previewMany(SharedPreferences p, String text) {
        return addMany(listings(p), text);
    }

    static int[] addMany(SharedPreferences p, String text) {
        List<Listing> ls = listings(p);
        int[] r = addMany(ls, text);
        if (r[0] > 0 || r[1] > 0) saveListings(p, ls);
        return r;
    }

    private static int[] addMany(List<Listing> ls, String text) {
        int added = 0, linked = 0;
        int n = ls.size();
        for (String line : text.split("\\r?\\n")) {
            Matcher m = LINK.matcher(line);
            String name = null, ical = null, pid = null;
            while (m.find()) {
                if (name == null) {
                    name = line.substring(0, m.start())
                            .replaceAll("^[\\s,;:|\\-–—\\t]+|[\\s,;:|\\-–—\\t=]+$", "").trim();
                }
                String url = m.group().replaceAll("[,;)\\]>\"']+$", "");
                if (url.startsWith("webcal://")) url = "https://" + url.substring(9);
                if (url.contains("/ical/")) {
                    if (ical == null) ical = url;
                } else if (pid == null) {
                    pid = extractId(url);
                }
            }
            if (ical == null && pid == null) continue;
            if (name == null) name = "";

            // Already have this calendar? Update its ID (and name, if one was given).
            Listing existing = null;
            if (ical != null) {
                for (Listing l : ls) if (base(l.url).equals(base(ical))) existing = l;
            } else if (!name.isEmpty()) {
                for (Listing l : ls) if (l.name.trim().equalsIgnoreCase(name)) existing = l;
            }
            if (existing != null) {
                boolean change = (pid != null && !pid.equals(existing.pageId))
                        || (!name.isEmpty() && !name.equals(existing.name));
                if (pid != null) existing.pageId = pid;
                if (!name.isEmpty()) existing.name = name;
                if (change) linked++;
                continue;
            }
            if (ical == null) continue; // a calendar-page link for a listing we don't have
            n++;
            Listing l = new Listing();
            l.id = UUID.randomUUID().toString();
            l.name = name.isEmpty() ? "Listing " + n : name;
            l.url = ical;
            l.pageId = pid == null ? "" : pid;
            ls.add(l);
            added++;
        }
        return new int[]{added, linked};
    }

    private static String base(String url) {
        String u = url == null ? "" : url.trim();
        int q = u.indexOf('?');
        return (q >= 0 ? u.substring(0, q) : u).toLowerCase(Locale.US);
    }

    /** The listing ID in a calendar-page link, or a bare number someone typed. */
    static String extractId(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("multicalendar/(\\d+)").matcher(text);
        if (m.find()) return m.group(1);
        m = Pattern.compile("(\\d{6,})").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    static void setOff(SharedPreferences p, String id, boolean off) {
        List<Listing> ls = listings(p);
        for (Listing l : ls) if (l.id.equals(id)) l.off = off;
        saveListings(p, ls);
    }

    static void editListing(SharedPreferences p, String id, String name, String pageId) {
        List<Listing> ls = listings(p);
        for (Listing l : ls) {
            if (!l.id.equals(id)) continue;
            if (name != null && !name.isEmpty()) l.name = name;
            l.pageId = pageId == null ? "" : pageId;
        }
        saveListings(p, ls);
    }

    static void renameListing(SharedPreferences p, String id, String name) {
        List<Listing> ls = listings(p);
        for (Listing l : ls) if (l.id.equals(id)) l.name = name;
        saveListings(p, ls);
    }

    static void removeListing(SharedPreferences p, String id) {
        List<Listing> ls = listings(p);
        ls.removeIf(l -> l.id.equals(id));
        saveListings(p, ls);
        List<Booking> bs = bookings(p);
        bs.removeIf(b -> b.listingId.equals(id));
        saveBookings(p, bs);
    }

    static String nameOf(List<Listing> ls, String id) {
        for (Listing l : ls) if (l.id.equals(id)) return l.name;
        return "?";
    }

    // ---- Bookings cache ----

    static List<Booking> bookings(SharedPreferences p) {
        List<Booking> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("calCache", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Booking b = new Booking();
                b.listingId = o.getString("l");
                b.uid = o.getString("u");
                b.start = LocalDate.parse(o.getString("s"));
                b.end = LocalDate.parse(o.getString("e"));
                b.blocked = o.optBoolean("x");
                b.code = o.optString("c", "");
                b.phone = o.optString("ph", "");
                out.add(b);
            }
        } catch (Exception ignored) {
            // damaged cache: start empty, the next sync refills it
        }
        return out;
    }

    private static void saveBookings(SharedPreferences p, List<Booking> bs) {
        JSONArray a = new JSONArray();
        try {
            for (Booking b : bs) {
                JSONObject o = new JSONObject();
                o.put("l", b.listingId);
                o.put("u", b.uid);
                o.put("s", b.start.toString());
                o.put("e", b.end.toString());
                o.put("x", b.blocked);
                o.put("c", b.code);
                o.put("ph", b.phone);
                a.put(o);
            }
        } catch (Exception ignored) {
            // see saveListings
        }
        p.edit().putString("calCache", a.toString()).apply();
    }

    // ---- Sync (blocking: call off the main thread) ----

    static synchronized void sync(Context c) {
        SharedPreferences p = Calc.prefs(c);
        List<Listing> ls = listings(p);
        if (ls.isEmpty()) return;
        List<Booking> old = bookings(p);
        List<Booking> all = new ArrayList<>();
        for (Listing l : ls) {
            try {
                all.addAll(parse(fetch(l.url), l.id));
                l.error = null;
            } catch (Exception e) {
                l.error = "Couldn't read this calendar link";
                for (Booking b : old) if (b.listingId.equals(l.id)) all.add(b); // keep what we had
            }
        }
        saveBookings(p, all);
        saveListings(p, ls);
        pruneDone(p, all);
        p.edit().putLong("calSynced", System.currentTimeMillis()).apply();
    }

    private static String fetch(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url.trim()).openConnection();
        h.setInstanceFollowRedirects(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "StayPayout/1.5 (Android)");
        try {
            if (h.getResponseCode() >= 400) throw new Exception("HTTP " + h.getResponseCode());
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            String s = sb.toString();
            if (!s.contains("BEGIN:VCALENDAR")) throw new Exception("not a calendar");
            return s;
        } finally {
            h.disconnect();
        }
    }

    private static final Pattern CODE = Pattern.compile("details/([A-Z0-9]{6,})");
    private static final Pattern PHONE = Pattern.compile("Digits\\)\\s*:\\s*(\\d{4})");

    static List<Booking> parse(String ics, String listingId) {
        // Unfold continuation lines (a line starting with a space continues the previous one).
        String text = ics.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "");
        List<Booking> out = new ArrayList<>();
        Booking cur = null;
        String summary = "", desc = "";
        for (String line : text.split("\n")) {
            if (line.equals("BEGIN:VEVENT")) {
                cur = new Booking();
                cur.listingId = listingId;
                summary = "";
                desc = "";
                continue;
            }
            if (cur == null) continue;
            if (line.equals("END:VEVENT")) {
                if (cur.start != null && cur.end != null) {
                    if (cur.uid == null) cur.uid = listingId + cur.start;
                    cur.blocked = !summary.toLowerCase(Locale.US).contains("reserved");
                    Matcher m = CODE.matcher(desc);
                    cur.code = m.find() ? m.group(1) : "";
                    m = PHONE.matcher(desc);
                    cur.phone = m.find() ? m.group(1) : "";
                    out.add(cur);
                }
                cur = null;
                continue;
            }
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            String name = line.substring(0, colon);
            int semi = name.indexOf(';');
            if (semi >= 0) name = name.substring(0, semi);
            String value = line.substring(colon + 1);
            switch (name) {
                case "DTSTART": cur.start = date(value); break;
                case "DTEND": cur.end = date(value); break;
                case "UID": cur.uid = value.trim(); break;
                case "SUMMARY": summary = value; break;
                case "DESCRIPTION": desc = value; break;
                default: break;
            }
        }
        return out;
    }

    private static LocalDate date(String v) {
        String d = v.trim();
        if (d.length() < 8) return null;
        try {
            return LocalDate.of(Integer.parseInt(d.substring(0, 4)),
                    Integer.parseInt(d.substring(4, 6)), Integer.parseInt(d.substring(6, 8)));
        } catch (Exception e) {
            return null;
        }
    }

    // ---- Check-ins and check-outs ----

    /** Reservations starting or ending between today and today + days, soonest first (check-outs before check-ins on a day). */
    static List<Event> upcoming(SharedPreferences p, int days) {
        LocalDate today = LocalDate.now();
        LocalDate last = today.plusDays(days);
        List<Listing> ls = listings(p);
        List<Event> out = new ArrayList<>();
        Set<String> off = new HashSet<>();
        for (Listing l : ls) if (l.off) off.add(l.id);
        for (Booking b : bookings(p)) {
            if (b.blocked || off.contains(b.listingId)) continue;
            for (int k = 0; k < 2; k++) {
                boolean in = k == 0;
                LocalDate d = in ? b.start : b.end;
                if (d.isBefore(today) || d.isAfter(last)) continue;
                Event e = new Event();
                e.b = b;
                e.checkIn = in;
                e.date = d;
                e.listingName = nameOf(ls, b.listingId);
                out.add(e);
            }
        }
        out.sort((x, y) -> {
            int c = x.date.compareTo(y.date);
            if (c != 0) return c;
            if (x.checkIn != y.checkIn) return x.checkIn ? 1 : -1;
            return x.listingName.compareToIgnoreCase(y.listingName);
        });
        return out;
    }

    static boolean isDone(SharedPreferences p, String key) {
        return p.getStringSet("done", new HashSet<>()).contains(key);
    }

    static void setDone(SharedPreferences p, String key, boolean done) {
        Set<String> s = new HashSet<>(p.getStringSet("done", new HashSet<>()));
        if (done) s.add(key); else s.remove(key);
        p.edit().putStringSet("done", s).apply();
    }

    private static void pruneDone(SharedPreferences p, List<Booking> bs) {
        Set<String> uids = new HashSet<>();
        for (Booking b : bs) uids.add(b.uid);
        Set<String> s = new HashSet<>(p.getStringSet("done", new HashSet<>()));
        s.removeIf(k -> !uids.contains(k.substring(0, Math.max(0, k.lastIndexOf('|')))));
        p.edit().putStringSet("done", s).apply();
    }

    // ---- Vacancies ----

    /** Per listing: the first vacant night between today and today + days, if any. */
    static List<Vacancy> vacancies(SharedPreferences p, int days) {
        LocalDate today = LocalDate.now();
        List<Booking> bs = bookings(p);
        List<Vacancy> out = new ArrayList<>();
        for (Listing l : listings(p)) {
            if (l.off) continue;
            List<Booking> mine = new ArrayList<>();
            for (Booking b : bs) if (b.listingId.equals(l.id)) mine.add(b);
            LocalDate d = today;
            LocalDate last = today.plusDays(days);
            while (!d.isAfter(last) && taken(mine, d)) d = d.plusDays(1);
            if (d.isAfter(last)) continue;
            Vacancy v = new Vacancy();
            v.listingName = l.name;
            v.listingId = l.id;
            String page = calendarUrl(p, l);
            v.hasPage = page != null;
            v.calendarUrl = page != null ? page : "https://www.airbnb.com/multicalendar";
            v.from = d;
            v.now = d.equals(today);
            LocalDate next = null;
            for (Booking b : mine) {
                if (b.start.isAfter(d) && (next == null || b.start.isBefore(next))) next = b.start;
            }
            v.until = next;
            out.add(v);
        }
        out.sort((a, b) -> a.from.compareTo(b.from));
        return out;
    }

    private static boolean taken(List<Booking> mine, LocalDate night) {
        for (Booking b : mine) if (!night.isBefore(b.start) && night.isBefore(b.end)) return true;
        return false;
    }

    private static final Pattern LISTING_ID = Pattern.compile("ical/(\\d+)\\.ics");

    /** Link formats to try for opening one listing's calendar; {id} is the listing ID. */
    static final String[] LINK_CANDIDATES = {
            "https://www.airbnb.com/multicalendar/{id}",
            "airbnb://multicalendar/{id}",
            "airbnb://d/multicalendar/{id}",
            "airbnb://hosting/calendar/{id}",
            "airbnb://d/hosting/calendar/{id}",
            "airbnb://calendar/{id}",
            "airbnb://host_calendar/{id}",
            "airbnb://d/host_calendar?listing_id={id}",
            "https://www.airbnb.com/hosting/calendar/{id}",
            "https://www.airbnb.com/hosting/listings/{id}/calendar",
            "https://www.airbnb.com/manage-your-space/{id}/calendar",
            "https://www.airbnb.com/rooms/{id}"
    };
    static final String DEFAULT_PATTERN = LINK_CANDIDATES[0];

    static String linkPattern(SharedPreferences p) { return p.getString("calPattern", DEFAULT_PATTERN); }
    static void setLinkPattern(SharedPreferences p, String pattern) { p.edit().putString("calPattern", pattern).apply(); }

    /** The listing's Airbnb ID: the one you entered, or one inside an old-style export link. */
    static String listingId(Listing l) {
        if (l.pageId != null && !l.pageId.isEmpty()) return l.pageId;
        Matcher m = LISTING_ID.matcher(l.url == null ? "" : l.url);
        return m.find() ? m.group(1) : null;
    }

    /** The link that opens this listing's calendar, using the chosen format; null if no ID yet. */
    static String calendarUrl(SharedPreferences p, Listing l) {
        String id = listingId(l);
        return id != null ? linkPattern(p).replace("{id}", id) : null;
    }

    // ---- Wording ----

    static String day(LocalDate d) {
        long n = ChronoUnit.DAYS.between(LocalDate.now(), d);
        if (n == 0) return "Today";
        if (n == 1) return "Tomorrow";
        return d.format(DAY);
    }

    static String vacancyText(Vacancy v) {
        String when = v.now ? "now" : "from " + day(v.from);
        String until = v.until == null ? " · nothing booked" : " → " + v.until.format(SHORT);
        return v.listingName + " · " + when + until;
    }

    static String syncText(SharedPreferences p) {
        long t = lastSync(p);
        if (t == 0) return "Not synced yet";
        long mins = (System.currentTimeMillis() - t) / 60000;
        if (mins < 1) return "Synced just now";
        if (mins < 60) return "Synced " + mins + " min ago";
        return "Synced " + (mins / 60) + " h ago";
    }
}
