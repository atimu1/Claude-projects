package com.staypayout.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Re-reads the Airbnb calendars about every 2 hours and redraws the widget. */
public class SyncJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(ID) != null) return;
        JobInfo job = new JobInfo.Builder(ID, new ComponentName(c, SyncJob.class))
                .setPeriodic(2 * 60 * 60 * 1000L)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                Cal.sync(this);
            } catch (RuntimeException ignored) {
                // a bad calendar must never crash the app
            }
            PayoutWidget.updateAll(this);
            try {
                Notifier.check(this, true);
            } catch (RuntimeException ignored) {
                // never let an alert problem stop the sync
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
