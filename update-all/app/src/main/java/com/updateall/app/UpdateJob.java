package com.updateall.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Background work: regular checks, automatic installs while the phone is idle, and widget taps. */
public class UpdateJob extends JobService {
    private static final int CHECK = 1, IDLE_INSTALL = 2, NOW = 3;
    private static final long HOUR = 3600_000L;

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    /** Sets up the regular jobs; leaves ones that are already waiting alone. */
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        JobInfo old = js.getPendingJob(CHECK);
        if (old == null || old.getIntervalMillis() != 6 * HOUR) {
            js.schedule(job(c, CHECK).setPeriodic(6 * HOUR).setPersisted(true).build());
        }
        // Idle only, so an app never restarts while it's being used.
        if (!Apps.auto(c)) js.cancel(IDLE_INSTALL);
        else if (js.getPendingJob(IDLE_INSTALL) == null) {
            js.schedule(job(c, IDLE_INSTALL).setPeriodic(4 * HOUR).setRequiresDeviceIdle(true)
                    .setPersisted(true).build());
        }
    }

    static void now(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.schedule(job(c, NOW).setExpedited(true).build()) != JobScheduler.RESULT_SUCCESS) {
            js.schedule(job(c, NOW).build());
        }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            Engine.run(this, p.getJobId() != CHECK, null, false);
            if (p.getJobId() != CHECK) tell();
            jobFinished(p, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }

    private void tell() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!Apps.needsOk(this)) { nm.cancel(1); return; }
        nm.createNotificationChannel(new NotificationChannel("ok", "Updates that need your OK",
                NotificationManager.IMPORTANCE_DEFAULT));
        int n = Apps.updates(this);
        nm.notify(1, new Notification.Builder(this, "ok")
                .setSmallIcon(R.drawable.ic_small)
                .setContentTitle(n == 1 ? "1 app update needs your OK" : n + " app updates need your OK")
                .setContentText("Tap to finish. Starting Shizuku makes this automatic.")
                .setContentIntent(PendingIntent.getActivity(this, 4, MainActivity.updateAllIntent(this),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).setOnlyAlertOnce(true).build());
    }
}
