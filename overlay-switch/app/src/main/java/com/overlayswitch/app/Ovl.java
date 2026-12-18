package com.overlayswitch.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.TileService;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

/**
 * Turns "display over other apps" off for every app that has it, remembers exactly
 * what each one had, and puts it back. Uses the shell's appops command through Shizuku,
 * because Android doesn't let a normal app change other apps' overlay permission.
 */
final class Ovl {
    static final String OP = "SYSTEM_ALERT_WINDOW";
    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final Pattern PKG = Pattern.compile("[A-Za-z0-9_.]+");
    private static final Pattern MODE = Pattern.compile(OP + ": (\\w+)");
    private static final Set<String> NEVER = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", SHIZUKU_PKG,
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.shell"));
    private static final String CHANNEL = "off";
    private static final int NOTE_ID = 1;

    enum State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

    /** One app's overlay setting: the package mode and the per-app (uid) mode. */
    static final class Entry {
        final String pkg, label;
        String mode = "default", uidMode = "default";
        boolean granted;
        Entry(String pkg, String label) { this.pkg = pkg; this.label = label; }

        boolean allowed() {
            if (!"default".equals(uidMode)) return on(uidMode);
            if (!"default".equals(mode)) return on(mode);
            return granted;
        }
        private static boolean on(String m) { return "allow".equals(m) || "foreground".equals(m); }
    }

