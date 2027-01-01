package com.blackhole.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Every half hour, grouped with the phone's other work: is the button still running? Takes no time when it is. */
public class RepairJob extends JobService {
    private static final int ID = 7;
    private static final long EVERY = 30 * 60_000L;

    static void plan(Context c) {
        if (!Repair.allowed(c)) return;
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(ID) != null) return;
        try {
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, RepairJob.class)).setPeriodic(EVERY).build());
        } catch (RuntimeException ignored) { }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        return Repair.start(this, () -> jobFinished(p, false));
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
