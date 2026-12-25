package com.staypayout.app;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * How each kind of alert looks on the widget and how it notifies you. Every kind has its
 * own colour, flashing effect, when to highlight, which days to notify, sound, vibration
 * and pop-up. Defaults match what the app did before.
 */
final class Alerts {
    // Kinds: room statuses plus the Airbnb calendar lists.
    static final String CHECKIN = "checkin", CHECKOUT = "checkout", AIRBNB_VAC = "airbnbvac";
    static final String[] KINDS = {Rooms.WAITING, Rooms.VACANT, Rooms.SHOWING, Rooms.OCCUPIED,
            Rooms.LONG_TERM, CHECKIN, CHECKOUT, AIRBNB_VAC};

    // Effects
    static final int TAG = 0, STEADY = 1, PULSE = 2, FLASH = 3, FAST = 4;
    static final String[] EFFECT_NAMES = {"Tag only", "Steady", "Slow pulse", "Flash", "Fast flash"};

    // Vibration
    static final String[] VIBE_NAMES = {"None", "Short", "Long", "Urgent"};
    static final long[][] VIBES = {
            null,
            {0, 200},
            {0, 700},
            {0, 300, 150, 300, 150, 300, 150, 900}
    };

    /** Sound value meaning "the phone's default notification sound". */
    static final String SOUND_DEFAULT = "default";

    private Alerts() {}

    static String title(String k) {
        switch (k) {
            case Rooms.WAITING: return "Waiting to hear back";
            case Rooms.VACANT: return "Vacant room";
            case Rooms.SHOWING: return "Vacant · being shown";
            case Rooms.OCCUPIED: return "Occupied (guest leaving)";
            case Rooms.LONG_TERM: return "Long-term tenant (lease end)";
            case CHECKIN: return "Airbnb check-in";
            case CHECKOUT: return "Airbnb check-out";
            case AIRBNB_VAC: return "Airbnb vacancy";
            default: return k;
        }
    }

    /** What "the date" is for this kind, in the settings wording. */
    static String dateWord(String k) {
        switch (k) {
            case Rooms.WAITING: return "the hear-back date";
            case Rooms.LONG_TERM: return "the lease end";
            case Rooms.OCCUPIED: return "the move-out day";
            case CHECKIN: return "check-in day";
            case CHECKOUT: return "check-out day";
            case AIRBNB_VAC: return "the first empty night";
            default: return "the date";
        }
    }

    // ---- Defaults ----

    private static int defColor(String k) {
        switch (k) {
            case Rooms.WAITING: return 0xFFF59E0B;
            case Rooms.VACANT: return 0xFFE11D48;
            case Rooms.SHOWING: return 0xFF3B82F6;
            case Rooms.OCCUPIED: return 0xFF8B5CF6;
            case Rooms.LONG_TERM: return 0xFF16A34A;
            case CHECKIN: return 0xFF16A34A;
            case CHECKOUT: return 0xFFEA580C;
            case AIRBNB_VAC: return 0xFFE11D48;
            default: return 0xFF6B7280;
        }
    }

    private static int defEffect(String k) {
        switch (k) {
            case Rooms.SHOWING: return PULSE;
            case Rooms.LONG_TERM: return STEADY;
            default: return FLASH;
        }
    }

    /** -1 = always highlight; otherwise highlight when the date is within this many days. */
    private static int defWithin(String k) {
        switch (k) {
            case Rooms.WAITING: return 3;
            case Rooms.OCCUPIED: return 1;
            case Rooms.LONG_TERM: return -1;
            case CHECKIN:
            case CHECKOUT: return 0;
            case AIRBNB_VAC: return 3;
            default: return -1; // vacant, showing
        }
    }

    private static boolean defNotify(String k) {
        return !Rooms.SHOWING.equals(k);
    }

    private static String defDays(String k) {
        switch (k) {
            case Rooms.WAITING: return "3, 1, 0";
            case Rooms.LONG_TERM: return "14, 3";
            case AIRBNB_VAC: return "3, 0";
            default: return "0";
        }
    }

    // ---- Settings ----

    static int color(SharedPreferences p, String k) { return p.getInt("al_" + k + "_color", defColor(k)); }
    static int effect(SharedPreferences p, String k) { return p.getInt("al_" + k + "_effect", defEffect(k)); }
    static int within(SharedPreferences p, String k) {
        // Older settings carried over: the vacancy flash window and room alert days.
        if (AIRBNB_VAC.equals(k) && !p.contains("al_" + k + "_within") && p.contains("vacFlashDays"))
            return p.getInt("vacFlashDays", 3);
        if (Rooms.WAITING.equals(k) && !p.contains("al_" + k + "_within") && p.contains("roomAlertDays"))
            return p.getInt("roomAlertDays", 3);
        return p.getInt("al_" + k + "_within", defWithin(k));
    }
    static boolean notify(SharedPreferences p, String k) { return p.getBoolean("al_" + k + "_notify", defNotify(k)); }
    static String daysText(SharedPreferences p, String k) { return p.getString("al_" + k + "_days", defDays(k)); }
    static boolean overdueDaily(SharedPreferences p, String k) { return p.getBoolean("al_" + k + "_overdue", Rooms.WAITING.equals(k)); }
    static String sound(SharedPreferences p, String k) { return p.getString("al_" + k + "_sound", SOUND_DEFAULT); }
    static String soundName(SharedPreferences p, String k) { return p.getString("al_" + k + "_soundName", "Default sound"); }
    static int vibe(SharedPreferences p, String k) { return Math.max(0, Math.min(3, p.getInt("al_" + k + "_vibe", 1))); }
    static boolean popup(SharedPreferences p, String k) { return p.getBoolean("al_" + k + "_popup", true); }

    static void put(SharedPreferences p, String k, String field, int v) { p.edit().putInt("al_" + k + "_" + field, v).apply(); }
    static void put(SharedPreferences p, String k, String field, boolean v) { p.edit().putBoolean("al_" + k + "_" + field, v).apply(); }
    static void put(SharedPreferences p, String k, String field, String v) { p.edit().putString("al_" + k + "_" + field, v).apply(); }

    static void reset(SharedPreferences p, String k) {
        SharedPreferences.Editor e = p.edit();
        for (String f : new String[]{"color", "effect", "within", "notify", "days", "overdue", "sound", "soundName", "vibe", "popup"}) {
            e.remove("al_" + k + "_" + f);
        }
        e.apply();
    }

    /** "3, 1, 0" → [3, 1, 0]. Anything that isn't a number is skipped. */
    static List<Integer> days(SharedPreferences p, String k) {
        List<Integer> out = new ArrayList<>();
        for (String s : daysText(p, k).split("[^0-9]+")) {
            if (s.isEmpty()) continue;
            try {
                int d = Integer.parseInt(s);
                if (d <= 365 && !out.contains(d)) out.add(d);
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return out;
    }

    /** Should a row of this kind stand out now? daysLeft may be null (no date). */
    static boolean highlight(SharedPreferences p, String k, Long daysLeft) {
        int w = within(p, k);
        if (w < 0) return true;
        return daysLeft != null && daysLeft <= w;
    }

    /** The darker second colour a flashing row alternates to. */
    static int second(int color, int effect) {
        return Look.blend(color, 0xFF000000, effect == PULSE ? 0.45f : 0.6f);
    }
}
