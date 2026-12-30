package com.blackhole.app;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;

import java.text.DateFormat;
import java.util.Date;

/** Is the floating button really running, and if it stopped, why. */
final class Health {
    static final int RUNNING = 0, STARTING = 1, OFF = 2, STUCK = 3;
    private static boolean installed;

    private Health() { }

    static int state(Context c) {
        if (BtnService.instance != null) return RUNNING;
        if (!BtnService.enabled(c)) return OFF;
        // the phone needs a moment to start it after the app itself has just started
        return SystemClock.uptimeMillis() - Process.getStartUptimeMillis() < 4000 ? STARTING : STUCK;
    }

    /** Remembers what went wrong if the app ever crashes, then lets Android handle it as usual. */
    static synchronized void watch(Context ctx) {
        if (installed) return;
        installed = true;
        Context c = ctx.getApplicationContext();
        Thread.UncaughtExceptionHandler usual = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                Throwable root = e;
                while (root.getCause() != null && root.getCause() != root) root = root.getCause();
                StringBuilder s = new StringBuilder(String.valueOf(root));
                int n = 0;
                for (StackTraceElement x : root.getStackTrace()) {
                    if (n >= 2 && !x.getClassName().startsWith("com.blackhole")) continue;
                    s.append("\n  ").append(x.getFileName()).append(':').append(x.getLineNumber()).append(' ').append(x.getMethodName());
                    if (++n >= 7) break;
                }
                prefs(c).edit().putString("crash", s.toString()).putLong("at", System.currentTimeMillis())
                        .putString("version", Updater.versionName(c)).commit();
            } catch (Throwable ignored) { }
            if (usual != null) usual.uncaughtException(t, e);
        });
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("health", Context.MODE_PRIVATE); }

    private static String when(long t) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(t));
    }

    /** The last few times the app was stopped, newest first, in plain words. Empty when nothing is known. */
    static String why(Context c) {
        StringBuilder s = new StringBuilder();
        try {
            int n = 0;
            for (ApplicationExitInfo x : c.getSystemService(ActivityManager.class).getHistoricalProcessExitReasons(null, 0, 10)) {
                String r;
                switch (x.getReason()) {
                    case ApplicationExitInfo.REASON_CRASH: r = "it crashed"; break;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE: r = "it crashed (graphics or system part)"; break;
                    case ApplicationExitInfo.REASON_ANR: r = "it stopped responding"; break;
                    case ApplicationExitInfo.REASON_LOW_MEMORY: r = "the phone ran low on memory"; break;
                    case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: r = "the phone said it used too much power or memory"; break;
                    case ApplicationExitInfo.REASON_USER_REQUESTED: r = "it was force stopped or cleared"; break;
                    case ApplicationExitInfo.REASON_USER_STOPPED: r = "it was stopped by you or the phone"; break;
                    case ApplicationExitInfo.REASON_PERMISSION_CHANGE: r = "a permission changed"; break;
                    default: r = "stopped by the phone (code " + x.getReason() + ")";
                }
                if (n > 0) s.append('\n');
                s.append(when(x.getTimestamp())).append(": ").append(r);
                String d = x.getDescription();
                if (d != null && !d.isEmpty()) s.append(" [").append(d.length() > 70 ? d.substring(0, 70) : d).append(']');
                if (++n >= 3) break;
            }
        } catch (RuntimeException ignored) { }
        String crash = prefs(c).getString("crash", "");
        if (!crash.isEmpty()) {
            if (s.length() > 0) s.append("\n\n");
            s.append("Last crash, ").append(when(prefs(c).getLong("at", 0))).append(", version ")
                    .append(prefs(c).getString("version", "?")).append(":\n").append(crash);
        }
        return s.toString();
    }
}
