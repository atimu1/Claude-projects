package com.edgegestures.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** The living room TV's power button. Works over the home Wi-Fi, straight to the Google TV plugged into it. */
final class Tv {
    static final String CODE = "tv";
    static final String NAME = "Living room TV";
    /** The apps-panel entry for the button, the same as an app with more than one icon. */
    static final String ENTRY = "com.edgegestures.app/com.edgegestures.app.TvActivity";

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile boolean busy;
    /** What the widget says for a moment after a tap; null the rest of the time. */
    static volatile String status;

    private Tv() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tv", Context.MODE_PRIVATE); }

    static boolean paired(Context c) { return !prefs(c).getString("host", "").isEmpty(); }

    /** This phone's identity for the TV, made the first time it's needed. Blocking. */
    static synchronized AtvLink.Id id(Context c) throws Exception {
        String s = prefs(c).getString("id", "");
        if (!s.isEmpty()) return AtvLink.Id.load(s);
        AtvLink.Id id = AtvLink.Id.create();
        prefs(c).edit().putString("id", id.save()).commit();
        return id;
    }

    static void remember(Context c, String host, String certName) {
        prefs(c).edit().putString("host", host).putString("cert", certName).apply();
    }

    static void forget(Context c) {
        prefs(c).edit().remove("host").remove("cert").apply();
    }

    // ---------------------------------------------------------------- the button

