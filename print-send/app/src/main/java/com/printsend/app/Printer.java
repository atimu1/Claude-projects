package com.printsend.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to a Flashforge AD5X (or Adventurer 5M) on the home Wi-Fi, without the Flashforge app or
 * account. The printer must be in LAN mode; it then answers plain http on port 8898 and wants its
 * serial number and check code with every request.
 *
 * Based on the community "flashforge-api-docs" (parallel-7). Not an official Flashforge API.
 */
final class Printer {
    static final int HTTP_PORT = 8898;

    /** One printer that answered the Wi-Fi search. */
    static final class Found {
        final String name, serial, ip;
        final int pid;
        final boolean lanOnly;
        Found(String name, String serial, String ip, int pid, boolean lanOnly) {
            this.name = name; this.serial = serial; this.ip = ip; this.pid = pid; this.lanOnly = lanOnly;
        }
        String model() {
            switch (pid) {
                case 0x23: case 0x35: return "Adventurer 5M";
                case 0x24: case 0x36: return "Adventurer 5M Pro";
                case 0x26: case 0x38: return "AD5X";
                default: return "Flashforge";
            }
        }
    }

    /** What the printer said. code 0 = OK. */
    static final class Reply {
        final int code;
        final String message;
        final JSONObject json;
        Reply(int code, String message, JSONObject json) { this.code = code; this.message = message; this.json = json; }
        boolean ok() { return code == 0; }
        /** A plain-language reason when it failed. */
        String why() {
            switch (code) {
                case 0: return "OK";
                case 1: return message != null && message.toLowerCase().contains("sn")
                        ? "Serial number doesn't match this printer"
                        : "Check code is wrong (see the printer screen)";
                case -2: return "LAN mode is off on the printer (Settings → Network)";
                case 2: return "Printer is busy";
                case 3: return "File not found on the printer";
                case -1: return "Printer rejected the request (" + message + ")";
                default: return message == null ? "Error " + code : message;
            }
        }
    }

    interface Progress { void update(int pct); }

    // ---------------------------------------------------------------- saved settings

    private final SharedPreferences p;
    private final Context ctx;

    Printer(Context c) {
        ctx = c.getApplicationContext();
        p = c.getSharedPreferences("printer", Context.MODE_PRIVATE);
    }

    /** True when a failure means "nothing answered at that address". */
    static boolean unreachable(Reply r) { return r.code == -99 && r.message != null && r.message.startsWith(CANT_REACH); }

    /**
     * The printer may have been given a new IP address by the router. Searches the Wi-Fi for the
     * printer with our saved serial number and, if it moved, saves its new address.
     * Returns true when the address changed. Blocking, about 3 s.
     */
    boolean relocate() {
        if (serial().isEmpty()) return false;
        for (Found f : discover(ctx)) {
            if (f.serial.equalsIgnoreCase(serial())) {
                if (f.ip.equals(ip())) return false;
                save("ip", f.ip);
                return true;
            }
        }
        return false;
    }

    /** Makes sure the printer answers, finding its new address first if it moved. */
    Reply reach() {
        Reply r = post("/detail", null);
        if (unreachable(r) && relocate()) r = post("/detail", null);
        return r;
    }

    String ip() { return p.getString("ip", ""); }
    String serial() { return p.getString("serial", ""); }
    String code() { return p.getString("code", ""); }
    String name() { return p.getString("name", ""); }
    boolean levelFirst() { return p.getBoolean("level", false); }
    boolean useIfs() { return p.getBoolean("ifs", true); }
    int slot() { return p.getInt("slot", 1); }
    String material() { return p.getString("material", "PLA"); }
    boolean ready() { return !ip().isEmpty() && !serial().isEmpty() && !code().isEmpty(); }

    void save(String key, String v) { p.edit().putString(key, v == null ? "" : v.trim()).apply(); }
    void save(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }
    void save(String key, int v) { p.edit().putInt(key, v).apply(); }

    /** Last status, kept for the widget. */
    void remember(String big, String small) {
        p.edit().putString("w_big", big).putString("w_small", small).apply();
    }
    String lastBig() { return p.getString("w_big", "Printer"); }
    String lastSmall() { return p.getString("w_small", "Tap to refresh"); }

    // ---------------------------------------------------------------- finding the printer

