package com.edgegestures.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Saves the name you pick to edge-gestures/app-name.txt in the GitHub repo, so the next build can use it. */
final class NameSync {
    interface Done { void done(boolean ok, String msg); }

    static final String FILE = "https://api.github.com/repos/atimu1/Claude-projects/contents/edge-gestures/app-name.txt";

    static void push(Context c, String token, String name, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            String msg;
            try {
                String sha = null;
                HttpURLConnection g = open(FILE + "?ref=main", "GET", token);
                int gc = g.getResponseCode();
                if (gc == 200) sha = new JSONObject(read(g.getInputStream())).optString("sha", null);
                else if (gc == 401 || gc == 403) throw new Exception("GitHub didn't accept the key (" + gc + ")");
                g.disconnect();

                JSONObject body = new JSONObject();
                body.put("message", "App name: " + name);
                body.put("content", Base64.encodeToString((name + "\n").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                body.put("branch", "main");
                if (sha != null) body.put("sha", sha);
                HttpURLConnection p = open(FILE, "PUT", token);
                p.setDoOutput(true);
                try (OutputStream o = p.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                int pc = p.getResponseCode();
                ok = pc == 200 || pc == 201;
                msg = ok ? "Saved to GitHub" : pc == 401 || pc == 403 || pc == 404
                        ? "GitHub didn't accept the key (" + pc + "). It needs Contents: Read and write on Claude-projects."
                        : "GitHub answered " + pc;
                p.disconnect();
            } catch (Exception e) {
                msg = e.getMessage() == null ? "Couldn't reach GitHub" : e.getMessage();
            }
            final boolean fOk = ok;
            final String fMsg = msg;
            main.post(() -> done.done(fOk, fMsg));
        }).start();
    }

    private static HttpURLConnection open(String url, String method, String token) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod(method);
        h.setConnectTimeout(15000);
        h.setReadTimeout(15000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setRequestProperty("Authorization", "Bearer " + token);
        h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        return h;
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }
}
