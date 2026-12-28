package com.blackhole.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Runs only while you are recording. Android lets an app use the microphone over other apps
 * only while it shows a notification like this one.
 */
public class MicService extends Service {
    private static final String CHANNEL = "mic";

    private static volatile boolean wanted, up;

    static void start(Context c) {
        wanted = true;
        try {
            c.startForegroundService(new Intent(c, MicService.class));
        } catch (RuntimeException ignored) {
            // Recording still works on many phones without it.
        }
    }

    static void stop(Context c) {
        wanted = false;
        if (!up) return;   // still starting: it stops itself as soon as it has
        try {
            c.stopService(new Intent(c, MicService.class));
        } catch (RuntimeException ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Recording",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Black Hole is listening")
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(1, n);
            }
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        up = true;
        if (!wanted) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        up = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
