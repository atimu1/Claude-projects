package com.fivegswitch.app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.TileService;
import android.telephony.SubscriptionManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * Switches mobile data between 5G and 4G by turning the 5G (NR) network type on or off for the
 * SIM used for mobile data. Android only lets system apps do that, so it runs {@link Root}
 * with shell rights through Shizuku.
 */
final class Net {
    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final long NR = 1L << 19;

    enum State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

    private Net() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("net", Context.MODE_PRIVATE);
    }

    /** "5g", "4g", or "" while not known yet. */
    static String mode(Context c) { return prefs(c).getString("mode", ""); }

    static boolean is5g(Context c) { return "5g".equals(mode(c)); }

    /** 5G is allowed by this switch, but something else (carrier, Honor's own switch) blocks it. */
    static boolean blocked(Context c) { return prefs(c).getBoolean("blocked", false); }

    static long lastChecked(Context c) { return prefs(c).getLong("checked", 0); }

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
            case NOT_INSTALLED: return "Install Shizuku first (open 5G Switch)";
            case NOT_RUNNING: return "Start Shizuku first (it stops after a reboot)";
            case NO_PERMISSION: return "Allow 5G Switch in Shizuku (open the app)";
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

    /** Blocking: runs Root with shell rights and returns what follows "OK ". */
    private static String root(Context c, String what) throws Exception {
        int sub = SubscriptionManager.getDefaultDataSubscriptionId();
        if (sub < 0) throw new Exception("no SIM is set for mobile data");
        String apk = c.getApplicationInfo().sourceDir;
        if (!apk.matches("[A-Za-z0-9_./=~+-]+")) throw new Exception("unexpected app path");
        String out = sh("CLASSPATH='" + apk + "' /system/bin/app_process /system/bin "
                + Root.class.getName() + " " + what + " " + sub + " 2>&1");
        String last = "";
        for (String line : out.split("\n")) {
            line = line.trim();
            if (line.startsWith("OK ")) return line.substring(3);
            if (line.startsWith("ERR ")) throw new Exception(line.substring(4));
            if (!line.isEmpty()) last = line;
        }
        throw new Exception(last.isEmpty() ? "no answer from the phone" : last);
    }

    /** Saves "user=MASK effective=MASK". */
    private static void save(Context c, String answer) {
        long user = -1, eff = -1;
        for (String part : answer.split(" ")) {
            if (part.startsWith("user=")) user = Long.parseLong(part.substring(5));
            else if (part.startsWith("effective=")) eff = Long.parseLong(part.substring(10));
        }
        if (user < 0) return;
        boolean on = (user & NR) != 0;
        prefs(c).edit()
                .putLong("user", user)
                .putString("mode", on ? "5g" : "4g")
                .putBoolean("blocked", on && eff >= 0 && (eff & NR) == 0)
                .putLong("checked", System.currentTimeMillis())
                .commit();
    }

    /** Blocking: reads the current setting. Returns null, or a short problem for the user. */
    static synchronized String read(Context c, long waitMs) {
        State st = state(c, waitMs);
        if (st != State.READY) return problem(st);
        try {
            save(c, root(c, "get"));
            return null;
        } catch (Exception e) {
            return "Couldn't read it: " + e.getMessage();
        } finally {
            refresh(c);
        }
    }

    /** The last problem in full (toasts cut it short), shown in the app. */
    static String lastError(Context c) { return prefs(c).getString("error", ""); }

    private static String fail(Context c, String msg) {
        prefs(c).edit().putString("error", msg).commit();
        return msg;
    }

    /** Backup way: the phone's own shell command. Returns what it printed. */
    private static String cmdPhone(Context c, boolean to5g) throws Exception {
        int sub = SubscriptionManager.getDefaultDataSubscriptionId();
        int slot = SubscriptionManager.getSlotIndex(sub);
        long user = prefs(c).getLong("user", -1);
        if (slot < 0 || user < 0) throw new Exception("SIM slot not found");
        long want = to5g ? (user | NR) : (user & ~NR);
        return sh("cmd phone set-allowed-network-types-for-users -s " + slot + " "
                + Long.toBinaryString(want) + " 2>&1").trim();
    }

    /** Blocking: flips 5G and 4G. Returns a short message for the user. */
    static synchronized String toggle(Context c) {
        State st = state(c, 3000);
        if (st != State.READY) return problem(st);
        try {
            save(c, root(c, "get"));
            boolean to5g = !is5g(c);
            String backup = "";
            try {
                save(c, root(c, to5g ? "set5g" : "set4g"));
            } catch (Exception first) {
                backup = "Way 1: " + first.getMessage();
                String out = cmdPhone(c, to5g);
                backup += " · Way 2 (cmd phone): " + (out.isEmpty() ? "no output" : out);
                save(c, root(c, "get"));
            }
            if (is5g(c) != to5g) {
                return fail(c, "The phone didn't take the change. " + backup);
            }
            prefs(c).edit().remove("error").commit();
            if (to5g && blocked(c)) {
                return "5G allowed here, but another setting blocks it (check Enable 5G in Settings)";
            }
            return to5g ? "5G on" : "4G only · 5G off";
        } catch (Exception e) {
            return fail(c, "Didn't work: " + e.getMessage());
        } finally {
            refresh(c);
        }
    }

    // ---- keep the tile and widget in step

    static void refresh(Context c) {
        try {
            TileService.requestListeningState(c, new ComponentName(c, NetTile.class));
        } catch (RuntimeException ignored) { }
        NetWidget.updateAll(c, AppWidgetManager.getInstance(c));
    }

    static Intent toggleIntent(Context c) {
        return new Intent(c, ToggleActivity.class)
                .setAction("com.fivegswitch.app.TOGGLE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
