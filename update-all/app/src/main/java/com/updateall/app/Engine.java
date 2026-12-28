package com.updateall.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Checks every app on GitHub and installs the newer ones, one after another. */
final class Engine {
    private static final AtomicBoolean busy = new AtomicBoolean();
    /** Answers from Android's installer, by session. */
    static final Map<Integer, BlockingQueue<Intent>> answers = new ConcurrentHashMap<>();
    /** The app's screen while it is showing, needed for Android's own "Update?" box. */
    static volatile Activity screen;
    static volatile Runnable listener;
    static volatile String status = "";

    private static final String NEEDS_OK = "Needs your OK: open Update All and tap Update all";

    private Engine() {}

    static boolean running() { return busy.get(); }

    /**
     * Blocking. install=false only checks. only=null means every installed app; naming one also
     * installs it if it's missing. fromScreen: the user is looking, so boxes may pop up.
     */
    static void run(Context any, boolean install, String only, boolean fromScreen) {
        Context c = any.getApplicationContext();
        if (!busy.compareAndSet(false, true)) return;
        try {
            say(c, "Checking…");
            Apps.refresh(c);
            List<Apps.App> apps = Apps.list(c);
            boolean reached = checkAll(c, apps);
            if (install) installAll(c, apps, only, fromScreen);
            else if (Apps.updates(c) == 0) Apps.prefs(c).edit().putBoolean("needs_ok", false).apply();
            if (!reached) Apps.prefs(c).edit().putBoolean("offline", true).apply();
        } finally {
            busy.set(false);
            say(c, "");
        }
    }

    private static boolean checkAll(Context c, List<Apps.App> apps) {
        ExecutorService pool = Executors.newFixedThreadPool(5);
        List<Future<Long>> got = new ArrayList<>();
        for (Apps.App a : apps) got.add(pool.submit(() -> latest(a)));
        SharedPreferences.Editor e = Apps.prefs(c).edit();
        boolean any = false;
        for (int i = 0; i < apps.size(); i++) {
            try {
                e.putLong("latest_" + apps.get(i).pkg, got.get(i).get());
                any = true;
            } catch (Exception ignored) { }  // keep what the last check found
        }
        pool.shutdown();
        if (any) e.putLong("checked", System.currentTimeMillis()).putBoolean("offline", false);
        e.apply();
        return any;
    }

    private static long latest(Apps.App a) throws IOException {
        HttpURLConnection h = open(a.url("version.txt"));
        try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream()))) {
            return Long.parseLong(r.readLine().trim());
        } finally {
            h.disconnect();
        }
    }

    private static void installAll(Context c, List<Apps.App> apps, String only, boolean fromScreen) {
        List<Apps.App> todo = new ArrayList<>();
        for (Apps.App a : apps) {
            boolean wanted = only == null ? Apps.hasUpdate(c, a.pkg)
                    : only.equals(a.pkg) && Apps.latest(c, a.pkg) > Apps.installed(c, a.pkg);
            if (wanted) todo.add(a);
        }
        boolean shizuku = !todo.isEmpty() && Shell.state(c, 3000) == Shell.State.READY;
        boolean needsOk = false;
        for (int i = 0; i < todo.size(); i++) {
            Apps.App a = todo.get(i);
            String where = Apps.label(c, a) + (todo.size() > 1 ? " (" + (i + 1) + " of " + todo.size() + ")" : "");
            String problem;
            try {
                problem = one(c, a, where, shizuku, fromScreen);
            } catch (IOException e) {
                problem = "Download failed. Try again.";
            } catch (RuntimeException e) {
                problem = "Didn't install: " + e.getMessage();
            }
            if (NEEDS_OK.equals(problem)) needsOk = true;
            Apps.prefs(c).edit().putString("msg_" + a.pkg, problem == null ? "" : problem).commit();
        }
        Apps.prefs(c).edit().putBoolean("needs_ok", needsOk).commit();
    }

    /** Returns null when it worked, otherwise what to tell the user. */
    private static String one(Context c, Apps.App a, String where, boolean shizuku, boolean fromScreen)
            throws IOException {
        // In the background Android only stays quiet for apps this app installed last time.
        if (!shizuku && !fromScreen && !mine(c, a.pkg)) return NEEDS_OK;
        if (!shizuku && !c.getPackageManager().canRequestPackageInstalls()) {
            return "Turn on \"Allow installs\" under Setup first";
        }
        File f = new File(c.getCacheDir(), "update.apk");
        try {
            say(c, "Downloading " + where);
            download(a.url(a.apk), f);
            PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            if (i == null || !a.pkg.equals(i.packageName)) return "The download isn't right. Try again later.";
            if (i.getLongVersionCode() <= Apps.installed(c, a.pkg)) return "Still being published. Try again soon.";
            say(c, "Installing " + where);
            // If Shizuku's way is refused, fall through to Android's normal installer.
            if (shizuku) {
                String said = Shell.install(c, f);
                if (said == null) return null;
                if (!c.getPackageManager().canRequestPackageInstalls()) return said;
            }
            return session(c, a, f, fromScreen);
        } finally {
            f.delete();
        }
    }

    private static boolean mine(Context c, String pkg) {
        try {
            return c.getPackageName().equals(
                    c.getPackageManager().getInstallSourceInfo(pkg).getInstallingPackageName());
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static String session(Context c, Apps.App a, File f, boolean fromScreen) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(a.pkg);
        sp.setSize(f.length());
        sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(sp);
        BlockingQueue<Intent> q = new LinkedBlockingQueue<>();
        answers.put(id, q);
        boolean done = false;
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                copy(in, out);
                s.fsync(out);
            }
            Intent back = new Intent(c, Receiver.class).setAction(Receiver.INSTALL_STATUS);
            s.commit(PendingIntent.getBroadcast(c, id, back,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
            while (true) {
                Intent r = q.poll(3, TimeUnit.MINUTES);
                if (r == null) return "Didn't finish. Try again.";
                int st = r.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (st == PackageInstaller.STATUS_SUCCESS) { done = true; return null; }
                if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Activity on = fromScreen ? waitForScreen() : null;
                    Intent box = r.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (on == null || box == null) return NEEDS_OK;
                    say(c, "Tap Update for " + a.name);
                    on.runOnUiThread(() -> on.startActivity(box));
                    continue;
                }
                done = true;
                if (st == PackageInstaller.STATUS_FAILURE_ABORTED) return "Skipped";
                String why = r.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                return "Didn't install" + (why == null ? "" : ": " + why);
            }
        } catch (InterruptedException e) {
            return "Stopped. Try again.";
        } finally {
            answers.remove(id);
            if (!done) try { pi.abandonSession(id); } catch (RuntimeException ignored) { }
        }
    }

    /** The screen can be hidden for a moment while the previous app's box closes. */
    private static Activity waitForScreen() throws InterruptedException {
        for (int i = 0; i < 25 && screen == null; i++) Thread.sleep(200);
        return screen;
    }

    private static void download(String url, File to) throws IOException {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            copy(in, out);
        } finally {
            h.disconnect();
        }
        long want = h.getContentLengthLong();
        if (want > 0 && want != to.length()) throw new IOException("cut short");
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setUseCaches(false);
        h.setRequestProperty("Cache-Control", "no-cache");
        h.setRequestProperty("Accept-Encoding", "identity");
        return h;
    }

    private static void say(Context c, String s) {
        status = s;
        UpdateWidget.updateAll(c);
        Runnable l = listener;
        if (l != null) l.run();
    }
}
