package com.updateall.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/** Installs with ADB rights through Shizuku, which needs no confirmation. */
final class Shell {
    static final String PKG = "moe.shizuku.privileged.api";

    enum State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

    private Shell() {}

    /** Blocking: waits a moment for Shizuku to hand over its connection. */
    static State state(Context c, long waitMs) {
        if (Apps.info(c, PKG) == null) return State.NOT_INSTALLED;
        if (!Shizuku.pingBinder() && waitMs > 0) {
            CountDownLatch l = new CountDownLatch(1);
            Shizuku.OnBinderReceivedListener li = l::countDown;
            Shizuku.addBinderReceivedListenerSticky(li, new Handler(Looper.getMainLooper()));
            try { l.await(waitMs, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
            Shizuku.removeBinderReceivedListener(li);
        }
        try {
            if (!Shizuku.pingBinder()) return State.NOT_RUNNING;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                    ? State.READY : State.NO_PERMISSION;
        } catch (RuntimeException e) {
            return State.NOT_RUNNING;
        }
    }

    /**
     * Blocking: installs the file over the old version. Returns null when it worked, otherwise
     * what Android said. Naming this app as the installer (-i) lets Android accept its later
     * updates without asking, even while Shizuku isn't running.
     */
    static String install(Context c, File apk) {
        Process p = null;
        try {
            Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            String cmd = "pm install -r -i " + c.getPackageName() + " -S " + apk.length() + " 2>&1";
            p = (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
            try (InputStream in = new FileInputStream(apk); OutputStream out = p.getOutputStream()) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (IOException ignored) {
                // pm stopped reading early; its own message below says why.
            }
            StringBuilder said = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) said.append(line).append(' ');
            }
            String s = said.toString().trim();
            return s.contains("Success") ? null : s.isEmpty() ? "Shizuku gave no answer" : s;
        } catch (Exception e) {
            return "Shizuku: " + e.getClass().getSimpleName();
        } finally {
            if (p != null) try { p.destroy(); } catch (RuntimeException ignored) { }
        }
    }
}
