package com.fanswitch.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Talks to Sensi's cloud the way its own web page does (worked out by github.com/iprak/sensi).
 * Not an official API. Plain Java, no Android.
 */
final class Sensi {
    /** The sign-in no longer works; the person has to sign in again. */
    static final class SignedOut extends IOException {
        SignedOut() { super("Signed out of Sensi. Sign in again."); }
    }

    /** Where the keys live. */
    interface Keys {
        String refresh();
        String access();
        long expires();
        void save(String refresh, String access, long expires);
    }

    static final class Fan {
        String id = "", name = "";
        /** known = its state has arrived. running = the blower is moving air right now. */
        boolean known, online, on, running, circulate, canCirculate;
        int minCycle = 10;
        /** "heating", "cooling" or "". */
        String doing = "";
        double temp = Double.NaN;
        String scale = "f";

        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("known", known).put("online", online)
                    .put("on", on).put("running", running).put("circulate", circulate).put("can", canCirculate)
                    .put("min", minCycle).put("doing", doing).put("scale", scale);
            if (!Double.isNaN(temp)) o.put("temp", temp);
            return o;
        }

        static Fan from(JSONObject o) {
            Fan f = new Fan();
            f.id = o.optString("id"); f.name = o.optString("name"); f.known = o.optBoolean("known");
            f.online = o.optBoolean("online"); f.on = o.optBoolean("on"); f.running = o.optBoolean("running");
            f.circulate = o.optBoolean("circulate"); f.canCirculate = o.optBoolean("can"); f.minCycle = o.optInt("min", 10);
            f.doing = o.optString("doing"); f.temp = o.optDouble("temp", Double.NaN); f.scale = o.optString("scale", "f");
            return f;
        }
    }

    static final class Result {
        final Map<String, Fan> fans = new LinkedHashMap<>();
        /** What went wrong, per thermostat. */
        final Map<String, String> errors = new LinkedHashMap<>();
    }

    // Swapped for a stand-in server in the tests.
    static String tokenUrl = "https://oauth.sensiapi.io/token";
    static String liveUrl = "wss://rt.sensiapi.io/thermostat/";
    // The key pair Sensi's own web page sends; the same for everybody, not a personal secret.
    private static final String APP = "fleet", APP_KEY = "JLFjJmketRhj>M9uoDhusYKyi?zUyNqhGB)H2XiwLEF#KcGKrRD2JZsDQ7ufNven";
    private static final String WANT = "capabilities=display_humidity,operating_mode_settings,fan_mode_settings,"
            + "indoor_equipment,outdoor_equipment,indoor_stages,outdoor_stages,continuous_backlight,degrees_fc,"
            + "display_time,keypad_lockout,temp_offset,compressor_lockout,boost,heat_cycle_rate,cool_cycle_rate,"
            + "aux_cycle_rate,early_start,min_heat_setpoint,max_heat_setpoint,min_cool_setpoint,max_cool_setpoint,"
            + "circulating_fan,humidity_control";
    private static final int CONNECT = 10000;
    private static final long LIST = 9000, ACK = 8000, AFTER = 1500;
    private static final Object REFRESH = new Object();

    private Sensi() { }

    // ---- keys

    /** A working access key; bad = one that was just turned down (or null). */
    private static String access(Keys k, String bad) throws IOException {
        synchronized (REFRESH) {
            if (k.refresh().isEmpty()) throw new SignedOut();
            String a = k.access();
            if (!a.isEmpty() && !a.equals(bad) && System.currentTimeMillis() < k.expires() - 60000) return a;
            String body = "client_id=" + APP + "&client_secret=" + URLEncoder.encode(APP_KEY, "UTF-8")
                    + "&grant_type=refresh_token&refresh_token=" + URLEncoder.encode(k.refresh(), "UTF-8");
            HttpURLConnection h = (HttpURLConnection) new URL(tokenUrl).openConnection();
            try {
                h.setConnectTimeout(CONNECT);
                h.setReadTimeout(CONNECT);
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
                h.setRequestProperty("Accept", "*/*");
                h.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
                int code = h.getResponseCode();
                if (code == 400 || code == 401 || code == 403) throw new SignedOut();
                if (code != 200) throw new IOException("Sensi's sign-in service answered " + code);
                JSONObject o = new JSONObject(read(h.getInputStream()));
                a = o.optString("access_token");
                if (a.isEmpty()) throw new IOException("Sensi sent no key");
                String r = o.optString("refresh_token");
                k.save(r.isEmpty() ? k.refresh() : r, a, System.currentTimeMillis() + o.optLong("expires_in", 0) * 1000);
                return a;
            } catch (JSONException e) {
                throw new IOException("Sensi's sign-in service sent something unexpected");
            } finally {
                h.disconnect();
            }
        }
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }

    // ---- the conversation

    /** Reads every thermostat, after switching the ones in want. Blocking, up to about 30 seconds. */
    static Result talk(Keys k, Map<String, Boolean> want, boolean offStopsCirculate) throws IOException {
        String key = access(k, null);
        try {
            return once(key, want, offStopsCirculate);
        } catch (Expired e) {
            try {
                return once(access(k, key), want, offStopsCirculate);
            } catch (Expired again) {
                throw new SignedOut();
            }
        }
    }

    private static final class Expired extends IOException { }

    private static Result once(String key, Map<String, Boolean> want, boolean offStopsCirculate) throws IOException {
        Result res = new Result();
        Wire w;
        try {
            w = new Wire(liveUrl + "?" + WANT + "&transport=websocket&EIO=4", "bearer " + key, CONNECT);
        } catch (Wire.Refused e) {
            if (e.code == 401 || e.code == 403) throw new Expired();
            throw e;
        }
        try (Wire wire = w) {
            Talk t = new Talk(wire, res);
            t.until(CONNECT, () -> t.opened);
            if (!t.opened) throw new IOException("Sensi didn't answer");
            // Names come first, states a moment later. An offline thermostat may never send one.
            t.until(LIST, () -> t.listed && (want.isEmpty() ? t.allKnown() : t.known(want.keySet())));
            if (!t.listed) throw new IOException("Sensi sent no thermostats");
            Map<Integer, String> waiting = new LinkedHashMap<>();
            for (Map.Entry<String, Boolean> e : want.entrySet()) {
                Fan f = res.fans.get(e.getKey());
                if (f == null) { res.errors.put(e.getKey(), "Not on this Sensi account"); continue; }
                if (f.known && !f.online) { res.errors.put(f.id, "Offline"); continue; }
                boolean on = e.getValue();
                try {
                    if (!on && f.circulate && offStopsCirculate) {
                        waiting.put(t.ask("set_circulating_fan", new JSONObject().put("icd_id", f.id).put("value",
                                new JSONObject().put("enabled", "off").put("duty_cycle", f.minCycle))), "c" + f.id);
                    }
                    waiting.put(t.ask("set_fan_mode", new JSONObject().put("icd_id", f.id)
                            .put("value", on ? "on" : "auto")), "f" + f.id);
                } catch (JSONException x) {
                    throw new IOException(x);
                }
            }
            if (!waiting.isEmpty()) {
                try {
                    t.until(ACK, () -> t.answers.keySet().containsAll(waiting.keySet()));
                } catch (IOException lost) {
                    // Sensi hung up; what it answered so far still counts
                }
                for (Map.Entry<Integer, String> e : waiting.entrySet()) {
                    String id = e.getValue().substring(1);
                    boolean mode = e.getValue().charAt(0) == 'f';
                    Fan f = res.fans.get(id);
                    String a = t.answers.get(e.getKey());
                    if (a == null) res.errors.put(id, "No answer from the thermostat");
                    else if (!a.isEmpty()) res.errors.put(id, "ThermostatOffline".equals(a) ? "Offline" : "Sensi said: " + a);
                    else if (mode) f.on = want.get(id);
                    else f.circulate = false;
                }
                // The thermostat reports back what it's really doing.
                if (res.errors.size() < want.size()) {
                    try { t.until(AFTER, () -> false); } catch (IOException ignored) { }
                }
            } else {
                t.until(200, () -> false);
            }
        }
        return res;
    }

    private interface Done { boolean yes(); }

    /** One Socket.IO connection. */
    private static final class Talk {
        final Wire w;
        final Result res;
        final Map<Integer, String> answers = new LinkedHashMap<>();
        boolean opened, listed;
        private int id = 0;

        Talk(Wire w, Result res) { this.w = w; this.res = res; }

        boolean allKnown() {
            for (Fan f : res.fans.values()) if (!f.known) return false;
            return true;
        }

        boolean known(Set<String> ids) {
            for (String i : new LinkedHashSet<>(ids)) {
                Fan f = res.fans.get(i);
                if (f == null || !f.known) return false;
            }
            return true;
        }

        int ask(String event, JSONObject data) throws IOException {
            int n = id++;
            w.send("42" + n + new JSONArray().put(event).put(data));
            return n;
        }

        void until(long ms, Done d) throws IOException {
            long end = System.nanoTime() + ms * 1000000;
            while (!d.yes()) {
                long left = (end - System.nanoTime()) / 1000000;
                if (left <= 0) return;
                String s = w.next(left);
                if (s != null) take(s);
            }
        }

        private void take(String s) throws IOException {
            if (s.isEmpty()) return;
            char a = s.charAt(0);
            if (a == '0') { w.send("40"); return; }
            if (a == '1') throw new IOException("Sensi closed the connection");
            if (a == '2') { w.send("3" + s.substring(1)); return; }
            if (a != '4' || s.length() < 2) return;
            char b = s.charAt(1);
            if (b == '0') { opened = true; return; }
            if (b == '1') throw new IOException("Sensi closed the connection");
            if (b == '4') {
                String l = s.toLowerCase(java.util.Locale.ROOT);
                if (l.contains("jwt") || l.contains("token") || l.contains("unauthorized")) throw new Expired();
                throw new IOException("Sensi refused the connection");
            }
            int i = 2;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            try {
                JSONArray arr = new JSONArray(s.substring(i));
                if (b == '3' && i > 2) answers.put(Integer.parseInt(s.substring(2, i)), problem(arr));
                else if (b == '2' && "state".equals(arr.optString(0))) {
                    JSONArray list = arr.optJSONArray(1);
                    if (list == null) return;
                    listed = true;
                    for (int n = 0; n < list.length(); n++) if (list.optJSONObject(n) != null) merge(res.fans, list.getJSONObject(n));
                }
            } catch (JSONException e) {
                // not something we understand; leave it
            }
        }
    }

    /** "" when the answer means it worked: [], [null, …] or [{…}] without an error. */
    static String problem(JSONArray a) {
        Object first = a.length() == 0 ? null : a.opt(0);
        if (first == null || first == JSONObject.NULL) return "";
        if (first instanceof JSONObject) {
            JSONObject o = (JSONObject) first;
            if (!o.has("error")) return a.length() > 1 ? "error" : "";
            JSONObject e = o.optJSONObject("error");
            String d = e == null ? o.optString("error") : e.optString("description");
            return d.isEmpty() ? "error" : d;
        }
        return a.length() > 1 ? String.valueOf(first) : "";
    }

    /** Adds what one message says about one thermostat. */
    static void merge(Map<String, Fan> fans, JSONObject o) {
        String id = o.optString("icd_id");
        if (id.isEmpty()) return;
        Fan f = fans.get(id);
        if (f == null) { f = new Fan(); f.id = id; fans.put(id, f); }
        JSONObject reg = o.optJSONObject("registration"), cap = o.optJSONObject("capabilities"), st = o.optJSONObject("state");
        if (reg != null && !reg.isNull("name")) f.name = reg.optString("name", f.name);
        if (f.name.isEmpty()) f.name = "Thermostat";
        JSONObject cc = cap == null ? null : cap.optJSONObject("circulating_fan");
        if (cc != null) { f.canCirculate = yes(cc.opt("capable")); f.minCycle = cc.optInt("min_duty_cycle", 10); }
        if (st == null || st.length() == 0) return;
        if (st.has("status")) f.online = "online".equals(st.optString("status"));
        if (st.has("fan_mode")) { f.on = "on".equals(st.optString("fan_mode")); f.known = true; }
        else if (st.has("status") && !f.online) f.known = true;
        JSONObject c = st.optJSONObject("circulating_fan");
        if (c != null) f.circulate = yes(c.opt("enabled"));
        if (st.has("display_temp") && !st.isNull("display_temp")) f.temp = st.optDouble("display_temp", f.temp);
        if (st.has("display_scale") && !st.isNull("display_scale")) f.scale = st.optString("display_scale", f.scale);
        JSONObject d = st.optJSONObject("demand_status"), r = st.optJSONObject("relay_status");
        if (d != null) {
            boolean heat = d.optInt("heat") > 0 || d.optInt("aux") > 0, cool = d.optInt("cool") > 0;
            f.doing = heat ? "heating" : cool ? "cooling" : "";
            f.running = heat || cool || d.optInt("fan") > 0 || r != null && yes(r.opt("g"));
        }
    }

    private static boolean yes(Object o) {
        return "on".equals(o) || "yes".equals(o) || Boolean.TRUE.equals(o);
    }

    /** The key inside whatever was pasted: the bare key, or the whole answer it came in. */
    static String keyIn(String s) {
        s = s.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"?refresh_token\"?\\s*[:=]\\s*\"?([^\"&,\\s}]+)").matcher(s);
        if (m.find()) return m.group(1);
        s = s.replaceAll("^\"|\",?$", "");
        return s.length() > 20 && !s.matches("(?s).*[\\s{}].*") ? s : "";
    }
}
