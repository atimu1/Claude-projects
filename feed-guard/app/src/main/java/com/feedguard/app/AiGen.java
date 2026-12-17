package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

/**
 * Writes posts with AI and paints a picture for each, in the background, and saves them on
 * the phone. Text: Claude when an API key is set, otherwise Pollinations' free text service.
 * Pictures: Pollinations' free image service (one picture per ~45 s, with a small logo).
 */
final class AiGen {
    static volatile boolean running;
    static volatile String status = "";

    private static final String POLL_TEXT = "https://text.pollinations.ai/openai";
    private static final String POLL_IMAGE = "https://image.pollinations.ai/prompt/";
    private static final String CLAUDE = "https://api.anthropic.com/v1/messages";
    private static final String CLAUDE_MODEL = "claude-haiku-5-5";

    private AiGen() {}

    static synchronized void start(Context c) {
        if (running) return;
        running = true;
        status = "Starting…";
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                run(app);
            } catch (Exception e) {
                status = "Stopped: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                running = false;
            }
        }, "ai-gen").start();
    }

    /** Folder of the newest batch, or null. */
    static File currentDir(Context c) {
        String d = c.getSharedPreferences("guard", 0).getString("ai_dir", null);
        if (d == null) return null;
        File f = new File(d);
        return f.isDirectory() ? f : null;
    }

    private static void run(Context c) throws Exception {
        SharedPreferences p = c.getSharedPreferences("guard", 0);
        int n = p.getInt("ai_count", 10);
        List<String> themes = Feed.lines(p.getString("themes", ""));
        List<String> own = Feed.paragraphsOf(p.getString("own_posts", ""));
        String key = p.getString("claude_key", "").trim();

        status = key.isEmpty() ? "Writing posts (free AI)…" : "Writing posts with Claude…";
        String prompt = prompt(themes, own, n);
        String raw = key.isEmpty() ? pollinationsText(prompt) : claudeText(key, prompt);
        JSONObject json = new JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1));

        JSONArray items = new JSONArray();
        JSONArray posts = json.optJSONArray("posts");
        if (posts != null)
            for (int i = 0; i < posts.length() && i < n; i++) {
                JSONObject o = posts.getJSONObject(i);
                if (o.optString("text").isEmpty()) continue;
                items.put(new JSONObject()
                        .put("text", o.optString("text"))
                        .put("caption", o.optString("caption"))
                        .put("handle", o.optString("handle", "future.you"))
                        .put("image", o.optString("image", o.optString("text"))));
            }
        JSONArray ownArr = json.optJSONArray("own");
        if (ownArr != null)
            for (int i = 0; i < ownArr.length(); i++) {
                JSONObject o = ownArr.getJSONObject(i);
                if (o.optString("line").isEmpty()) continue;
                items.put(new JSONObject()
                        .put("text", o.optString("line"))
                        .put("own", true)
                        .put("caption", "Your words. Your reminder.")
                        .put("handle", "you")
                        .put("image", o.optString("image", o.optString("line"))));
            }
        if (items.length() == 0) throw new Exception("the AI didn't return any posts, try again");

        File root = new File(c.getFilesDir(), "ai");
        File dir = new File(root, String.valueOf(System.currentTimeMillis()));
        if (!dir.mkdirs()) throw new Exception("couldn't save on the phone");

        JSONArray done = new JSONArray();
        Random r = new Random();
        long lastCall = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            status = "Painting picture " + (i + 1) + " of " + items.length()
                    + " (the free service allows one about every 45 seconds)…";
            long wait = lastCall + 46000 - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            File img = new File(dir, i + ".jpg");
            lastCall = System.currentTimeMillis();
            if (!image(it.getString("image"), r.nextInt(1_000_000), img)) continue;
            it.put("file", img.getAbsolutePath());
            done.put(it);
            write(new File(dir, "posts.json"), done.toString());
            if (done.length() == 1) switchTo(c, dir);   // show new posts as soon as one is ready
        }
        if (done.length() == 0) throw new Exception("no pictures came back, try again later");
        switchTo(c, dir);
        p.edit().putLong("ai_last", System.currentTimeMillis()).apply();
        status = "Done: " + done.length() + " AI posts ready.";
    }

    /** Makes dir the live batch and deletes older ones. */
    private static void switchTo(Context c, File dir) {
        c.getSharedPreferences("guard", 0).edit().putString("ai_dir", dir.getAbsolutePath()).apply();
        File[] old = dir.getParentFile().listFiles();
        if (old == null) return;
        for (File f : old) {
            if (f.equals(dir)) continue;
            File[] in = f.listFiles();
            if (in != null) for (File x : in) x.delete();
            f.delete();
        }
    }

    private static String prompt(List<String> themes, List<String> own, int n) {
        StringBuilder b = new StringBuilder();
        b.append("Themes and ideas I want to focus on: ")
                .append(themes.isEmpty() ? "real life over screens, discipline, my goals, the people I love"
                        : String.join(", ", themes))
                .append(".\n\nWrite ").append(n).append(" posts for a motivational feed that I see when I open "
                + "Instagram or Facebook instead of their feed. Each post should pull me off my phone toward one "
                + "of my themes: direct, warm, specific, not cheesy, under 22 words. Spread them across the themes. "
                + "Original lines only, no quotes from real people.\n");
        if (!own.isEmpty()) {
            b.append("\nAlso describe one picture for each of these lines I wrote myself:\n");
            for (String o : own) b.append("- ").append(o).append('\n');
        }
        b.append("\nFor every picture: a vivid photographic scene that fits the words, cinematic light, "
                + "no people's faces, no words, no letters, no logos.\n\n"
                + "Reply with only this JSON:\n"
                + "{\"posts\":[{\"text\":\"…\",\"caption\":\"under 12 words, may end with 1-3 hashtags\","
                + "\"handle\":\"short lowercase account name with dots\",\"image\":\"picture description\"}],"
                + "\"own\":[{\"line\":\"the exact line\",\"image\":\"picture description\"}]}");
        return b.toString();
    }

    private static final String SYSTEM = "You write short, original motivational posts that help someone "
            + "spend less time scrolling and more time on what matters to them. You reply with JSON only.";

    private static String pollinationsText(String prompt) throws Exception {
        JSONObject body = new JSONObject()
                .put("messages", new JSONArray()
                        .put(new JSONObject().put("role", "system").put("content", SYSTEM))
                        .put(new JSONObject().put("role", "user").put("content", prompt)))
                .put("seed", new Random().nextInt(1_000_000));
        String out = post(POLL_TEXT, body.toString(), null);
        try {
            return new JSONObject(out).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content");
        } catch (Exception notOpenAiShape) {
            return out;
        }
    }

    private static String claudeText(String key, String prompt) throws Exception {
        JSONObject body = new JSONObject()
                .put("model", CLAUDE_MODEL)
                .put("max_tokens", 3000)
                .put("system", SYSTEM)
                .put("messages", new JSONArray()
                        .put(new JSONObject().put("role", "user").put("content", prompt)));
        String out = post(CLAUDE, body.toString(), key);
        return new JSONObject(out).getJSONArray("content").getJSONObject(0).getString("text");
    }

    private static String post(String url, String json, String claudeKey) throws Exception {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(20000);
            h.setReadTimeout(120000);
            h.setDoOutput(true);
            h.setRequestMethod("POST");
            h.setRequestProperty("Content-Type", "application/json");
            if (claudeKey != null) {
                h.setRequestProperty("x-api-key", claudeKey);
                h.setRequestProperty("anthropic-version", "2023-06-01");
            }
            try (OutputStream o = h.getOutputStream()) {
                o.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = h.getResponseCode();
            if ((code == 402 || code == 429) && attempt < 3) {
                h.disconnect();
                Thread.sleep(retryAfter(h, 35));
                continue;
            }
            InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
            String body = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
            h.disconnect();
            if (code >= 400) {
                if (claudeKey != null && (code == 401 || code == 403)) throw new Exception("Claude API key was refused");
                throw new Exception("AI service answered " + code);
            }
            return body;
        }
    }

    private static boolean image(String desc, int seed, File out) throws Exception {
        String q = desc + ", cinematic photograph, no text";
        String url = POLL_IMAGE + URLEncoder.encode(q, "UTF-8").replace("+", "%20")
                + "?width=640&height=768&seed=" + seed + "&safe=true";
        for (int attempt = 0; attempt < 4; attempt++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(20000);
            h.setReadTimeout(120000);
            int code = h.getResponseCode();
            if (code == 402 || code == 429) {
                long ms = retryAfter(h, 46);
                h.disconnect();
                status = "Waiting for the free picture service…";
                Thread.sleep(ms);
                continue;
            }
            if (code != 200) { h.disconnect(); return false; }
            byte[] data;
            try (InputStream in = h.getInputStream()) { data = readAll(in); }
            h.disconnect();
            if (data.length < 2000) return false;
            write(out, data);
            return true;
        }
        return false;
    }

    private static long retryAfter(HttpURLConnection h, int defSeconds) {
        try {
            return Math.min(180, Integer.parseInt(h.getHeaderField("Retry-After").trim())) * 1000L + 1000;
        } catch (Exception e) {
            return defSeconds * 1000L;
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static void write(File f, String s) throws Exception { write(f, s.getBytes(StandardCharsets.UTF_8)); }

    private static void write(File f, byte[] data) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); }
    }
}
