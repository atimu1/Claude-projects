package com.fanswitch.app;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** A small WebSocket: text messages in and out. Plain Java, no Android. */
final class Wire implements Closeable {
    /** The server answered, but not with a WebSocket. */
    static final class Refused extends IOException {
        final int code;
        Refused(int code) { super("Sensi answered " + code); this.code = code; }
    }

    private static final int MOST = 8 << 20;
    private static final Object END = new Object();
    private final Socket sock;
    private final DataInputStream in;
    private final OutputStream out;
    private final LinkedBlockingQueue<Object> inbox = new LinkedBlockingQueue<>();
    private final SecureRandom rnd = new SecureRandom();

    Wire(String url, String auth, int timeout) throws IOException {
        URI u = URI.create(url);
        boolean tls = "wss".equals(u.getScheme());
        int port = u.getPort() > 0 ? u.getPort() : tls ? 443 : 80;
        Socket raw = new Socket();
        Socket s = raw;
        try {
            raw.connect(new InetSocketAddress(u.getHost(), port), timeout);
            raw.setSoTimeout(timeout);
            if (tls) {
                SSLSocket t = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(raw, u.getHost(), port, true);
                s = t;
                // Checks that the certificate really belongs to this address.
                SSLParameters sp = t.getSSLParameters();
                sp.setEndpointIdentificationAlgorithm("HTTPS");
                t.setSSLParameters(sp);
                t.startHandshake();
            }
            sock = s;
            in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            out = s.getOutputStream();
            byte[] k = new byte[16];
            rnd.nextBytes(k);
            String ask = "GET " + u.getRawPath() + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery()) + " HTTP/1.1\r\n"
                    + "Host: " + u.getHost() + (u.getPort() > 0 ? ":" + port : "") + "\r\n"
                    + "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
                    + "Sec-WebSocket-Key: " + Base64.getEncoder().encodeToString(k) + "\r\n"
                    + "User-Agent: FanSwitch/1.0\r\nAuthorization: " + auth + "\r\n\r\n";
            out.write(ask.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            String first = line();
            String[] p = first.split(" ");
            int code;
            try { code = Integer.parseInt(p[1]); } catch (RuntimeException e) { throw new IOException("Unexpected answer from Sensi"); }
            while (!line().isEmpty()) { /* headers */ }
            if (code != 101) throw new Refused(code);
            s.setSoTimeout(0);
        } catch (IOException | RuntimeException e) {
            try { s.close(); } catch (IOException ignored) { }
            throw e;
        }
        Thread t = new Thread(this::pump, "sensi-wire");
        t.setDaemon(true);
        t.start();
    }

    private String line() throws IOException {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0 || b.length() > 16384) throw new IOException("Sensi closed the connection");
            if (c != '\r') b.append((char) c);
        }
        return b.toString();
    }

    private void pump() {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        boolean text = false;
        try {
            while (true) {
                int a = in.readUnsignedByte(), b = in.readUnsignedByte(), op = a & 15;
                long n = b & 127;
                if (n == 126) n = in.readUnsignedShort();
                else if (n == 127) n = in.readLong();
                if (n < 0 || n + msg.size() > MOST) throw new IOException("Message too big");
                byte[] mask = null;
                if ((b & 128) != 0) { mask = new byte[4]; in.readFully(mask); }
                byte[] d = new byte[(int) n];
                in.readFully(d);
                if (mask != null) for (int i = 0; i < d.length; i++) d[i] ^= mask[i & 3];
                if (op == 8) break;
                if (op == 9) { frame(10, d); continue; }
                if (op == 10) continue;
                if (op != 0) { msg.reset(); text = op == 1; }
                msg.write(d, 0, d.length);
                if ((a & 128) != 0) {
                    if (text) inbox.add(new String(msg.toByteArray(), StandardCharsets.UTF_8));
                    msg.reset();
                }
            }
        } catch (IOException ignored) {
        } finally {
            inbox.add(END);
        }
    }

    void send(String s) throws IOException { frame(1, s.getBytes(StandardCharsets.UTF_8)); }

    private synchronized void frame(int op, byte[] d) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(d.length + 14);
        b.write(128 | op);
        if (d.length < 126) b.write(128 | d.length);
        else if (d.length < 65536) { b.write(128 | 126); b.write(d.length >> 8); b.write(d.length); }
        else { b.write(128 | 127); for (int i = 7; i >= 0; i--) b.write((int) ((long) d.length >> (8 * i))); }
        byte[] m = new byte[4];
        rnd.nextBytes(m);
        b.write(m, 0, 4);
        for (int i = 0; i < d.length; i++) b.write(d[i] ^ m[i & 3]);
        out.write(b.toByteArray());
        out.flush();
    }

    /** The next message, or null if none came in time. */
    String next(long ms) throws IOException {
        try {
            Object o = inbox.poll(Math.max(0, ms), TimeUnit.MILLISECONDS);
            if (o == END) { inbox.add(END); throw new IOException("Sensi closed the connection"); }
            return (String) o;
        } catch (InterruptedException e) {
            throw new IOException("Stopped");
        }
    }

    @Override public void close() { try { sock.close(); } catch (IOException ignored) { } }
}
