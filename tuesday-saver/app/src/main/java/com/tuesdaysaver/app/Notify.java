package com.tuesdaysaver.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** Only speaks up when something needs you. */
final class Notify {
    private Notify() { }

    static boolean allowed(Context c) {
        return (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                && c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    /** far = it happened on the other phone, so its screenshots are there too. */
    static void problem(Context c, String text, boolean far) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("problems", "Needs you", NotificationManager.IMPORTANCE_HIGH));
        Intent i = new Intent(c, far ? MainActivity.class : ShotsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification n = new Notification.Builder(c, "problems")
                .setSmallIcon(R.drawable.ic_small)
                .setContentTitle(far ? "Spare phone: T-Mobile Tuesday needs you" : "T-Mobile Tuesday needs you")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + (far ? "" : "\nTap to see the screenshots.")))
                .setContentIntent(PendingIntent.getActivity(c, far ? 21 : 20, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build();
        try { m.notify(far ? 2 : 1, n); } catch (RuntimeException ignored) { }
    }

    static void clear(Context c, boolean far) { c.getSystemService(NotificationManager.class).cancel(far ? 2 : 1); }
}
