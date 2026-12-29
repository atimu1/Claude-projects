package com.fanswitch.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PersistableBundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Does the talking for the widget and shortcuts, so a tap finishes even with the app closed. */
public class FanJob extends JobService {
    private static final long LATE = 45000;

    /** id = "" only refreshes. No network condition: a tap must fail now, not run hours later. */
    static void start(Context c, String id, boolean on) {
        PersistableBundle x = new PersistableBundle();
        x.putString("id", id);
        x.putBoolean("on", on);
        x.putLong("at", System.currentTimeMillis());
        int n = id.isEmpty() ? 1 : 100 + (id.hashCode() & 0xFFFFF);
        JobInfo.Builder b = new JobInfo.Builder(n, new ComponentName(c, FanJob.class)).setExtras(x);
        JobScheduler js = c.getSystemService(JobScheduler.class);
        int ok = JobScheduler.RESULT_FAILURE;
        try { ok = js.schedule(b.setExpedited(true).build()); } catch (RuntimeException ignored) { }
        if (ok != JobScheduler.RESULT_SUCCESS) {
            try { ok = js.schedule(b.setExpedited(false).setMinimumLatency(0).setOverrideDeadline(1000).build()); } catch (RuntimeException ignored) { }
        }
        if (ok != JobScheduler.RESULT_SUCCESS && !id.isEmpty()) Fans.giveUp(c, Fans.one(id));
    }

    private static List<String> ids(JobParameters p) {
        String id = p.getExtras().getString("id", "");
        return id.isEmpty() ? new ArrayList<>() : Collections.singletonList(id);
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        List<String> ids = ids(p);
        if (!ids.isEmpty() && System.currentTimeMillis() - p.getExtras().getLong("at") > LATE) {
            Fans.giveUp(this, ids);
            return false;
        }
        new Thread(() -> {
            Fans.run(getApplicationContext(), ids, p.getExtras().getBoolean("on"));
            jobFinished(p, false);
        }, "fan-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
