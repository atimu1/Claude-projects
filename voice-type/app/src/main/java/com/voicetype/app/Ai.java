package com.voicetype.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Rewrites a transcript into a message, email or notes with a Groq chat model (free plan). */
final class Ai {
    private static final String URL_CHAT = "https://api.groq.com/openai/v1/chat/completions";
    /** Tried in order; Groq retires models now and then, so there is a backup. */
    private static final String[] MODELS = {"openai/gpt-oss-120b", "openai/gpt-oss-20b"};

    private Ai() {}

    /** Blocking. Returns the rewritten text. */
    static String rewrite(String transcript, String system, String apiKey) throws IOException {
        IOException last = null;
        for (String model : MODELS) {
            try {
                return call(model, transcript, system, apiKey);
            } catch (ModelGone e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("No AI model available");
    }

    private static final class ModelGone extends IOException {
        ModelGone(String m) { super(m); }
    }

    private static String call(String model, String transcript, String system, String apiKey)
            throws IOException {
        JSONObject body = new JSONObject();
        try {
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "system").put("content", system));
            msgs.put(new JSONObject().put("role", "user").put("content", "Transcript:\n" + transcript));
            body.put("model", model);
            body.put("messages", msgs);
            body.put("temperature", 0.3);
            body.put("max_completion_tokens", 4096);
            body.put("reasoning_effort", "low");
        } catch (Exception e) {
            throw new IOException("Couldn't build request");
        }

        HttpURLConnection h = (HttpURLConnection) new URL(URL_CHAT).openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        h.setRequestProperty("Authorization", "Bearer " + apiKey);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream out = h.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = h.getResponseCode();
        String resp = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
        h.disconnect();

        if (code >= 400) {
            String msg = resp;
            try { msg = new JSONObject(resp).getJSONObject("error").getString("message"); }
            catch (Exception ignored) { }
            if (code == 404 || msg.contains("decommissioned") || msg.contains("does not exist")) {
                throw new ModelGone(msg);
            }
            if (code == 401) throw new IOException("Groq key was rejected. Check it in Voice Type.");
            if (code == 429) throw new IOException("Groq free limit reached. Try again in a bit.");
            throw new IOException("AI error " + code + ": " + msg);
        }
        try {
            String text = new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content", "").trim();
            if (text.startsWith("```")) {
                text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "").trim();
            }
            return text;
        } catch (Exception e) {
            throw new IOException("Unexpected reply from Groq");
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
