package com.blackhole.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Recordings on their way to becoming points. A recording is deleted only once its points are saved. */
final class Inbox {
    private static final ExecutorService work = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    static volatile String lastError = "";

    private Inbox() { }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "waiting");
        d.mkdirs();
        return d;
    }

    private static File[] files(Context c) {
        File[] f = dir(c).listFiles((d, n) -> n.startsWith("rec_") && n.endsWith(".wav"));
        if (f == null) return new File[0];
        Arrays.sort(f);
        return f;
    }

    static int waiting(Context c) { return files(c).length; }

    /** Works through everything waiting. quiet = don't complain if it still can't. */
    static void run(Context ctx, boolean quiet) {
        Context c = ctx.getApplicationContext();
        if (files(c).length == 0) return;
        work.execute(() -> {
            String key = Look.key(c);
            if (key.isEmpty()) return;
            for (File f : files(c)) {
                try {
                    String said = Groq.transcribe(f, key, Look.get(c).getBoolean("english", true),
                            Look.get(c).getString("vocab", ""));
                    List<Tasks.Task> pts = said.trim().length() < 2 ? List.of() : Brain.points(c, said, key);
                    if (!pts.isEmpty()) Tasks.add(c, pts);
                    f.delete();
                    lastError = "";
                    main.post(() -> show(c, pts));
                } catch (IOException | RuntimeException e) {
                    String m = e instanceof java.net.UnknownHostException ? "No internet" : String.valueOf(e.getMessage());
                    lastError = m;
                    if (!quiet) main.post(() -> Toast.makeText(c, "Recording kept. " + m
                            + ". It will try again next time.", Toast.LENGTH_LONG).show());
                    if (!String.valueOf(m).startsWith("Groq error")) return;   // offline or limit: the rest can wait too
                }
            }
        });
    }

    private static void show(Context c, List<Tasks.Task> pts) {
        if (pts.isEmpty()) {
            Toast.makeText(c, "Didn't hear anything to add", Toast.LENGTH_SHORT).show();
        } else if (BtnService.instance != null) {
            BtnService.instance.showCard(pts);
        } else {
            Toast.makeText(c, "Added " + pts.size() + (pts.size() == 1 ? " point" : " points"), Toast.LENGTH_SHORT).show();
        }
    }
}
