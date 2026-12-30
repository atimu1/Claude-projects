package com.tuesdaysaver.app;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;

/**
 * Lets the main phone see how the spare phone did. The spare answers only on its Tailscale address, which only your
 * own devices can reach, and only to somebody with the key in its code.
 */
final class Link {
    private static final int PORT = 8417;
    private static ServerSocket server;
    private static String where = "";

    private Link() { }

    // ---- the spare phone's side

    /** This phone's Tailscale address, or "". */
    static String address() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || !n.getName().startsWith("tun")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    byte[] b = a.getAddress();
                    if (a instanceof Inet4Address && (b[0] & 255) == 100 && (b[1] & 192) == 64) return a.getHostAddress();
                }
            }
        } catch (IOException | RuntimeException ignored) { }
        return "";
    }

    static String newKey() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    static String code(Context c) {
        String a = address();
        return a.isEmpty() ? "" : a + "/" + new Store(c).key();
    }

    /** Starts, moves or stops the little server to match the switch and the address. Off the main thread. */
    static synchronized void serve(Context c) {
        String want = new Store(c).shared() && Saver.on != null ? address() : "";
        if (want.equals(where) && (want.isEmpty() || (server != null && !server.isClosed()))) return;
        if (server != null) try { server.close(); } catch (IOException ignored) { }
        server = null;
        where = "";
        if (want.isEmpty()) return;
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(want, PORT), 8);
            server = s;
            where = want;
            Context app = c.getApplicationContext();
            new Thread(() -> {
                while (!s.isClosed()) {
                    try (Socket k = s.accept()) {
                        k.setSoTimeout(5000);
                        answer(app, k);
                    } catch (IOException | RuntimeException ignored) { }
                }
            }, "link").start();
        } catch (IOException ignored) { }
    }

    private static void answer(Context c, Socket k) throws IOException {
        InputStream in = k.getInputStream();
        StringBuilder line = new StringBuilder();
        for (int x; (x = in.read()) >= 0 && x != '\n' && line.length() < 600; ) line.append((char) x);
        for (int x, run = 1, n = 0; run < 2 && n < 16000 && (x = in.read()) >= 0; n++) run = x == '\n' ? run + 1 : x == '\r' ? run : 0;   // the rest of the request
        String[] w = line.toString().trim().split(" ");
        String[] p = w.length > 1 && w[0].equals("GET") ? w[1].split("/", 4) : new String[0];
        byte[] key = new Store(c).key().getBytes(StandardCharsets.UTF_8);
        if (p.length < 2 || !MessageDigest.isEqual(key, p[1].getBytes(StandardCharsets.UTF_8))) { send(k, "404 Not Found", "text/plain", new byte[0]); return; }
        String what = p.length > 2 ? p[2] : "";
        if (what.equals("status")) { send(k, "200 OK", "application/json", new Store(c).status().getBytes(StandardCharsets.UTF_8)); return; }
        if (what.equals("pick") && p.length > 3) {
            String[] a = p[3].split("/", 2);
            if (a.length == 2) Pick.send(c, a[0], URLDecoder.decode(a[1], "UTF-8"), false);
            send(k, a.length == 2 ? "200 OK" : "404 Not Found", "text/plain", new byte[0]);
            return;
        }
        if (what.equals("shot") && p.length > 3) {
            String n = URLDecoder.decode(p[3], "UTF-8");
            for (File f : Shots.list(c)) if (f.getName().equals(n)) { send(k, "200 OK", "image/jpeg", Files.readAllBytes(f.toPath())); return; }
            send(k, "404 Not Found", "text/plain", new byte[0]);
            return;
        }
        StringBuilder h = new StringBuilder("<!doctype html><meta name=viewport content='width=device-width'><title>Spare phone</title>"
                + "<style>body{background:#1a1020;color:#f2f4f5;font:16px system-ui;margin:16px}img{width:100%;max-width:420px;min-height:200px;display:block;margin:0 0 22px;border-radius:12px}.s{color:#ff7b72}</style><h2>Spare phone, newest first</h2>");
        List<File> l = Shots.list(c);
        Collections.reverse(l);
        if (l.isEmpty()) h.append("No screenshots yet.");
        for (File f : l) h.append(Shots.snag(f) ? "<p class=s>" : "<p>").append(Shots.caption(f)).append("</p><img loading=lazy src='shot/")
                .append(URLEncoder.encode(f.getName(), "UTF-8").replace("+", "%20")).append("'>");
        send(k, "200 OK", "text/html; charset=utf-8", h.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void send(Socket k, String code, String type, byte[] body) throws IOException {
        OutputStream o = k.getOutputStream();
        o.write(("HTTP/1.1 " + code + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nReferrer-Policy: no-referrer\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.write(body);
        o.flush();
    }

    // ---- the main phone's side

    /** The pasted code, tidied, or "" if it isn't one. */
    static String tidy(String s) {
        s = s.trim();
        return s.matches("100\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}/[0-9a-f]{32}") ? s : "";
    }

    static String page(String code) { return "http://" + code.replace("/", ":" + PORT + "/") + "/shots"; }

    /** Blocking. Asks the spare phone how it did, and passes on any new problem. True if it answered. */
    static synchronized boolean poll(Context c) {
        Store s = new Store(c);
        try {
            byte[] r = get(s.spareCode(), "status");
            if (r == null) return false;
            JSONObject o = new JSONObject(new String(r, StandardCharsets.UTF_8));
            String alert = o.optString("alert");
            long at = o.optLong("ran");
            if (!alert.isEmpty() && at > s.spareTold()) { Notify.problem(c, Rules.clip(alert, 200), true); s.spareTold(at); }
            if (alert.isEmpty()) Notify.clear(c, true);
            s.spareSaw(o.toString());
            Notify.choices(c, Store.choices(String.valueOf(o.optJSONArray("choices"))), true);
            return true;
        } catch (JSONException | RuntimeException e) {
            return false;
        }
    }

    /** Blocking. Null if the spare phone didn't answer, or said no. */
    private static byte[] get(String code, String path) {
        String[] p = code.split("/");
        if (p.length != 2) return null;
        try (Socket k = new Socket()) {
            k.connect(new InetSocketAddress(p[0], PORT), 3000);
            k.setSoTimeout(4000);
            k.getOutputStream().write(("GET /" + p[1] + "/" + path + " HTTP/1.1\r\nHost: spare\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            InputStream in = k.getInputStream();
            for (int n; (n = in.read(buf)) > 0 && b.size() < 2000000; ) b.write(buf, 0, n);
            byte[] all = b.toByteArray();
            String head = new String(all, StandardCharsets.ISO_8859_1);
            int i = head.indexOf("\r\n\r\n");
            return i < 0 || !head.startsWith("HTTP/1.1 200") ? null : java.util.Arrays.copyOfRange(all, i + 4, all.length);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (IOException e) { return ""; }
    }

    static byte[] shot(Context c, String name) { return name.isEmpty() ? null : get(new Store(c).spareCode(), "shot/" + enc(name)); }

    /** Blocking. Sends your answer to the spare phone. */
    static boolean pick(Context c, String id, String pick) {
        if (get(new Store(c).spareCode(), "pick/" + id + "/" + enc(pick)) == null) return false;
        poll(c);
        return true;
    }
}
