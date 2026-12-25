package com.staypayout.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Every room you track: Airbnb listings (linked to their calendar) and rooms you add by
 * voice or by hand (long-term tenants, SpareRoom, other properties). Each has a status
 * you set by dictation, a date that matters for it, a note and a history of updates.
 */
final class Rooms {
    // Statuses, most urgent first.
    static final String WAITING = "waiting";   // waiting to hear back by a date
    static final String VACANT = "vacant";     // empty, needs filling
    static final String SHOWING = "showing";   // vacant but being shown to people
    static final String OCCUPIED = "occupied"; // short-term guest in
    static final String LONG_TERM = "longterm";// long-term tenant, nothing to worry about
    static final String NONE = "";

    static final String[] ALL = {WAITING, VACANT, SHOWING, OCCUPIED, LONG_TERM, NONE};

    static String label(String s) {
        switch (s == null ? "" : s) {
            case WAITING: return "Waiting to hear back";
            case VACANT: return "Vacant";
            case SHOWING: return "Vacant · being shown";
            case OCCUPIED: return "Occupied";
            case LONG_TERM: return "Long-term tenant";
            default: return "No status";
        }
    }

    static String tag(String s) {
        switch (s == null ? "" : s) {
            case WAITING: return "WAIT";
            case VACANT: return "VACANT";
            case SHOWING: return "SHOWING";
            case OCCUPIED: return "IN";
            case LONG_TERM: return "TENANT";
            default: return "—";
        }
    }

    static int color(String s) {
        switch (s == null ? "" : s) {
            case WAITING: return 0xFFF59E0B;  // amber
            case VACANT: return 0xFFE11D48;   // red
            case SHOWING: return 0xFF3B82F6;  // blue
            case OCCUPIED: return 0xFF8B5CF6; // violet
            case LONG_TERM: return 0xFF16A34A;// green
            default: return 0xFF6B7280;       // grey
        }
    }

    /** What the date means for each status, for the app's wording. */
    static String dateLabel(String s) {
        switch (s == null ? "" : s) {
            case WAITING: return "Hear back by";
            case LONG_TERM: return "Lease ends";
            case OCCUPIED: return "Leaves";
            case SHOWING:
            case VACANT: return "Available from";
            default: return "Date";
        }
    }

    static final class Entry {
        long at;
        String text;
    }

    static final class Room {
        String id, name, listingId; // listingId: the Cal.Listing this room is, if any
        String status = NONE;
        LocalDate date;             // deadline / lease end / move-out, depends on status
        String note = "";
        boolean remind = true;      // "still waiting": keep alerting as the date nears
        long updated;
        List<Entry> history = new ArrayList<>();
    }

    private Rooms() {}

    // ---- Storage ----