    private Ovl() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ovl", Context.MODE_PRIVATE);
    }

    static boolean isOff(Context c) { return !prefs(c).getString("saved", "").isEmpty(); }

    static int pausedCount(Context c) {
        String s = prefs(c).getString("saved", "");
        return s.isEmpty() ? 0 : s.split("\n").length;
    }

    static Set<String> skipped(Context c) {
        return new HashSet<>(prefs(c).getStringSet("skip", Collections.emptySet()));
    }

    static void setSkipped(Context c, String pkg, boolean skip) {
        Set<String> s = skipped(c);
        if (skip) s.add(pkg); else s.remove(pkg);
        prefs(c).edit().putStringSet("skip", s).apply();
    }

    // ---- Shizuku

    static boolean shizukuInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Blocking (call off the main thread): waits a moment for Shizuku to hand over its binder. */
    static State state(Context c, long waitMs) {
        if (!Shizuku.pingBinder() && waitMs > 0) {
            CountDownLatch l = new CountDownLatch(1);
            Shizuku.OnBinderReceivedListener li = l::countDown;
            Shizuku.addBinderReceivedListenerSticky(li, new Handler(Looper.getMainLooper()));
            try { l.await(waitMs, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
            Shizuku.removeBinderReceivedListener(li);
        }
        if (!Shizuku.pingBinder()) return shizukuInstalled(c) ? State.NOT_RUNNING : State.NOT_INSTALLED;
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                    ? State.READY : State.NO_PERMISSION;
        } catch (RuntimeException e) {
            return State.NOT_RUNNING;
        }
    }

    static String problem(State s) {
        switch (s) {
            case NOT_INSTALLED: return "Install Shizuku first (open Overlay Switch)";
            case NOT_RUNNING: return "Start Shizuku first (it stops after a reboot)";
            case NO_PERMISSION: return "Allow Overlay Switch in Shizuku (open the app)";
            default: return "";
        }
    }

    /** Runs a shell script with shell (ADB) rights and returns what it printed. */
    static String sh(String script) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        Process p = (Process) m.invoke(null, new String[]{"sh", "-c", script}, null, null);
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        p.waitFor();
        return out.toString();
    }

    // ---- reading the current settings

    /** Every installed app that asks for "display over other apps", minus Android's own core parts. */
    @SuppressWarnings("deprecation")
    static List<Entry> requesters(Context c) {
        PackageManager pm = c.getPackageManager();
        List<Entry> list = new ArrayList<>();
        for (PackageInfo pi : pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            if (pi.requestedPermissions == null) continue;
            if (NEVER.contains(pi.packageName) || pi.packageName.equals(c.getPackageName())) continue;
            if (!PKG.matcher(pi.packageName).matches()) continue;
            boolean asks = false;
            for (String p : pi.requestedPermissions) {
                if (Manifest.permission.SYSTEM_ALERT_WINDOW.equals(p)) { asks = true; break; }
            }
            if (!asks) continue;
            String label = pi.applicationInfo != null
                    ? String.valueOf(pi.applicationInfo.loadLabel(pm)) : pi.packageName;
            Entry e = new Entry(pi.packageName, label);
            e.granted = pm.checkPermission(Manifest.permission.SYSTEM_ALERT_WINDOW, pi.packageName)
                    == PackageManager.PERMISSION_GRANTED;
            list.add(e);
        }
        Collections.sort(list, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return list;
    }

    /** Fills in each app's current modes. Needs Shizuku. */
    static void readModes(List<Entry> list) throws Exception {
        if (list.isEmpty()) return;
        StringBuilder s = new StringBuilder("for p in");
        for (Entry e : list) s.append(' ').append(e.pkg);
        s.append("; do echo \"@@$p\"; appops get $p ").append(OP).append(" 2>&1; done");
        Map<String, Entry> by = new LinkedHashMap<>();
        for (Entry e : list) by.put(e.pkg, e);
        Entry cur = null;
        boolean gotPkg = false;
        for (String line : sh(s.toString()).split("\n")) {
            line = line.trim();
            if (line.startsWith("@@")) { cur = by.get(line.substring(2)); gotPkg = false; continue; }
            if (cur == null) continue;
            Matcher m = MODE.matcher(line);
            if (!m.find()) continue;
            if (line.startsWith("Uid mode")) cur.uidMode = m.group(1);
            else if (!gotPkg) { cur.mode = m.group(1); gotPkg = true; }
        }
    }

    // ---- the switch

    /** Blocking: flips overlays off or back on. Returns a short message for the user. */
    static synchronized String toggle(Context c) {
        State st = state(c, 3000);
        if (st != State.READY) return problem(st);
        try {
            String msg = isOff(c) ? restore(c) : pause(c);
            refresh(c);
            return msg;
        } catch (Exception e) {
            return "Didn't work: " + e.getMessage();
        }
    }

    private static String pause(Context c) throws Exception {
        Set<String> skip = skipped(c);
        List<Entry> list = new ArrayList<>();
        for (Entry e : requesters(c)) if (!skip.contains(e.pkg)) list.add(e);
        readModes(list);
        StringBuilder script = new StringBuilder();
        StringBuilder saved = new StringBuilder();
        for (Entry e : list) {
            if (!e.allowed()) continue;
            script.append("appops set --uid ").append(e.pkg).append(' ').append(OP).append(" ignore; ")
                  .append("appops set ").append(e.pkg).append(' ').append(OP).append(" ignore;\n");
            saved.append(e.pkg).append('|').append(e.mode).append('|').append(e.uidMode).append('\n');
        }
        if (saved.length() == 0) return "No apps are allowed to draw over the screen right now";
        // Save first, so a crash halfway still leaves a way back.
        prefs(c).edit().putString("saved", saved.toString().trim()).commit();
        sh(script.toString());
        int n = pausedCount(c);
        return "Overlays off for " + n + (n == 1 ? " app" : " apps") + " · tap again to turn back on";
    }

    private static String restore(Context c) throws Exception {
        StringBuilder script = new StringBuilder();
        for (String line : prefs(c).getString("saved", "").split("\n")) {
            String[] f = line.split("\\|");
            if (f.length != 3 || !PKG.matcher(f[0]).matches()
                    || !f[1].matches("\\w+") || !f[2].matches("\\w+")) continue;
            script.append("appops set --uid ").append(f[0]).append(' ').append(OP).append(' ').append(f[2]).append("; ")
                  .append("appops set ").append(f[0]).append(' ').append(OP).append(' ').append(f[1]).append(";\n");
        }
        if (script.length() > 0) sh(script.toString());
        prefs(c).edit().remove("saved").commit();
        return "Overlays back on";
    }

    // ---- keep the tile, widget and notification in step

    static void refresh(Context c) {
        try {
            TileService.requestListeningState(c, new ComponentName(c, OverlayTile.class));
        } catch (RuntimeException ignored) { }
        OverlayWidget.updateAll(c, AppWidgetManager.getInstance(c));
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!isOff(c)) { nm.cancel(NOTE_ID); return; }
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Overlays are off",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent tap = PendingIntent.getActivity(c, 3, toggleIntent(c),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("Overlays are off")
                .setContentText("Tap to turn them back on")
                .setOngoing(true)
                .setContentIntent(tap)
                .build();
        try { nm.notify(NOTE_ID, n); } catch (SecurityException ignored) { }
    }

    static Intent toggleIntent(Context c) {
        return new Intent(c, ToggleActivity.class)
                .setAction("com.overlayswitch.app.TOGGLE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static boolean needsNotificationPermission(Context c) {
        return Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }
}
