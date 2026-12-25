package com.chinesereader.wear;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

import androidx.wear.tiles.TileService;

import java.util.Calendar;

/** The word reminder: buzz, light the screen and show the next word every few minutes. */
final class Reminders {
    static final String CHANNEL = "words";
    private static final int NOTE_ID = 5;

    private Reminders() { }

    private static PendingIntent alarmIntent(Context c) {
        return PendingIntent.getBroadcast(c, 1, new Intent(c, ReminderReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Sets (or clears) the next reminder from the current settings. */
    static void schedule(Context c) {
        Store st = new Store(c);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = alarmIntent(c);
        am.cancel(pi);
        if (!st.remindersOn() || st.learning().isEmpty()) return;
        long at = nextTime(st, System.currentTimeMillis());
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** Next reminder time, skipping quiet hours. */
    static long nextTime(Store st, long now) {
        long at = now + st.intervalMin() * 60_000L;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at);
        if (quiet(st, cal.get(Calendar.HOUR_OF_DAY))) {
            // jump to the end of quiet hours
            while (quiet(st, cal.get(Calendar.HOUR_OF_DAY))) cal.add(Calendar.HOUR_OF_DAY, 1);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            at = cal.getTimeInMillis();
        }
        return at;
    }

    static boolean quiet(Store st, int hour) {
        int a = st.quietFrom(), b = st.quietTo();
        if (a == b) return false;
        return a < b ? (hour >= a && hour < b) : (hour >= a || hour < b);
    }

    static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Word reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 220, 120, 220});
        nm.createNotificationChannel(ch);
    }

    /** Shows the next word now (called by the alarm, and by "Test reminder"). */
    static void fire(Context c) {
        Store st = new Store(c);
        if (st.learning().isEmpty()) return;
        st.step(1);
        Store.Word w = st.current();
        if (w == null) return;
        ensureChannel(c);
        Intent open = new Intent(c, MainActivity.class).putExtra("fromReminder", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(w.w)
                .setContentText(w.p + (w.e.isEmpty() ? "" : " · " + w.e))
                .setStyle(new Notification.BigTextStyle().bigText(w.p + "\n" + w.e))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setTimeoutAfter(Math.max(1, st.intervalMin() - 1) * 60_000L)
                .build();
        c.getSystemService(NotificationManager.class).notify(NOTE_ID, n);
        if (st.wakeScreen()) flash(c);
        try { TileService.getUpdater(c).requestUpdate(WordTile.class); } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void flash(Context c) {
        try {
            PowerManager pm = c.getSystemService(PowerManager.class);
            PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                    | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "cr:word");
            wl.acquire(4000);
        } catch (Exception ignored) { }
    }
}
