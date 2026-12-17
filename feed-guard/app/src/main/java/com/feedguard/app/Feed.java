package com.feedguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Builds the motivational posts shown on the cover, from your themes and your own lines. */
final class Feed {
    static final class Post {
        final String text, handle, caption;
        final int scene;
        final long seed;
        final String image;   // AI picture on the phone, or null to draw a scene

        Post(String text, String handle, String caption, int scene, long seed) {
            this(text, handle, caption, scene, seed, null);
        }

        Post(String text, String handle, String caption, int scene, long seed, String image) {
            this.text = text; this.handle = handle; this.caption = caption; this.scene = scene; this.seed = seed;
            this.image = image;
        }
    }

    // Scenes drawn by PostView.
    static final int MOUNTAIN = 0, OCEAN = 1, CITY = 2, NIGHT = 3, FOREST = 4, ROAD = 5,
            LIGHTHOUSE = 6, SKY = 7, SUNRISE = 8, SCENES = 9;

    static final String[] DEFAULT_LINES = {
            "The feed was built to keep you here. You were built for more.",
            "Close the app. Your real life doesn't have a refresh button.",
            "Nobody on this screen is going to build your future for you.",
            "Every scroll is a vote for someone else's dream.",
            "Ten focused minutes beat an hour of scrolling.",
            "Your attention is the most valuable thing you own. Spend it on purpose.",
            "Put the phone down. Go do the thing you keep putting off.",
            "The people you love are not in this feed.",
            "Bored is fine. Bored is where ideas start.",
            "You don't need to see what everyone else is doing. Do your thing.",
            "Small steps today. Big life later.",
            "What would future you want you to do right now?",
            "This moment is yours. Don't hand it to an algorithm.",
            "Discipline is choosing what you want most over what you want now.",
            "One more scroll won't change your life. One more rep, call or page might.",
            "The best version of your day starts when you leave this app.",
            "Comparison is the thief of time too.",
            "Go outside. The real feed has better lighting.",
            "Build something today that you'd be proud to show tomorrow.",
            "Unplug from the loop. Plug into your goals.",
    };

    private static final String[] TEMPLATES = {
            "Nobody ever got better at {t} by watching someone else's highlights.",
            "This scroll won't move {t} forward. Ten minutes on it will.",
            "{T} is waiting. The feed isn't worth the trade.",
            "Close the app. Give the next 15 minutes to {t}.",
            "Future you will thank you for every hour you gave {t} instead of strangers.",
            "What's one small step on {t} you can take before you open this again?",
            "The algorithm wants your attention. {T} deserves it.",
            "You can scroll later. {T} compounds now.",
            "Five minutes on {t} beats fifty on the feed.",
            "Pick {t} back up right where you left off.",
            "Be the person who shows up for {t} today.",
            "Every great story about {t} starts with someone putting their phone down.",
    };

    private static final String[] CAPTIONS = {
            "Tap Leave app and go do it.",
            "This is your sign.",
            "Saved for the moment you needed it.",
            "Real life > reels.",
            "Your move.",
            "Screen off. Life on.",
    };

    private static final String[][] KEYWORDS = {
            {"money", "deal", "invest", "business", "real estate", "property", "sales", "client",
                    "career", "work", "job", "airbnb", "rent", "income", "wealth", "save"},
            {"health", "fitness", "gym", "run", "body", "sleep", "workout", "diet", "strong", "walk"},
            {"family", "kids", "love", "wife", "husband", "mom", "dad", "friend", "partner", "home"},
            {"learn", "study", "chinese", "read", "book", "skill", "language", "school", "class", "code"},
            {"focus", "discipline", "build", "goal", "habit", "project", "create", "make"},
            {"free", "matrix", "escape", "travel", "adventure", "explore"},
            {"faith", "god", "pray", "peace", "calm", "mind", "grateful", "spirit"},
            {"nature", "outdoor", "hike", "fish", "camp", "garden", "bird"},
    };
    private static final int[] KEYWORD_SCENE = {CITY, MOUNTAIN, SUNRISE, NIGHT, LIGHTHOUSE, SKY, OCEAN, FOREST};

    private Feed() {}

