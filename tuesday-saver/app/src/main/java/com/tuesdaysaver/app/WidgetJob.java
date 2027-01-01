package com.tuesdaysaver.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;

/**
 * Keeps the widget fresh. Android groups this with other work and skips it without a connection, where the
 * widget's own timer woke the phone up just for this every half hour.
 */
public class WidgetJob extends JobService {
    private static final int ID = 77;
    private static final long EVERY = 60 * 60000L;

    static void plan(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        JobInfo old = js.getPendingJob(ID);
        if (old != null && old.getIntervalMillis() == EVERY) return;
        try {
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, WidgetJob.class)).setPeriodic(EVERY)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        } catch (RuntimeException ignored) { }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        int[] ids = AppWidgetManager.getInstance(this).getAppWidgetIds(new ComponentName(this, TuesdayWidget.class));
        if (ids == null || ids.length == 0) {   // the widget was removed
            getSystemService(JobScheduler.class).cancel(ID);
            return false;
        }
        new Thread(() -> {
            try {
                if (Saver.on == null) Link.poll(this);   // otherwise Saver already does
                News.refresh(this, false);
                TuesdayWidget.redraw(this);
            } catch (RuntimeException ignored) {
            } finally {
                jobFinished(p, false);
            }
        }, "widget-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