    static void toggle(Context any) {
        Context c = any.getApplicationContext();
        if (!paired(c)) {
            Toast.makeText(c, "Connect your TV first (one time)", Toast.LENGTH_LONG).show();
            try {
                c.startActivity(new Intent(c, MainActivity.class).putExtra("open_tv", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } catch (RuntimeException ignored) { }
            return;
        }
        if (busy) return;   // a second tap while the first is on its way would switch it straight back
        busy = true;
        show(c, "TV…");
        new Thread(() -> {
            String say;
            String brief = "TV";
            try {
                int r = press(c);
                if (r == 1 || r == 0) setState(c, r);
                else H.postDelayed(() -> check(c), 2500);   // pressed, but the TV didn't say: ask it
                say = r == 1 ? NAME + " on" : r == 0 ? NAME + " off" : NAME + ": power pressed";
                brief = r == 1 ? "TV on" : r == 0 ? "TV off" : "Sent";
            } catch (AtvLink.NotPaired e) {
                say = "The TV doesn't know this phone anymore. Connect it again in " + Store.name(c) + " → Button Mapping → TV.";
                brief = "Reconnect";
            } catch (Exception e) {
                say = wifi(c).isEmpty() ? "Join your home Wi-Fi to use the TV button" : "Can't reach the TV. Check it's plugged in and on the same Wi-Fi.";
                brief = "No TV";
            }
            String s = say, b = brief;
            H.post(() -> {
                busy = false;
                Toast.makeText(c, s, s.length() > 40 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                show(c, b);
                H.postDelayed(() -> { if (!busy) show(c, null); }, 4000);
            });
        }).start();
    }

    /** Whether the TV is on as far as this phone knows: 1 on, 0 off, -1 not known. */
    static int state(Context c) { return prefs(c).getInt("state", -1); }

    static void setState(Context c, int s) {
        prefs(c).edit().putInt("state", s).putLong("state_at", System.currentTimeMillis()).apply();
        TvWidget.refresh(c);
    }

    private static volatile boolean checking;

    /** Asks the TV whether it's on (nothing is pressed) and updates the widget. Quiet if it can't. */
    static void check(Context any) {
        Context c = any.getApplicationContext();
        if (!paired(c) || busy || checking) return;
        new Thread(() -> ask(c)).start();
    }

    /** The same, blocking; off the main thread. */
    static void ask(Context any) {
        Context c = any.getApplicationContext();
        synchronized (Tv.class) {
            if (!paired(c) || busy || checking) return;
            checking = true;
        }
        int s = -2;
        try {
            s = AtvLink.isOn(id(c), prefs(c).getString("host", "")) ? 1 : 0;
        } catch (Exception ignored) { }
        int r = s;
        H.post(() -> {
            checking = false;
            if (r >= 0) setState(c, r);
        });
    }

    /** Checks again if what's known is more than a minute old. */
    static void checkIfStale(Context c) {
        if (System.currentTimeMillis() - prefs(c).getLong("state_at", 0) > 60_000) check(c);
    }

    private static void show(Context c, String s) {
        status = s;
        TvWidget.refresh(c);
    }

    private static int press(Context c) throws Exception {
        AtvLink.Id id = id(c);
        String host = prefs(c).getString("host", "");
        try {
            return AtvLink.togglePower(id, host);
        } catch (IOException first) {
            // The router may have given the TV a new address (or its old one to something else): look for it.
            String want = prefs(c).getString("cert", "");
            for (String h : scan(c)) {
                if (h.equals(host)) continue;
                String name;
                try { name = AtvLink.certName(id, h); } catch (IOException e) { continue; }
                if (!name.equals(want)) continue;
                remember(c, h, want);
                return AtvLink.togglePower(id, h);
            }
            throw first;
        }
    }

    // ---------------------------------------------------------------- finding TVs

    /** This phone's own Wi-Fi addresses. Mobile data and VPNs don't count. */
    @SuppressWarnings("deprecation")
    private static List<Inet4Address> wifi(Context c) {
        List<Inet4Address> out = new ArrayList<>();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            LinkProperties lp = cm.getLinkProperties(n);
            if (nc == null || lp == null || nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            for (LinkAddress a : lp.getLinkAddresses())
                if (a.getAddress() instanceof Inet4Address) out.add((Inet4Address) a.getAddress());
        }
        return out;
    }

    static boolean onWifi(Context c) { return !wifi(c).isEmpty(); }

    /** Every address near this phone's that answers on the TV remote port. Takes about 3 seconds. */
    private static List<String> scan(Context c) {
        List<String> found = java.util.Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(64);
        for (Inet4Address me : wifi(c)) {
            String ip = me.getHostAddress();
            String net = ip.substring(0, ip.lastIndexOf('.') + 1);
            for (int i = 1; i < 255; i++) {
                String h = net + i;
                if (h.equals(ip)) continue;
                pool.execute(() -> {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(h, AtvLink.REMOTE_PORT), 700);
                        if (!found.contains(h)) found.add(h);
                    } catch (IOException ignored) { }
                });
            }
        }
        pool.shutdown();
        try { pool.awaitTermination(8, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return new ArrayList<>(found);
    }

    /** All Google TVs on the Wi-Fi: {address, name}. Asks for names the way Google Home does, and also checks each address. Blocking. */
    static List<String[]> find(Context any) throws Exception {
        Context c = any.getApplicationContext();
        AtvLink.Id id = id(c);
        Names names = new Names(c);
        List<String[]> out = new ArrayList<>();
        try {
            names.start();
            long start = System.currentTimeMillis();
            List<String> hosts = scan(c);
            long left = 4000 - (System.currentTimeMillis() - start);
            if (left > 0) Thread.sleep(left);
            for (String h : names.byHost.keySet()) if (!hosts.contains(h)) hosts.add(h);
            for (String h : hosts) {
                String n = names.byHost.get(h);
                if (n == null) {
                    try { n = AtvLink.modelOf(AtvLink.certName(id, h)); } catch (IOException e) { n = "Google TV"; }
                }
                out.add(new String[]{h, n});
            }
        } finally {
            names.stop();
        }
        // the living room one first
        java.util.Collections.sort(out, (a, b) -> {
            boolean x = a[1].toLowerCase().contains("living"), y = b[1].toLowerCase().contains("living");
            return x != y ? (x ? -1 : 1) : a[1].compareToIgnoreCase(b[1]);
        });
        return out;
    }

    /** Listens for the names TVs announce ("Living Room TV"). Android can only look up one address at a time. */
    @SuppressWarnings("deprecation")
    private static final class Names implements NsdManager.DiscoveryListener {
        final Map<String, String> byHost = new ConcurrentHashMap<>();
        private final NsdManager nsd;
        private final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>();
        private boolean resolving, started;

        Names(Context c) { nsd = c.getSystemService(NsdManager.class); }

        void start() {
            try {
                nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, this);
                started = true;
            } catch (RuntimeException ignored) { }
        }

        void stop() {
            if (started) try { nsd.stopServiceDiscovery(this); } catch (RuntimeException ignored) { }
        }

        private synchronized void next() {
            NsdServiceInfo s = resolving ? null : queue.poll();
            if (s == null) return;
            resolving = true;
            try {
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onServiceResolved(NsdServiceInfo r) {
                        if (r.getHost() instanceof Inet4Address) byHost.put(r.getHost().getHostAddress(), r.getServiceName());
                        done();
                    }
                    @Override public void onResolveFailed(NsdServiceInfo r, int e) { done(); }
                });
            } catch (RuntimeException e) {
                resolving = false;
            }
        }

        private synchronized void done() { resolving = false; next(); }

        @Override public synchronized void onServiceFound(NsdServiceInfo s) { queue.add(s); next(); }
        @Override public void onServiceLost(NsdServiceInfo s) { }
        @Override public void onDiscoveryStarted(String t) { }
        @Override public void onDiscoveryStopped(String t) { }
        @Override public void onStartDiscoveryFailed(String t, int e) { started = false; }
        @Override public void onStopDiscoveryFailed(String t, int e) { }
    }
}