    /** The scene that fits a line of text best, or a varied one when nothing matches. */
    static int sceneFor(String text, long seed) {
        String l = text.toLowerCase(Locale.US);
        for (int i = 0; i < KEYWORDS.length; i++)
            for (String k : KEYWORDS[i])
                if (l.contains(k)) return KEYWORD_SCENE[i];
        return (int) (((seed % SCENES) + SCENES) % SCENES);
    }

    static List<String> lines(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw.split("[\\n,;]")) {
            s = s.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static List<String> paragraphsOf(String raw) { return paragraphs(raw); }

    private static List<String> paragraphs(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw.split("\\n")) {
            s = s.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static String handleFor(String theme) {
        String h = theme.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", ".").replaceAll("^\\.|\\.$", "");
        if (h.isEmpty()) h = "future.you";
        if (h.length() > 18) h = h.substring(0, 18);
        return h + ".daily";
    }

    /** "real.estate.daily" -> "Real Estate Daily", "you" -> "You", for the Facebook look. */
    static String displayName(String handle) {
        StringBuilder b = new StringBuilder();
        for (String part : handle.split("[._\\s]+")) {
            if (part.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return b.length() == 0 ? "Future You" : b.toString();
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** All posts for the current settings, shuffled the same way all day. */
    static List<Post> build(Context c) {
        SharedPreferences p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
        List<String> themes = lines(p.getString("themes", ""));
        List<String> own = paragraphs(p.getString("own_posts", ""));
        boolean builtIn = p.getBoolean("builtin_posts", true);
        long day = System.currentTimeMillis() / 86400000L;
        Random r = new Random(day * 31 + p.getInt("shuffle", 0));
        List<Post> out = new ArrayList<>();

        // AI posts and AI pictures for your own lines, when they've been made.
        List<Post> ai = new ArrayList<>();
        java.util.Map<String, String> ownPics = new java.util.HashMap<>();
        java.io.File dir = p.getBoolean("ai_on", true) ? AiGen.currentDir(c) : null;
        if (dir != null) {
            try {
                java.io.File f = new java.io.File(dir, "posts.json");
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                    int off = 0, n;
                    while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
                }
                org.json.JSONArray arr = new org.json.JSONArray(new String(b, "UTF-8"));
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    String file = o.optString("file");
                    if (file.isEmpty() || !new java.io.File(file).exists()) continue;
                    if (o.optBoolean("own")) { ownPics.put(o.optString("text"), file); continue; }
                    long seed = r.nextLong();
                    ai.add(new Post(o.optString("text"), o.optString("handle", "future.you"),
                            o.optString("caption"), sceneFor(o.optString("text"), seed), seed, file));
                }
            } catch (Exception ignored) { }
        }

        for (String line : own) {
            long seed = r.nextLong();
            out.add(new Post(line, "you", "Your words. Your reminder.", sceneFor(line, seed), seed,
                    ownPics.get(line)));
        }
        for (String t : themes) {
            List<String> tpl = new ArrayList<>();
            Collections.addAll(tpl, TEMPLATES);
            Collections.shuffle(tpl, r);
            for (int i = 0; i < 4; i++) {
                String text = tpl.get(i).replace("{t}", t).replace("{T}", cap(t));
                long seed = r.nextLong();
                out.add(new Post(text, handleFor(t),
                        "#" + t.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "") + " " + CAPTIONS[r.nextInt(CAPTIONS.length)],
                        sceneFor(t, seed), seed));
            }
        }
        if (builtIn || (out.isEmpty() && ai.isEmpty())) {
            for (String line : DEFAULT_LINES) {
                long seed = r.nextLong();
                out.add(new Post(line, "future.you", CAPTIONS[r.nextInt(CAPTIONS.length)],
                        sceneFor(line, seed), seed));
            }
        }
        Collections.shuffle(out, r);
        // AI posts lead; the rest follow.
        Collections.shuffle(ai, r);
        ai.addAll(out);
        return ai;
    }

    /** The cover's headline: your message, or a motivational line that changes each time. */
    static String message(Context c, Random r) {
        SharedPreferences p = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
        List<String> mine = paragraphs(p.getString("cover_msg", ""));
        if (!mine.isEmpty()) return mine.get(r.nextInt(mine.size()));
        return DEFAULT_LINES[r.nextInt(DEFAULT_LINES.length)];
    }
}
