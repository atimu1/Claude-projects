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
import android.os.Build;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Phone notifications for rooms that need you: a "hear back by" date coming up or passed,
 * a lease ending soon. Each step is sent once; overdue ones once a day. Notifications also
 * reach a paired smartwatch through its phone app.
 */
final class Notifier {
    private static final String CHANNEL = "rooms";

    private Notifier() {}

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Looks at every room and sends what's due. Safe to call often. */
    static synchronized void check(Context c, boolean fromBackground) {
        if (!allowed(c)) return;
        SharedPreferences p = Calc.prefs(c);
        if (!p.getBoolean("notifyRooms", true)) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Room alerts",
                NotificationManager.IMPORTANCE_HIGH));

        Set<String> sent = new HashSet<>(p.getStringSet("notified", new HashSet<>()));
        int alertDays = Rooms.alertDays(p);
        String today = LocalDate.now().toString();
        for (Rooms.Room r : Rooms.all(p)) {
            if (r.date == null) continue;
            long d = Rooms.daysLeft(r);
            String stage = null, title = null;
            if (Rooms.WAITING.equals(r.status) && r.remind) {
                if (d < 0) { stage = "overdue-" + today; title = "Overdue: hear back from " + r.name; }
                else if (d == 0) { stage = "due"; title = "Today: hear back from " + r.name; }
                else if (d == 1) { stage = "1day"; title = "Tomorrow: hear back from " + r.name; }
                else if (d <= alertDays) { stage = "soon"; title = d + " days left to hear back from " + r.name; }
            } else if (Rooms.LONG_TERM.equals(r.status)) {
                if (d >= 0 && d <= 3) { stage = "lease3"; title = r.name + ": lease ends " + Cal.day(r.date); }
                else if (d > 3 && d <= 14) { stage = "lease14"; title = r.name + ": lease ends in " + d + " days"; }
            } else if (Rooms.OCCUPIED.equals(r.status) || Rooms.VACANT.equals(r.status) || Rooms.SHOWING.equals(r.status)) {
                if (d == 0) { stage = "day"; title = r.name + ": " + (Rooms.OCCUPIED.equals(r.status) ? "moving out today" : "available today"); }
            }
            if (stage == null) continue;
            String key = r.id + "|" + stage + "|" + r.date;
            if (sent.contains(key)) continue;
            sent.add(key);
            post(c, nm, r, title);
        }
        // Keep the memory of sent alerts from growing forever.
        if (sent.size() > 400) sent.clear();
        p.edit().putStringSet("notified", sent).apply();
    }

    private static void post(Context c, NotificationManager nm, Rooms.Room r, String title) {
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, 1)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 500, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent talk = new Intent(c, RecordActivity.class).putExtra(RecordActivity.EXTRA_AUTO, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pt = PendingIntent.getActivity(c, 501, talk,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String body = r.note != null && !r.note.isEmpty() ? r.note : Rooms.summary(r);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "Give an update", pt).build())
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        nm.notify(r.id.hashCode(), n);
    }
}