    static List<Room> load(SharedPreferences p) {
        List<Room> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("rooms", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Room r = new Room();
                r.id = o.getString("id");
                r.name = o.optString("name");
                r.listingId = o.optString("listing", null);
                if (r.listingId != null && r.listingId.isEmpty()) r.listingId = null;
                r.status = o.optString("status", NONE);
                String d = o.optString("date", "");
                r.date = d.isEmpty() ? null : LocalDate.parse(d);
                r.note = o.optString("note", "");
                r.remind = o.optBoolean("remind", true);
                r.updated = o.optLong("updated");
                JSONArray h = o.optJSONArray("history");
                if (h != null) {
                    for (int k = 0; k < h.length(); k++) {
                        JSONObject e = h.getJSONObject(k);
                        Entry en = new Entry();
                        en.at = e.optLong("at");
                        en.text = e.optString("text");
                        r.history.add(en);
                    }
                }
                out.add(r);
            }
        } catch (Exception ignored) {
            // damaged store: start over rather than crash
        }
        return out;
    }

    static void save(SharedPreferences p, List<Room> rooms) {
        JSONArray a = new JSONArray();
        try {
            for (Room r : rooms) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("name", r.name);
                if (r.listingId != null) o.put("listing", r.listingId);
                o.put("status", r.status == null ? NONE : r.status);
                if (r.date != null) o.put("date", r.date.toString());
                o.put("note", r.note == null ? "" : r.note);
                o.put("remind", r.remind);
                o.put("updated", r.updated);
                JSONArray h = new JSONArray();
                int from = Math.max(0, r.history.size() - 50); // keep the last 50 updates
                for (int k = from; k < r.history.size(); k++) {
                    Entry e = r.history.get(k);
                    h.put(new JSONObject().put("at", e.at).put("text", e.text));
                }
                o.put("history", h);
                a.put(o);
            }
        } catch (Exception ignored) {
            // put() only fails on bad numbers
        }
        p.edit().putString("rooms", a.toString()).apply();
    }

    /** All rooms, with one per Airbnb listing added or renamed to match. Saves if anything changed. */
    static List<Room> all(SharedPreferences p) {
        List<Room> rooms = load(p);
        boolean changed = false;
        for (Cal.Listing l : Cal.listings(p)) {
            Room match = null;
            for (Room r : rooms) if (l.id.equals(r.listingId)) match = r;
            if (match == null) {
                match = new Room();
                match.id = UUID.randomUUID().toString();
                match.listingId = l.id;
                match.name = l.name;
                rooms.add(match);
                changed = true;
            } else if (!l.name.equals(match.name)) {
                match.name = l.name;
                changed = true;
            }
        }
        // Drop rooms whose Airbnb listing was removed and that have nothing of their own.
        List<Cal.Listing> ls = Cal.listings(p);
        changed |= rooms.removeIf(r -> {
            if (r.listingId == null) return false;
            for (Cal.Listing l : ls) if (l.id.equals(r.listingId)) return false;
            return r.history.isEmpty() && (r.status == null || r.status.isEmpty());
        });
        if (changed) save(p, rooms);
        return rooms;
    }

    static Room find(List<Room> rooms, String id) {
        for (Room r : rooms) if (r.id.equals(id)) return r;
        return null;
    }

    static Room add(List<Room> rooms, String name) {
        Room r = new Room();
        r.id = UUID.randomUUID().toString();
        r.name = name;
        rooms.add(r);
        return r;
    }

    static void log(Room r, String text) {
        Entry e = new Entry();
        e.at = System.currentTimeMillis();
        e.text = text;
        r.history.add(e);
        r.updated = e.at;
    }

    // ---- Urgency ----

    /** Days from today to the room's date; null without a date. Negative = overdue. */
    static Long daysLeft(Room r) {
        return r.date == null ? null : ChronoUnit.DAYS.between(LocalDate.now(), r.date);
    }

    /** True when this room should flash on the widget and show as an alert. */
    static boolean urgent(Room r, int alertDays) {
        Long d = daysLeft(r);
        switch (r.status == null ? "" : r.status) {
            case WAITING: return r.remind && (d == null || d <= alertDays);
            case VACANT: return true;
            case LONG_TERM: return d != null && d <= 14; // lease ending soon
            case OCCUPIED: return d != null && d <= 1;    // moving out today/tomorrow
            default: return false;
        }
    }

    /** Lower sorts first: urgent things, then the rest by status, calm green last. */
    static int rank(Room r, int alertDays) {
        int base;
        switch (r.status == null ? "" : r.status) {
            case WAITING: base = 0; break;
            case VACANT: base = 1; break;
            case SHOWING: base = 2; break;
            case OCCUPIED: base = 3; break;
            case LONG_TERM: base = 4; break;
            default: base = 5; break;
        }
        return (urgent(r, alertDays) ? 0 : 10) + base;
    }

    /** Rooms sorted for display. */
    static List<Room> sorted(SharedPreferences p) {
        List<Room> rooms = all(p);
        int ad = alertDays(p);
        rooms.sort((a, b) -> {
            int c = Integer.compare(rank(a, ad), rank(b, ad));
            if (c != 0) return c;
            Long da = daysLeft(a), db = daysLeft(b);
            if (da != null && db != null && !da.equals(db)) return Long.compare(da, db);
            if (da != null && db == null) return -1;
            if (da == null && db != null) return 1;
            return a.name.compareToIgnoreCase(b.name);
        });
        return rooms;
    }

    static int alertDays(SharedPreferences p) { return p.getInt("roomAlertDays", 3); }
    static boolean showCalm(SharedPreferences p) { return p.getBoolean("roomShowCalm", true); }

    /** Short line under a room's name: what's happening and when. */
    static String summary(Room r) {
        StringBuilder sb = new StringBuilder(label(r.status));
        if (r.date != null) {
            Long d = daysLeft(r);
            sb.append(" · ").append(dateLabel(r.status).toLowerCase(Locale.US)).append(' ')
                    .append(Cal.day(r.date));
            if (d != null) {
                if (d < 0) sb.append(" (").append(-d).append(d == -1 ? " day overdue)" : " days overdue)");
                else if (d > 1) sb.append(" (").append(d).append(" days)");
            }
        }
        if (WAITING.equals(r.status) && !r.remind) sb.append(" · reminders off");
        return sb.toString();
    }

    /** One compact line for the widget. */
    static String widgetLine(Room r) {
        String s = r.name;
        if (r.date != null) {
            Long d = daysLeft(r);
            String when = d == null ? "" : d < 0 ? "overdue" : d == 0 ? "today" : d == 1 ? "tomorrow" : d + "d";
            s += " · " + when;
        }
        if (r.note != null && !r.note.isEmpty()) s += " · " + r.note;
        return s;
    }
}
