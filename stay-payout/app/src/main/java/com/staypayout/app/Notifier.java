package com.staypayout.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Phone notifications for everything with a date: rooms you track and the Airbnb calendar.
 * Each kind of alert has its own days, sound, vibration and pop-up (set on the Widget tab).
 * Each step is sent once; overdue "hear back" dates once a day. A paired watch shows them too.
 */
final class Notifier {
    private Notifier() {}

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Looks at everything and sends what's due. Safe to call often. */
    static synchronized void check(Context c, boolean fromBackground) {
        if (!allowed(c)) return;
        SharedPreferences p = Calc.prefs(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;

        Set<String> sent = new HashSet<>(p.getStringSet("notified", new HashSet<>()));
        LocalDate today = LocalDate.now();

        // Rooms you track
        for (Rooms.Room r : Rooms.all(p)) {
            String k = r.status == null ? "" : r.status;
            if (k.isEmpty() || r.date == null) continue;
            if (Rooms.WAITING.equals(k) && !r.remind) continue;
            String title = roomTitle(k, r, Rooms.daysLeft(r));
            maybe(c, nm, p, sent, k, r.id, r.date, title, r.note != null && !r.note.isEmpty() ? r.note : Rooms.summary(r), 1);
        }
        // Airbnb check-ins and check-outs
        if (!Cal.listings(p).isEmpty()) {
            int look = Math.max(maxDays(p, Alerts.CHECKIN), maxDays(p, Alerts.CHECKOUT));
            for (Cal.Event e : Cal.upcoming(p, look)) {
                if (Cal.isDone(p, e.key())) continue;
                String k = e.checkIn ? Alerts.CHECKIN : Alerts.CHECKOUT;
                String title = (e.checkIn ? "Check-in " : "Check-out ") + Cal.day(e.date).toLowerCase() + ": " + e.listingName;
                String body = e.b.code.isEmpty() ? e.listingName : e.listingName + " · " + e.b.code;
                maybe(c, nm, p, sent, k, e.key(), e.date, title, body, 2);
            }
            for (Cal.Vacancy v : Cal.vacancies(p, maxDays(p, Alerts.AIRBNB_VAC))) {
                String title = v.now ? v.listingName + " is vacant tonight" : v.listingName + " vacant from " + Cal.day(v.from);
                maybe(c, nm, p, sent, Alerts.AIRBNB_VAC, "vac:" + v.listingName, v.from, title, Cal.vacancyText(v), 3);
            }
        }
        if (sent.size() > 600) sent.clear(); // keep the memory of sent alerts from growing forever
        p.edit().putStringSet("notified", sent).apply();
    }

    private static int maxDays(SharedPreferences p, String k) {
        int m = 0;
        for (int d : Alerts.days(p, k)) m = Math.max(m, d);
        return m;
    }

    private static String roomTitle(String k, Rooms.Room r, Long d) {
        String when = d == null ? "" : d < 0 ? "Overdue" : d == 0 ? "Today" : d == 1 ? "Tomorrow" : "In " + d + " days";
        switch (k) {
            case Rooms.WAITING: return when + ": hear back from " + r.name;
            case Rooms.LONG_TERM: return r.name + ": lease ends " + Cal.day(r.date);
            case Rooms.OCCUPIED: return r.name + ": guest leaves " + Cal.day(r.date);
            default: return r.name + ": " + Rooms.label(k) + " · " + Cal.day(r.date);
        }
    }

    /** Sends one notification if today is one of this kind's chosen days and it wasn't sent yet. */
    private static void maybe(Context c, NotificationManager nm, SharedPreferences p, Set<String> sent,
                              String kind, String id, LocalDate date, String title, String body, int tab) {
        if (!Alerts.notify(p, kind)) return;
        long d = ChronoUnit.DAYS.between(LocalDate.now(), date);
        String stage = null;
        if (d >= 0 && Alerts.days(p, kind).contains((int) d)) stage = "d" + d;
        else if (d < 0 && Alerts.overdueDaily(p, kind)) stage = "over-" + LocalDate.now();
        if (stage == null) return;
        String key = id + "|" + kind + "|" + stage + "|" + date;
        if (sent.contains(key)) return;
        sent.add(key);
        post(c, nm, p, kind, (id + kind).hashCode(), title, body, tab);
    }

    /** The channel for this kind's current sound/vibration/pop-up; old ones are removed. */
    static String channel(Context c, NotificationManager nm, SharedPreferences p, String kind) {
        String sound = Alerts.sound(p, kind);
        int vibe = Alerts.vibe(p, kind);
        boolean popup = Alerts.popup(p, kind);
        String id = "al_" + kind + "_" + Integer.toHexString((sound + "|" + vibe + "|" + popup).hashCode());
        for (NotificationChannel ch : nm.getNotificationChannels()) {
            String cid = ch.getId();
            if ((cid.startsWith("al_" + kind + "_") && !cid.equals(id)) || cid.equals("rooms")) {
                nm.deleteNotificationChannel(cid);
            }
        }
        if (nm.getNotificationChannel(id) != null) return id;
        NotificationChannel ch = new NotificationChannel(id, Alerts.title(kind),
                popup ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT);
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        if (sound.isEmpty()) ch.setSound(null, null);
        else if (SOUND_IS_DEFAULT(sound)) ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), aa);
        else ch.setSound(Uri.parse(sound), aa);
        long[] pattern = Alerts.VIBES[vibe];
        ch.enableVibration(pattern != null);
        if (pattern != null) ch.setVibrationPattern(pattern);
        nm.createNotificationChannel(ch);
        return id;
    }

    private static boolean SOUND_IS_DEFAULT(String s) { return Alerts.SOUND_DEFAULT.equals(s); }

    static void post(Context c, NotificationManager nm, SharedPreferences p, String kind, int nid,
                     String title, String body, int tab) {
        String ch = channel(c, nm, p, kind);
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 500 + tab, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent talk = new Intent(c, RecordActivity.class).putExtra(RecordActivity.EXTRA_AUTO, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pt = PendingIntent.getActivity(c, 510, talk,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, ch)
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(Alerts.color(p, kind))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "Give an update", pt).build())
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        nm.notify(nid, n);
    }

    /** A sample notification so you can hear and see a kind's settings. */
    static void test(Context c, String kind) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !allowed(c)) return;
        SharedPreferences p = Calc.prefs(c);
        post(c, nm, p, kind, 9999, "Test: " + Alerts.title(kind), "This is how this alert will sound and look.", 4);
    }

    @SuppressWarnings("unused")
    private static List<Integer> unused() { return null; }
}
