package com.chinesereader.app;

import android.content.Context;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Sends the Gemini key and the word list to the Chinese Reader app on the watch. */
final class Wear {
    private Wear() { }

    /**
     * Accepts the reader's "Copy for watch" JSON, or plain lines like "旅行", "旅行 lǚxíng to travel"
     * or "旅行, 天气". Missing pinyin and meanings are filled in on the watch from its dictionary.
     */
    static JSONArray parseWords(String raw) {
        JSONArray out = new JSONArray();
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) return out;
        try {
            if (t.startsWith("[")) {
                JSONArray a = new JSONArray(t);
                for (int i = 0; i < a.length(); i++) {
                    Object o = a.get(i);
                    if (o instanceof JSONObject) out.put(o);
                    else out.put(new JSONObject().put("w", String.valueOf(o)));
                }
                return out;
            }
        } catch (Exception ignored) { }
        for (String line : t.split("[\\n,，、;；]+")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            try {
                String[] parts = line.split("\\t|\\s{2,}| - | – ");
                String first = parts[0].trim();
                int sp = first.indexOf(' ');
                String w = sp > 0 ? first.substring(0, sp) : first;
                String rest = sp > 0 ? first.substring(sp + 1).trim() : "";
                JSONObject o = new JSONObject().put("w", w);
                if (parts.length >= 3) { o.put("p", parts[1].trim()); o.put("e", parts[2].trim()); }
                else if (parts.length == 2) o.put("e", parts[1].trim());
                else if (!rest.isEmpty()) o.put("e", rest);
                out.put(o);
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Blocking. Returns a message for the screen. */
    static String send(Context c, String key, JSONArray words) {
        try {
            JSONObject o = new JSONObject();
            if (key != null && !key.isEmpty()) o.put("key", key);
            if (words.length() > 0) o.put("words", words);
            if (o.length() == 0) return "Nothing to send yet: add your key or some words.";
            byte[] data = o.toString().getBytes(StandardCharsets.UTF_8);
            List<Node> nodes = Tasks.await(Wearable.getNodeClient(c).getConnectedNodes(), 10, TimeUnit.SECONDS);
            if (nodes.isEmpty()) return "No watch connected. Check Bluetooth and the Galaxy Wearable app.";
            int ok = 0;
            for (Node n : nodes) {
                try {
                    Tasks.await(Wearable.getMessageClient(c).sendMessage(n.getId(), "/cr/sync", data), 10, TimeUnit.SECONDS);
                    ok++;
                } catch (Exception ignored) { }
            }
            if (ok == 0) return "Couldn't reach the watch app. Is Chinese Reader installed on the watch?";
            return "Sent to your watch ✓" + (words.length() > 0 ? " (" + words.length() + " words)" : "");
        } catch (Exception e) {
            return "Couldn't send: " + e.getClass().getSimpleName()
                    + ". Make sure Google Play services and the Galaxy Wearable app are set up.";
        }
    }
}
