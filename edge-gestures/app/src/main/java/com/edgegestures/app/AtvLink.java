package com.edgegestures.app;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * Talks to a Google TV / Android TV over the home Wi-Fi, the way Google's own phone remote does
 * (Android TV Remote protocol v2). Plain Java, so it can be tested off the phone. Everything blocks.
 */
final class AtvLink {
    static int REMOTE_PORT = 6466, PAIR_PORT = 6467;
    static final int KEY_POWER = 26;
    /** Ping | key | power: all this app needs. */
    private static final int FEATURES = 1 | 2 | 32;

    private AtvLink() {}

    /** The TV answered, but doesn't know this phone (never paired, or it was removed on the TV). */
    static final class NotPaired extends IOException {
        NotPaired(Throwable t) { super("not paired", t); }
    }

    static final class WrongCode extends IOException {
        WrongCode() { super("wrong code"); }
    }

    // ---------------------------------------------------------------- this phone's identity

    /** A key and certificate made once on this phone. The TV remembers the certificate when paired. */
    static final class Id {
        final PrivateKey key;
        final X509Certificate cert;

        private Id(PrivateKey k, X509Certificate c) { key = k; cert = c; }

        static Id create() throws Exception {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            byte[] sha256Rsa = der(0x30, der(0x06, hex("2a864886f70d01010b")), der(0x05));
            byte[] name = der(0x30, der(0x31, der(0x30, der(0x06, hex("550403")), der(0x0c, utf("PyroPhone")))));
            byte[] tbs = der(0x30,
                    der(0xa0, der(0x02, new byte[]{2})),
                    der(0x02, new BigInteger(63, new SecureRandom()).add(BigInteger.ONE).toByteArray()),
                    sha256Rsa, name,
                    der(0x30, der(0x17, utf("200101000000Z")), der(0x17, utf("491231235959Z"))),
                    name, kp.getPublic().getEncoded());
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(kp.getPrivate());
            s.update(tbs);
            byte[] cert = der(0x30, tbs, sha256Rsa, der(0x03, new byte[]{0}, s.sign()));
            return new Id(kp.getPrivate(), parse(cert));
        }

        String save() throws Exception {
            Base64.Encoder e = Base64.getEncoder();
            return e.encodeToString(key.getEncoded()) + "." + e.encodeToString(cert.getEncoded());
        }

        static Id load(String s) throws Exception {
            String[] p = s.split("\\.");
            Base64.Decoder d = Base64.getDecoder();
            return new Id(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(d.decode(p[0]))), parse(d.decode(p[1])));
        }

