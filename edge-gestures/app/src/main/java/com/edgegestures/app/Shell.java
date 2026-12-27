package com.edgegestures.app;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/** ADB rights through Shizuku, no computer needed. */
final class Shell {
    static final String PKG = "moe.shizuku.privileged.api";
    static final int NOT_INSTALLED = 0, NOT_RUNNING = 1, NO_PERMISSION = 2, READY = 3;

    private Shell() {}

    static int state(Context c) {
        try {
            if (Shizuku.pingBinder()) {
                return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? READY : NO_PERMISSION;
            }
        } catch (RuntimeException ignored) { }
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return NOT_RUNNING;
        } catch (PackageManager.NameNotFoundException e) {
            return NOT_INSTALLED;
        }
    }

    static Process start(String script) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, new String[]{"sh", "-c", script}, null, null);
    }

    /** Blocking: runs a command and returns what it printed. */
    static String run(String script) throws Exception {
        Process p = start(script + " 2>&1");
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        return out.toString().trim();
    }

    static Process startReader(Context c) throws Exception {
        String apk = c.getApplicationInfo().sourceDir;
        if (!apk.matches("[A-Za-z0-9_./=~+-]+")) throw new Exception("unexpected app path");
        return start("CLASSPATH='" + apk + "' exec /system/bin/app_process /system/bin " + KeyReader.class.getName() + " 2>&1");
    }
}
