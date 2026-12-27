package com.edgegestures.app;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs with shell (ADB) rights, started through Shizuku, and only while the screen is off.
 * Android doesn't tell apps about buttons then, so this reads them from the phone's button
 * devices. It only listens; it can't change or block a press. Screen touches are skipped.
 *
 * Prints "READY n", then "K code 1" / "K code 0" for each press and release.
 */
public final class KeyReader {
    private KeyReader() {}

    public static void main(String[] args) {
        try {
            List<String> devs = devices();
            int ok = 0;
            String err = "no button devices found";
            for (String d : devs) {
                try {
                    FileInputStream in = new FileInputStream(d);
                    Thread t = new Thread(() -> read(in));
                    t.setDaemon(true);
                    t.start();
                    ok++;
                } catch (IOException e) {
                    err = String.valueOf(e.getMessage());
                }
            }
            say(ok > 0 ? "READY " + ok : "ERR " + err);
            // The app holds the other end; when it goes away this returns and we stop.
            if (ok > 0) while (System.in.read() >= 0) { }
        } catch (Throwable t) {
            say("ERR " + t);
        }
        System.exit(0);
    }

    private static synchronized void say(String s) {
        System.out.println(s);
        System.out.flush();
        if (System.out.checkError()) System.exit(0);
    }

    private static boolean touch(int code) { return code >= 0x140 && code <= 0x14f; }

    /** Every input device that has at least one key that isn't just "finger on glass". */
    private static List<String> devices() throws IOException {
        Process p = new ProcessBuilder("getevent", "-p").redirectErrorStream(true).start();
        List<String> out = new ArrayList<>();
        String dev = null;
        boolean keys = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) {
                String s = line.trim();
                if (s.startsWith("add device")) {
                    dev = s.substring(s.indexOf(':') + 1).trim();
                    keys = false;
                    continue;
                }
                if (s.startsWith("KEY (0001):")) { keys = true; s = s.substring(11).trim(); }
                else if (s.contains(":")) keys = false;
                if (!keys || dev == null) continue;
                for (String k : s.split("\\s+")) {
                    try {
                        if (!touch(Integer.parseInt(k.replace("*", ""), 16)) && !out.contains(dev)) out.add(dev);
                    } catch (NumberFormatException e) { keys = false; break; }
                }
            }
        }
        return out;
    }

    private static void read(FileInputStream in) {
        // struct input_event: a timestamp (two longs), type, code, value
        int stamp = android.os.Process.is64Bit() ? 16 : 8, size = stamp + 8;
        byte[] buf = new byte[size * 64];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                ByteBuffer b = ByteBuffer.wrap(buf, 0, n).order(ByteOrder.nativeOrder());
                for (int o = 0; o + size <= n; o += size) {
                    int type = b.getShort(o + stamp) & 0xffff, code = b.getShort(o + stamp + 2) & 0xffff;
                    int value = b.getInt(o + stamp + 4);
                    if (type == 1 && value < 2 && !touch(code)) say("K " + code + " " + value);
                }
            }
        } catch (IOException ignored) { }
    }
}
