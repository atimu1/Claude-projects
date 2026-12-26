package com.voicetype.app;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Sends a recording to Groq's Whisper model and returns the text. Blocking: call off the main thread. */
final class Groq {
    private static final String URL_STT = "https://api.groq.com/openai/v1/audio/transcriptions";
    static final String MODEL = "whisper-large-v3-turbo";

    private Groq() {}

    static String transcribe(File audio, String apiKey, boolean english, String vocab) throws IOException {
        String boundary = "----vt" + System.nanoTime();
        HttpURLConnection h = (HttpURLConnection) new URL(URL_STT).openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        h.setRequestProperty("Authorization", "Bearer " + apiKey);
        h.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (OutputStream out = h.getOutputStream()) {
            field(out, boundary, "model", MODEL);
            field(out, boundary, "response_format", "json");
            field(out, boundary, "temperature", "0");
            // Names and words you want spelled your way.
            if (vocab != null && !vocab.trim().isEmpty()) field(out, boundary, "prompt", vocab.trim());
            if (english) field(out, boundary, "language", "en");
            boolean wav = audio.getName().endsWith(".wav");
            write(out, "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + (wav ? "speech.wav" : "speech.m4a") + "\"\r\n"
                    + "Content-Type: " + (wav ? "audio/wav" : "audio/mp4") + "\r\n\r\n");
            try (InputStream in = new FileInputStream(audio)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            write(out, "\r\n--" + boundary + "--\r\n");
        }

        int code = h.getResponseCode();
        String body = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
        h.disconnect();
        if (code == 401) throw new IOException("Groq key was rejected. Check it in Voice Type.");
        if (code == 429) throw new IOException("Groq free limit reached. Try again in a bit.");
        if (code >= 400) {
            String msg = body;
            try { msg = new JSONObject(body).getJSONObject("error").getString("message"); }
            catch (Exception ignored) { }
            throw new IOException("Groq error " + code + ": " + msg);
        }
        try {
            return new JSONObject(body).optString("text", "").trim();
        } catch (Exception e) {
            throw new IOException("Unexpected reply from Groq");
        }
    }

    private static void field(OutputStream out, String b, String name, String value) throws IOException {
        write(out, "--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n");
    }

    private static void write(OutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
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
