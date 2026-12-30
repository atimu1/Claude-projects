package com.tuesdaysaver.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        Intent i = new Intent(c, MainActivity.class).putExtra("tab", far ? MainActivity.PERKS : MainActivity.SHOTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification n = new Notification.Builder(c, "problems")
                .setSmallIcon(R.drawable.ic_small)
                .setContentTitle(far ? "Spare phone: T-Mobile Tuesday needs you" : "T-Mobile Tuesday needs you")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + (far ? "" : "\nTap to see the screenshots.")))
                .setContentIntent(PendingIntent.getActivity(c, far ? 21 : 20, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build();
        try { m.notify(far ? 2 : 1, n); } catch (RuntimeException ignored) { }
    }

    /** Asks about each new choice once, with the options as buttons. Fetches the spare phone's picture, so off the main thread for far. */
    static void choices(Context c, List<Choice> all, boolean far) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("choices", "Which one to save", NotificationManager.IMPORTANCE_HIGH));
        Store s = new Store(c);
        String week = Store.week() + (far ? "far:" : ":");
        Set<String> told = s.told(), keep = new HashSet<>();
        for (String t : told) if (t.startsWith(Store.week().toString())) keep.add(t);
        for (Choice k : all) {
            int id = k.id().hashCode() ^ (far ? 77 : 7);
            if (!k.waiting) { m.cancel("choice", id); keep.remove(week + k.id()); continue; }
            if (!keep.add(week + k.id())) continue;
            String text = k.from.isEmpty() ? String.join(" or ", k.options) : k.from + "\n" + String.join(" or ", k.options);
            Notification.Builder b = new Notification.Builder(c, "choices")
                    .setSmallIcon(R.drawable.ic_small)
                    .setContentTitle((far ? "Spare phone: " : "") + k.question)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, id, new Intent(c, MainActivity.class).putExtra("tab", MainActivity.CHOICES)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            for (int i = 0; i < Math.min(3, k.options.size()) && k.options.size() <= 3; i++) {
                Intent pick = new Intent(c, Pick.class).putExtra("id", k.id()).putExtra("pick", k.options.get(i)).putExtra("far", far).putExtra("note", id);
                b.addAction(new Notification.Action.Builder(null, k.options.get(i),
                        PendingIntent.getBroadcast(c, id * 31 + i, pick, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
            }
            try {
                Bitmap pic = null;
                BitmapFactory.Options half = new BitmapFactory.Options();
                half.inSampleSize = 2;
                if (far) {
                    byte[] j = Link.shot(c, k.shot);
                    if (j != null) pic = BitmapFactory.decodeByteArray(j, 0, j.length, half);
                } else {
                    File f = Shots.find(c, k.shot);
                    if (f != null) pic = BitmapFactory.decodeFile(f.getPath(), half);
                }
                if (pic != null) b.setStyle(new Notification.BigPictureStyle().bigPicture(pic).setSummaryText(text));
                m.notify("choice", id, b.build());
            } catch (RuntimeException ignored) { }
        }
        s.told(keep);
    }

    static void clear(Context c, boolean far) { c.getSystemService(NotificationManager.class).cancel(far ? 2 : 1); }
}
