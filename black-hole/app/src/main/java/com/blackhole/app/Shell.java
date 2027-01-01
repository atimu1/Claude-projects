package com.blackhole.app;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/** Shizuku, used once: to give this app the permission that lets it switch its own button back on. */
final class Shell {
    static final String PKG = "moe.shizuku.privileged.api";
    static final int NOT_INSTALLED = 0, NOT_RUNNING = 1, NO_PERMISSION = 2, READY = 3;

    private Shell() { }

    static int state(Context c) {
        try {
            if (Shizuku.pingBinder()) return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? READY : NO_PERMISSION;
        } catch (RuntimeException ignored) { }
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return NOT_RUNNING;
        } catch (PackageManager.NameNotFoundException e) {
            return NOT_INSTALLED;
        }
    }

    /** Blocking. Returns what the command printed. */
    static String run(String script) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        Process p = (Process) m.invoke(null, new String[]{"sh", "-c", script + " 2>&1"}, null, null);
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        return out.toString().trim();
    }
}