        private static X509Certificate parse(byte[] b) throws Exception {
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new java.io.ByteArrayInputStream(b));
        }
    }

    private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    private static byte[] der(int tag, byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        for (byte[] p : parts) body.write(p, 0, p.length);
        int n = body.size();
        out.write(tag);
        if (n < 128) out.write(n);
        else if (n < 256) { out.write(0x81); out.write(n); }
        else { out.write(0x82); out.write(n >> 8); out.write(n); }
        out.write(body.toByteArray(), 0, n);
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- the encrypted connection

    private static SSLSocket connect(Id id, String host, int port, int connectMs, int readMs) throws IOException {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(host, port), connectMs);
            raw.setSoTimeout(readMs);
            raw.setTcpNoDelay(true);
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(new KeyManager[]{new Keys(id)}, new TrustManager[]{new AnyTv()}, null);
            SSLSocket s = (SSLSocket) c.getSocketFactory().createSocket(raw, host, port, true);
            try {
                s.startHandshake();
            } catch (java.net.SocketTimeoutException e) {
                throw e;
            } catch (IOException e) {   // reached it, but it hung up on this phone's certificate
                throw e instanceof javax.net.ssl.SSLException ? e : new javax.net.ssl.SSLException(e);
            }
            return s;
        } catch (IOException e) {
            raw.close();
            throw e;
        } catch (Exception e) {
            raw.close();
            throw new IOException(e);
        }
    }

    /** Always offers this phone's certificate, whatever list of issuers the TV sends. */
    private static final class Keys extends X509ExtendedKeyManager {
        private final Id id;
        Keys(Id id) { this.id = id; }
        @Override public String[] getClientAliases(String t, Principal[] i) { return new String[]{"me"}; }
        @Override public String chooseClientAlias(String[] t, Principal[] i, Socket s) { return "me"; }
        @Override public String chooseEngineClientAlias(String[] t, Principal[] i, SSLEngine e) { return "me"; }
        @Override public String[] getServerAliases(String t, Principal[] i) { return null; }
        @Override public String chooseServerAlias(String t, Principal[] i, Socket s) { return null; }
        @Override public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[]{id.cert}; }
        @Override public PrivateKey getPrivateKey(String a) { return id.key; }
    }

    /** TVs sign their own certificates, so there's nothing to check them against. The code on the TV proves which TV it is. */
    private static final class AnyTv implements X509TrustManager {
        @Override public void checkClientTrusted(X509Certificate[] c, String t) { }
        @Override public void checkServerTrusted(X509Certificate[] c, String t) { }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }

    /** What the TV calls itself in its certificate, e.g. "atvremote/boreal/boreal/Chromecast/AA:BB:…". Stays the same when its address changes. */
    static String certName(Id id, String host) throws IOException {
        try (SSLSocket s = connect(id, host, PAIR_PORT, 1500, 4000)) {
            return certName(s);
        }
    }

    private static String certName(SSLSocket s) throws IOException {
        String dn = ((X509Certificate) s.getSession().getPeerCertificates()[0]).getSubjectX500Principal().getName();
        for (String part : dn.split("(?<!\\\\),")) if (part.trim().startsWith("CN=")) return part.trim().substring(3);
        return dn;
    }

    /** The readable part of {@link #certName}. */
    static String modelOf(String certName) {
        String[] p = certName == null ? new String[0] : certName.split("/");
        return p.length >= 2 ? p[p.length - 2] : "Google TV";
    }

    // ---------------------------------------------------------------- messages (a few small protobufs)

    static final class Pb {
        final ByteArrayOutputStream o = new ByteArrayOutputStream();
        Pb num(int field, long v) { varint(o, (long) field << 3); varint(o, v); return this; }
        Pb bytes(int field, byte[] b) { varint(o, (long) field << 3 | 2); varint(o, b.length); o.write(b, 0, b.length); return this; }
        Pb str(int field, String s) { return bytes(field, utf(s)); }
        Pb msg(int field, Pb m) { return bytes(field, m.o.toByteArray()); }
    }

    private static void varint(OutputStream o, long v) {
        try {
            while ((v & ~0x7fL) != 0) { o.write((int) (v & 0x7f | 0x80)); v >>>= 7; }
            o.write((int) v);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** Reads one field out of a message: a Long, a byte[], or null when it isn't there. */
    static Object field(byte[] m, int want) throws IOException {
        int[] at = {0};
        while (at[0] < m.length) {
            long key = varint(m, at);
            Object v;
            switch ((int) (key & 7)) {
                case 0: v = varint(m, at); break;
                case 1: at[0] += 8; v = null; break;
                case 5: at[0] += 4; v = null; break;
                case 2: {
                    long n = varint(m, at);
                    if (n < 0 || n > m.length - at[0]) throw new IOException("bad message");
                    v = java.util.Arrays.copyOfRange(m, at[0], at[0] + (int) n);
                    at[0] += (int) n;
                    break;
                }
                default: throw new IOException("bad message");
            }
            if (key >>> 3 == want) return v;
        }
        return null;
    }

    private static long varint(byte[] m, int[] at) throws IOException {
        long v = 0;
        for (int s = 0; s < 64; s += 7) {
            if (at[0] >= m.length) throw new IOException("bad message");
            byte b = m[at[0]++];
            v |= (long) (b & 0x7f) << s;
            if (b >= 0) return v;
        }
        throw new IOException("bad message");
    }

    private static long num(byte[] m, int field) throws IOException {
        Object v = field(m, field);
        return v instanceof Long ? (Long) v : 0;
    }

    private static void send(SSLSocket s, Pb m) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        varint(o, m.o.size());
        m.o.writeTo(o);
        OutputStream out = s.getOutputStream();
        out.write(o.toByteArray());
        out.flush();
    }

    private static byte[] read(SSLSocket s) throws IOException {
        InputStream in = s.getInputStream();
        int n = 0;
        for (int sh = 0; ; sh += 7) {
            int b = in.read();
            if (b < 0) throw new java.io.EOFException("the TV closed the connection");
            n |= (b & 0x7f) << sh;
            if ((b & 0x80) == 0) break;
            if (sh > 21) throw new IOException("bad message");
        }
        if (n < 0 || n > 1 << 20) throw new IOException("bad message");
        byte[] m = new byte[n];
        new DataInputStream(in).readFully(m);
        return m;
    }

    // ---------------------------------------------------------------- pairing

    /** One pairing attempt. While it's open the TV shows a 6-character code. */
    static final class Pairing implements Closeable {
        private final Id id;
        private final SSLSocket s;
        final String certName;
        private boolean sent;

        Pairing(Id id, String host) throws IOException {
            this.id = id;
            s = connect(id, host, PAIR_PORT, 4000, 10000);
            try {
                certName = AtvLink.certName(s);
                send(s, outer().msg(10, new Pb().str(1, "atvremote").str(2, "PyroPhone")));
                expect(11);
                Pb hex6 = new Pb().num(1, 3).num(2, 6);
                send(s, outer().msg(20, new Pb().msg(1, hex6).num(3, 1)));
                expect(20);
                send(s, outer().msg(30, new Pb().msg(1, hex6).num(2, 1)));
                expect(31);
            } catch (IOException e) {
                s.close();
                throw e;
            }
        }

        private static Pb outer() { return new Pb().num(1, 2).num(2, 200); }

        private void expect(int field) throws IOException {
            byte[] m = read(s);
            long st = num(m, 2);
            if (st == 402) throw new WrongCode();
            if (st != 200) throw new IOException("the TV said no (" + st + ")");
            if (field(m, field) == null) throw new IOException("unexpected answer from the TV");
        }

        /** Sends the code shown on the TV. A mistyped code is caught here, and the same pairing can be tried again. */
        void finish(String code) throws IOException {
            code = code.trim();
            if (!code.matches("[0-9a-fA-F]{6}")) throw new WrongCode();
            byte[] c = hex(code), hash;
            try {
                MessageDigest d = MessageDigest.getInstance("SHA-256");
                add(d, id.cert);
                add(d, (X509Certificate) s.getSession().getPeerCertificates()[0]);
                d.update(c, 1, 2);
                hash = d.digest();
            } catch (java.security.GeneralSecurityException e) {
                throw new IOException(e);
            }
            if (hash[0] != c[0]) throw new WrongCode();
            sent = true;
            send(s, outer().msg(40, new Pb().bytes(1, hash)));
            expect(41);
        }

        private static void add(MessageDigest d, X509Certificate c) {
            RSAPublicKey k = (RSAPublicKey) c.getPublicKey();
            for (BigInteger v : new BigInteger[]{k.getModulus(), k.getPublicExponent()}) {
                byte[] b = v.toByteArray();
                int skip = b.length > 1 && b[0] == 0 ? 1 : 0;
                d.update(b, skip, b.length - skip);
            }
        }

        /** Whether the TV is still waiting for the code (a code it refused itself ends the pairing). */
        boolean usable() { return !sent && !s.isClosed(); }

        @Override public void close() {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    // ---------------------------------------------------------------- the button

    /**
     * Presses the TV's power button once. Returns 1 if the TV then says it is on, 0 if off,
     * or -1 if the press was sent but the TV didn't say how it ended up.
     */
    static int togglePower(Id id, String host) throws IOException {
        SSLSocket s = null;
        boolean heard = false;
        try {
            try {
                s = connect(id, host, REMOTE_PORT, 2500, 5000);
                // The TV greets first; when it says whether it's on, it's ready for keys.
                while (true) {
                    byte[] m = read(s);
                    heard = true;
                    if (field(m, 40) != null) {
                        boolean was = num((byte[]) field(m, 40), 1) != 0;
                        send(s, new Pb().msg(10, new Pb().num(1, KEY_POWER).num(2, 3)));
                        return after(s, was);
                    }
                    answer(s, m);
                }
            } catch (javax.net.ssl.SSLException e) {
                throw new NotPaired(e);
            } catch (java.io.EOFException | java.net.SocketException e) {
                // With TLS 1.3 a TV that doesn't know the phone hangs up right after the handshake.
                if (s != null && !heard) throw new NotPaired(e);
                throw e;
            }
        } finally {
            if (s != null) s.close();
        }
    }

    /** Asks whether the TV is on, without pressing anything: true on, false off. */
    static boolean isOn(Id id, String host) throws IOException {
        SSLSocket s = null;
        boolean heard = false;
        try {
            try {
                s = connect(id, host, REMOTE_PORT, 2500, 5000);
                while (true) {
                    byte[] m = read(s);
                    heard = true;
                    Object st = field(m, 40);
                    if (st instanceof byte[]) return num((byte[]) st, 1) != 0;
                    answer(s, m);
                }
            } catch (javax.net.ssl.SSLException e) {
                throw new NotPaired(e);
            } catch (java.io.EOFException | java.net.SocketException e) {
                if (s != null && !heard) throw new NotPaired(e);
                throw e;
            }
        } finally {
            if (s != null) s.close();
        }
    }

    /** The key is already sent, so nothing that goes wrong here may look like a failure (a retry would undo it). */
    private static int after(SSLSocket s, boolean was) {
        try {
            long end = System.nanoTime() + 3_500_000_000L;
            while (true) {
                long left = (end - System.nanoTime()) / 1_000_000;
                if (left <= 0) return -1;
                s.setSoTimeout((int) left);
                byte[] m = read(s);
                Object st = field(m, 40);
                if (st instanceof byte[]) {
                    boolean on = num((byte[]) st, 1) != 0;
                    if (on != was) return on ? 1 : 0;
                } else answer(s, m);
            }
        } catch (IOException e) {
            return -1;
        }
    }

    private static void answer(SSLSocket s, byte[] m) throws IOException {
        Object v;
        if ((v = field(m, 1)) instanceof byte[]) {
            long mine = FEATURES & num((byte[]) v, 1);
            send(s, new Pb().msg(1, new Pb().num(1, mine).msg(2, new Pb().num(3, 1).str(4, "1").str(5, "atvremote").str(6, "1.0.0"))));
        } else if (field(m, 2) != null) {
            send(s, new Pb().msg(2, new Pb().num(1, FEATURES)));
        } else if ((v = field(m, 8)) instanceof byte[]) {
            send(s, new Pb().msg(9, new Pb().num(1, num((byte[]) v, 1))));
        }
    }
}
