package com.chinesereader.wear;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Checks the GitHub release for a newer build and installs it in place. */
final class Updater {
    static final String BASE =
            "https://github.com/atimu1/Claude-projects/releases/download/chinese-reader/";
    static final String ACTION_STATUS = "com.chinesereader.wear.INSTALL_STATUS";

    interface Progress { void update(String msg); }

    private Updater() {}

    @SuppressWarnings("deprecation")
    static int currentVersion(Context c) {
        try {
            PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) i.getLongVersionCode() : i.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Blocking: call off the main thread. Returns -1 if it can't be reached. */
    static int latestVersion() {
        try {
            HttpURLConnection h = open(BASE + "watch-version.txt");
            try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream()))) {
                return Integer.parseInt(r.readLine().trim());
            } finally {
                h.disconnect();
            }
        } catch (Exception e) {
            return -1;
        }
    }

    /** True when Android already lets this app install updates; otherwise opens that setting. */
    static boolean ensurePermission(Activity a) {
        if (a.getPackageManager().canRequestPackageInstalls()) return true;
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (android.content.ActivityNotFoundException e) {
            return false;
        }
        return false;
    }

    /** Blocking: downloads the APK into an install session and asks Android to install it. */
    static void downloadAndInstall(Activity a, Progress progress) throws IOException {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            HttpURLConnection h = open(BASE + "ChineseReaderWatch.apk");
            long total = h.getContentLengthLong();
            try (InputStream in = h.getInputStream();
                 OutputStream out = s.openWrite("update.apk", 0, total > 0 ? total : -1)) {
                byte[] buf = new byte[16384];
                long done = 0;
                int n, lastPct = -1;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int pct = (int) (done * 100 / total);
                        if (pct != lastPct) { lastPct = pct; progress.update("Downloading… " + pct + "%"); }
                    }
                }
                s.fsync(out);
            } finally {
                h.disconnect();
            }
            Intent back = new Intent(a, SettingsActivity.class).setAction(ACTION_STATUS);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getActivity(a, 7, back, flags);
            progress.update("Installing…");
            s.commit(pend.getIntentSender());
        } catch (IOException | RuntimeException e) {
            pi.abandonSession(id);
            throw e;
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setUseCaches(false);
        h.setRequestProperty("Cache-Control", "no-cache");
        return h;
    }
}
