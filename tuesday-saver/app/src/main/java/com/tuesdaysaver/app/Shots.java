package com.tuesdaysaver.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.SystemClock;
import android.view.Display;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Pictures of each step. Private to this app; last week's go when a new week's first run starts. */
final class Shots {
    private static final int MOST = 260;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static long last;

    private Shots() { }

    private static File root(Context c) { return new File(c.getFilesDir(), "shots"); }

    /** Oldest first. */
    static List<File> list(Context c) {
        List<File> out = new ArrayList<>();
        File[] weeks = root(c).listFiles();
        if (weeks != null) for (File w : weeks) {
            File[] f = w.listFiles((d, n) -> n.endsWith(".jpg"));
            if (f != null) out.addAll(Arrays.asList(f));
        }
        out.sort((a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    static String caption(File f) {
        String n = f.getName().replace(".jpg", "");
        return n.length() > 13 ? n.substring(4, 6) + ":" + n.substring(6, 8) + ":" + n.substring(8, 10) + "  " + n.substring(11) : n;
    }

    /** File name of the newest picture of a choice, or "". */
    static String lastChoice(Context c) {
        String n = "";
        for (File f : list(c)) if (f.getName().contains("CHOICE")) n = f.getName();
        return n;
    }

    static File find(Context c, String name) {
        for (File f : list(c)) if (f.getName().equals(name)) return f;
        return null;
    }

    /** The problems, in words, oldest first. */
    static List<String> snags(Context c) {
        List<String> out = new ArrayList<>();
        for (File f : list(c)) if (snag(f)) out.add(caption(f).replace("SNAG ", ""));
        return out;
    }

    static boolean snag(File f) { return f.getName().contains("SNAG"); }

    /** Clears every week but this one. */
    static void newWeek(Context c, LocalDate week) {
        File[] weeks = root(c).listFiles();
        if (weeks != null) for (File w : weeks) if (!w.getName().equals(week.toString())) wipe(w);
    }

    static void clear(Context c) {
        File[] weeks = root(c).listFiles();
        if (weeks != null) for (File w : weeks) wipe(w);
    }

    private static void wipe(File dir) {
        File[] f = dir.listFiles();
        if (f != null) for (File x : f) x.delete();
        dir.delete();
    }

    /** Blocking, off the main thread; at most a couple of seconds. A missed picture never stops a run. */
    static synchronized void take(AccessibilityService s, LocalDate week, String what) {
        long gap = Build.VERSION.SDK_INT >= 34 ? 400 : 1100, wait = last + gap - SystemClock.elapsedRealtime();
        if (wait > 0) SystemClock.sleep(wait);
        last = SystemClock.elapsedRealtime();
        File dir = new File(root(s), week.toString());
        int have = list(s).size();
        if (have >= MOST) return;
        dir.mkdirs();
        String name = String.format(Locale.US, "%03d_%s_%s.jpg", have + 1, LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss")),
                Rules.clip(what.replaceAll("[^A-Za-z0-9 -]", " ").replaceAll(" +", " "), 60).replace("…", "").trim());
        CountDownLatch done = new CountDownLatch(1);
        try {
            s.takeScreenshot(Display.DEFAULT_DISPLAY, WORK, new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult r) {
                    try (HardwareBuffer hb = r.getHardwareBuffer()) {
                        if (!what.startsWith("CHOICE")) done.countDown();   // the picture is taken; saving it needn't hold things up
                        Bitmap b = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        if (b != null) save(b, new File(dir, name), what);
                        done.countDown();
                    } catch (Exception ignored) { }
                }
                @Override public void onFailure(int code) { done.countDown(); }
            });
            done.await(2500, TimeUnit.MILLISECONDS);
        } catch (RuntimeException | InterruptedException ignored) { }
    }

    private static void save(Bitmap hard, File f, String what) throws Exception {
        Bitmap soft = hard.copy(Bitmap.Config.ARGB_8888, false);
        float k = Math.min(1, 720f / Math.min(soft.getWidth(), soft.getHeight()));
        int w = Math.round(soft.getWidth() * k), h = Math.round(soft.getHeight() * k), bar = 44;
        Bitmap out = Bitmap.createBitmap(w, h + bar, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(soft, null, new android.graphics.Rect(0, 0, w, h), p);
        p.setColor(what.contains("SNAG") ? 0xFFFF7B72 : 0xFFFFFFFF);
        p.setTextSize(24);
        c.drawText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "  " + Rules.clip(what, 48), 12, h + 31, p);
        try (FileOutputStream o = new FileOutputStream(f)) { out.compress(Bitmap.CompressFormat.JPEG, 72, o); }
        soft.recycle();
        out.recycle();
    }
}
