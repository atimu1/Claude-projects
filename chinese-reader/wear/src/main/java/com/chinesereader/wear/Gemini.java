package com.chinesereader.wear;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Calls the Gemini API (Google AI Studio key) and returns the JSON object the model writes. */
final class Gemini {
    static final class Err extends Exception { Err(String m) { super(m); } }

    /** One turn of a conversation: role is "user" or "model". */
    static final class Turn {
        final String role, text;
        Turn(String role, String text) { this.role = role; this.text = text; }
    }

    private Gemini() { }

    /** Blocking: call off the main thread. */
    static JSONObject ask(Store st, String system, List<Turn> turns) throws Err {
        String key = st.key();
        if (key.isEmpty()) throw new Err("Add your Gemini key in the phone app first (Chinese Reader → Galaxy Watch).");
        LinkedHashSet<String> models = new LinkedHashSet<>();
        models.add(st.model());
        models.add("gemini-3.6-flash");
        models.add("gemini-flash-latest");
        models.add("gemini-3.8-flash");
        Err last = new Err("Couldn't reach Gemini.");
        for (String m : models) {
            for (boolean thinking : new boolean[]{true, false}) {
                try {
                    String out = post(key, m, body(system, turns, thinking));
                    if (!m.equals(st.model())) st.setModel(m);
                    return parse(out);
                } catch (Err e) {
                    last = e;
                    String msg = e.getMessage();
                    if (msg.startsWith("404")) break;           // model not found: try the next one
                    if (msg.startsWith("400") && thinking) continue; // retry without the thinking setting
                    throw friendly(e);
                }
            }
        }
        throw friendly(last);
    }

    private static Err friendly(Err e) {
        String m = e.getMessage();
        if (m.startsWith("429")) return new Err("Gemini's free limit is used up for now. Try again in a minute (or tomorrow).");
        if (m.startsWith("400") && m.toLowerCase().contains("api key")) return new Err("Gemini says the key isn't valid. Check it in the phone app.");
        if (m.startsWith("403")) return new Err("Gemini refused the key (403). Check it in the phone app.");
        if (m.startsWith("net")) return new Err("No internet connection on the watch.");
        return new Err("Gemini error: " + (m.length() > 120 ? m.substring(0, 120) : m));
    }

    private static String body(String system, List<Turn> turns, boolean thinking) {
        try {
            JSONObject b = new JSONObject();
            b.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", system))));
            JSONArray c = new JSONArray();
            for (Turn t : turns) {
                c.put(new JSONObject().put("role", t.role)
                        .put("parts", new JSONArray().put(new JSONObject().put("text", t.text))));
            }
            b.put("contents", c);
            JSONObject g = new JSONObject().put("responseMimeType", "application/json");
            if (thinking) g.put("thinkingConfig", new JSONObject().put("thinkingLevel", "low"));
            b.put("generationConfig", g);
            return b.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private static String post(String key, String model, String body) throws Err {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent").openConnection();
            h.setRequestMethod("POST");
            h.setConnectTimeout(15000);
            h.setReadTimeout(45000);
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("x-goog-api-key", key);
            try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = h.getResponseCode();
            String text = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
            if (code >= 400) throw new Err(code + " " + errMessage(text));
            return text;
        } catch (Err e) {
            throw e;
        } catch (Exception e) {
            throw new Err("net " + e.getClass().getSimpleName());
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static String errMessage(String text) {
        try { return new JSONObject(text).getJSONObject("error").optString("message", text); }
        catch (Exception e) { return text; }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    private static JSONObject parse(String raw) throws Err {
        try {
            JSONArray parts = new JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts");
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.getJSONObject(i);
                if (p.optBoolean("thought")) continue;
                s.append(p.optString("text"));
            }
            String t = s.toString().trim().replaceAll("^```(json)?", "").replaceAll("```$", "").trim();
            int a = t.indexOf('{'), z = t.lastIndexOf('}');
            if (a >= 0 && z > a) t = t.substring(a, z + 1);
            return new JSONObject(t);
        } catch (Exception e) {
            throw new Err("parse: unexpected reply");
        }
    }

    static List<Turn> list(Turn... t) {
        List<Turn> l = new ArrayList<>();
        for (Turn x : t) l.add(x);
        return l;
    }
}