    /** Asks every Flashforge on this Wi-Fi to say hello. Blocking, ~3 s. */
    static List<Found> discover(Context c) {
        Map<String, Found> out = new LinkedHashMap<>();
        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = wm == null ? null : wm.createMulticastLock("printsend");
        try (DatagramSocket s = new DatagramSocket()) {
            if (lock != null) lock.acquire();
            s.setBroadcast(true);
            s.setSoTimeout(700);
            byte[] probe = "printsend".getBytes(StandardCharsets.US_ASCII);
            long end = System.currentTimeMillis() + 3000;
            int round = 0;
            while (System.currentTimeMillis() < end) {
                if (round++ < 3) {
                    trySend(s, probe, "255.255.255.255", 48899);
                    trySend(s, probe, "225.0.0.9", 19000);
                    String bcast = subnetBroadcast(wm);
                    if (bcast != null) trySend(s, probe, bcast, 48899);
                }
                try {
                    byte[] buf = new byte[512];
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    s.receive(in);
                    Found f = parse(in);
                    if (f != null) out.put(f.ip, f);
                } catch (SocketTimeoutException ignored) { }
            }
        } catch (IOException ignored) {
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
        return new ArrayList<>(out.values());
    }

    private static void trySend(DatagramSocket s, byte[] data, String host, int port) {
        try { s.send(new DatagramPacket(data, data.length, InetAddress.getByName(host), port)); }
        catch (IOException ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static String subnetBroadcast(WifiManager wm) {
        try {
            if (wm == null || wm.getDhcpInfo() == null) return null;
            int ip = wm.getDhcpInfo().ipAddress, mask = wm.getDhcpInfo().netmask;
            if (ip == 0) return null;
            if (mask == 0) mask = 0x00FFFFFF; // little-endian 255.255.255.0
            int b = (ip & mask) | ~mask;
            return (b & 0xFF) + "." + ((b >> 8) & 0xFF) + "." + ((b >> 16) & 0xFF) + "." + ((b >> 24) & 0xFF);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Reply layout (big-endian): name[128] @0, pid @0x88, connect mode @0x90, serial[128] @0x92. */
    private static Found parse(DatagramPacket in) {
        byte[] b = in.getData();
        int n = in.getLength();
        if (n < 0x92 + 4) return null;
        String name = cstr(b, 0, 128);
        int pid = ((b[0x88] & 0xFF) << 8) | (b[0x89] & 0xFF);
        boolean lanOnly = n > 0x90 && b[0x90] == 0;
        String serial = cstr(b, 0x92, Math.min(128, n - 0x92));
        if (serial.isEmpty() && name.isEmpty()) return null;
        return new Found(name, serial, in.getAddress().getHostAddress(), pid, lanOnly);
    }

    private static String cstr(byte[] b, int off, int max) {
        int end = off;
        while (end < off + max && end < b.length && b[end] != 0) end++;
        return new String(b, off, end - off, StandardCharsets.UTF_8).trim();
    }

    // ---------------------------------------------------------------- talking to it

    private JSONObject auth() throws Exception {
        return new JSONObject().put("serialNumber", serial()).put("checkCode", code());
    }

    Reply detail() { return reach(); }
    Reply files() {
        Reply r = post("/gcodeList", null);
        if (unreachable(r) && relocate()) r = post("/gcodeList", null);
        return r;
    }

    Reply control(String cmd, JSONObject args) {
        try {
            return post("/control", new JSONObject().put("payload", new JSONObject().put("cmd", cmd).put("args", args)));
        } catch (Exception e) {
            return new Reply(-99, e.getMessage(), null);
        }
    }

    Reply job(String action) {
        try { return control("jobCtl_cmd", new JSONObject().put("jobID", "").put("action", action)); }
        catch (Exception e) { return new Reply(-99, e.getMessage(), null); }
    }

    Reply light(boolean on) {
        try { return control("lightControl_cmd", new JSONObject().put("status", on ? "open" : "close")); }
        catch (Exception e) { return new Reply(-99, e.getMessage(), null); }
    }

    /** Starts a file that is already stored on the printer. */
    Reply printStored(String fileName) {
        try {
            JSONObject b = new JSONObject().put("fileName", fileName).put("levelingBeforePrint", levelFirst());
            if (useIfs()) {
                b.put("useMatlStation", true).put("gcodeToolCnt", 1).put("materialMappings", mappings());
            } else {
                b.put("useMatlStation", false).put("gcodeToolCnt", 0).put("materialMappings", new JSONArray());
            }
            b.put("firstLayerInspection", false).put("flowCalibration", false).put("timeLapseVideo", false);
            return post("/printGcode", b);
        } catch (Exception e) {
            return new Reply(-99, e.getMessage(), null);
        }
    }

    private JSONArray mappings() throws Exception {
        return new JSONArray().put(new JSONObject()
                .put("toolId", 0)
                .put("slotId", slot())
                .put("materialName", material())
                .put("toolMaterialColor", "#FFFFFF")
                .put("slotMaterialColor", "#FFFFFF"));
    }

    private Reply post(String path, JSONObject extra) {
        HttpURLConnection h = null;
        try {
            JSONObject body = auth();
            if (extra != null) {
                for (java.util.Iterator<String> it = extra.keys(); it.hasNext(); ) {
                    String k = it.next();
                    body.put(k, extra.get(k));
                }
            }
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            h = (HttpURLConnection) new URL("http://" + ip() + ":" + HTTP_PORT + path).openConnection();
            h.setConnectTimeout(5000);
            h.setReadTimeout(10000);
            h.setDoOutput(true);
            h.setRequestMethod("POST");
            h.setRequestProperty("Content-Type", "application/json");
            h.setFixedLengthStreamingMode(data.length);
            try (OutputStream o = h.getOutputStream()) { o.write(data); }
            return read(h);
        } catch (Exception e) {
            return new Reply(-99, friendly(e), null);
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * Uploads a sliced file (.gcode or a sliced .3mf) and, if printNow, starts it.
     * Blocking; reports upload progress 0–100.
     */
    Reply upload(InputStream in, long size, String fileName, boolean printNow, Progress progress) {
        HttpURLConnection h = null;
        String boundary = "----PrintSend" + System.currentTimeMillis();
        try {
            byte[] head = ("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"gcodeFile\"; filename=\""
                    + fileName.replace("\"", "") + "\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8);
            byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);

            h = (HttpURLConnection) new URL("http://" + ip() + ":" + HTTP_PORT + "/uploadGcode").openConnection();
            h.setConnectTimeout(5000);
            h.setReadTimeout(120000);
            h.setDoOutput(true);
            h.setRequestMethod("POST");
            h.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            h.setRequestProperty("serialNumber", serial());
            h.setRequestProperty("checkCode", code());
            h.setRequestProperty("fileSize", Long.toString(size));
            h.setRequestProperty("printNow", printNow ? "true" : "false");
            h.setRequestProperty("levelingBeforePrint", levelFirst() ? "true" : "false");
            h.setRequestProperty("flowCalibration", "false");
            h.setRequestProperty("firstLayerInspection", "false");
            h.setRequestProperty("timeLapseVideo", "false");
            if (useIfs()) {
                h.setRequestProperty("useMatlStation", "true");
                h.setRequestProperty("gcodeToolCnt", "1");
                h.setRequestProperty("materialMappings", Base64.encodeToString(
                        mappings().toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
            } else {
                h.setRequestProperty("useMatlStation", "false");
                h.setRequestProperty("gcodeToolCnt", "0");
            }
            h.setFixedLengthStreamingMode(head.length + size + tail.length);

            try (OutputStream o = h.getOutputStream()) {
                o.write(head);
                byte[] buf = new byte[32768];
                long done = 0;
                int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    o.write(buf, 0, n);
                    done += n;
                    int pct = size > 0 ? (int) (done * 100 / size) : 0;
                    if (pct != last) { last = pct; progress.update(pct); }
                }
                o.write(tail);
            }
            return read(h);
        } catch (Exception e) {
            return new Reply(-99, friendly(e), null);
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static Reply read(HttpURLConnection h) throws Exception {
        InputStream s = h.getResponseCode() >= 400 ? h.getErrorStream() : h.getInputStream();
        if (s == null) return new Reply(-98, "HTTP " + h.getResponseCode(), null);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = s.read(buf)) > 0) bo.write(buf, 0, n);
        String txt = bo.toString("UTF-8");
        try {
            JSONObject j = new JSONObject(txt);
            return new Reply(j.optInt("code", -97), j.optString("message", ""), j);
        } catch (Exception e) {
            return new Reply(-97, "Unexpected reply: " + (txt.length() > 120 ? txt.substring(0, 120) : txt), null);
        }
    }

    static final String CANT_REACH = "Can't reach the printer";

    private static String friendly(Exception e) {
        String m = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        if (e instanceof SocketTimeoutException || m.contains("ECONNREFUSED") || m.contains("EHOSTUNREACH")
                || m.contains("ENETUNREACH") || m.contains("ConnectException") || m.contains("NoRouteToHost")) {
            return CANT_REACH + ". Is it on and in LAN mode, and is your phone on the home Wi-Fi "
                    + "(or your home VPN when you're out)?";
        }
        return m;
    }

    // ---------------------------------------------------------------- reading /detail

    static String statusLine(JSONObject d) {
        if (d == null) return "Unknown";
        String st = d.optString("status", "?");
        switch (st) {
            case "ready": return "Ready";
            case "printing": return "Printing " + Math.round(d.optDouble("printProgress", 0) * 100) + "%";
            case "pause": return "Paused " + Math.round(d.optDouble("printProgress", 0) * 100) + "%";
            case "completed": return "Finished";
            case "busy": return "Busy";
            case "error": return "Error";
            default: return st.isEmpty() ? "Unknown" : Character.toUpperCase(st.charAt(0)) + st.substring(1);
        }
    }

    static String detailLines(JSONObject d) {
        if (d == null) return "";
        StringBuilder sb = new StringBuilder();
        String file = d.optString("printFileName", "");
        if (!file.isEmpty() && !"ready".equals(d.optString("status"))) sb.append(file).append('\n');
        if (d.has("printLayer") && d.optInt("targetPrintLayer", 0) > 0) {
            sb.append("Layer ").append(d.optInt("printLayer")).append(" / ").append(d.optInt("targetPrintLayer")).append('\n');
        }
        int left = d.optInt("estimatedTime", 0);
        if (left > 0 && "printing".equals(d.optString("status"))) sb.append(time(left)).append(" left\n");
        sb.append("Nozzle ").append(Math.round(d.optDouble("rightTemp", d.optDouble("leftTemp", 0)))).append("°C  ·  Bed ")
                .append(Math.round(d.optDouble("platTemp", 0))).append("°C");
        return sb.toString();
    }

    static String time(int s) {
        int h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? h + " h " + m + " min" : m + " min";
    }
}
