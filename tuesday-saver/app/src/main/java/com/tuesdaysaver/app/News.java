package com.tuesdaysaver.app;

import android.content.Context;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Next week: the lineup file in this app's repo, and TmoNews headlines from its public feed. */
final class News {
    private static final String FEED = "https://www.tmonews.com/tag/t-mobile-tuesdays/feed/";
    private static final long EVERY = 6 * 3600000L, FRESH = 8 * 86400000L;

    private static final String NEXT = "https://raw.githubusercontent.com/atimu1/Claude-projects/main/tuesday-saver/next.json";

    private News() { }

    private static void lineup(Store s) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(NEXT).openConnection();
            h.setConnectTimeout(3000);
            h.setReadTimeout(3000);
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0 && b.size() < 200000; ) b.write(buf, 0, n);
            }
            org.json.JSONObject o = new org.json.JSONObject(b.toString("UTF-8"));
            org.json.JSONArray a = o.getJSONArray("perks");
            List<Perk> l = new ArrayList<>();
            for (int i = 0; i < a.length() && i < 25; i++) {
                org.json.JSONObject x = a.getJSONObject(i);
                Perk k = new Perk(Rules.clip(x.getString("from"), 60), Rules.clip(x.optString("offer"), 110), "", "next");
                k.kind = Rules.kind(k.name + " " + k.detail);
                if (k.kind == Perk.GAS) k.cents = Rules.cents(java.util.Collections.singletonList(k.detail));
                l.add(k);
            }
            s.next(o.optString("tuesday"), Rules.clip(o.optString("source"), 40), l);
        } catch (Exception ignored) {   // keeps the last one
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /** Blocking. True when it fetched something new to draw. */
    static synchronized boolean refresh(Context c, boolean force) {
        Store s = new Store(c);
        long now = System.currentTimeMillis();
        if (!force && now - s.newsAt() < EVERY) return false;
        s.newsTried();
        lineup(s);
        long week = Store.week().atTime(5, 0).atZone(Rules.NY).toInstant().toEpochMilli();
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(FEED).openConnection();
            h.setConnectTimeout(4000);
            h.setReadTimeout(4000);
            h.setRequestProperty("User-Agent", "TuesdaySaver/1.0 (feed reader)");
            List<Perk> out = new ArrayList<>();
            try (InputStream in = h.getInputStream()) {
                XmlPullParser x = Xml.newPullParser();
                x.setInput(in, null);
                String title = "", link = "", date = "";
                boolean item = false;
                for (int e = x.getEventType(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
                    if (e == XmlPullParser.START_TAG) {
                        String n = x.getName();
                        if (n.equals("item")) { item = true; title = link = date = ""; }
                        else if (item && n.equals("title")) title = x.nextText().trim();
                        else if (item && n.equals("link")) link = x.nextText().trim();
                        else if (item && n.equals("pubDate")) date = x.nextText().trim();
                    } else if (e == XmlPullParser.END_TAG && x.getName().equals("item")) {
                        item = false;
                        long at = 0;
                        try { at = Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US).parse(date)).toEpochMilli(); } catch (RuntimeException ignored) { }
                        String n = Rules.norm(title);
                        // Only what could be about next Tuesday, not this one.
                        boolean ahead = n.contains("next") || n.contains("coming") || (at > week + 86400000L && !n.contains("this week") && !n.contains("today"));
                        if (ahead && now - at < FRESH && link.startsWith("https://") && out.size() < 4) {
                            out.add(new Perk(Rules.clip(title, 120), link, ZonedDateTime.ofInstant(Instant.ofEpochMilli(at), Rules.NY)
                                    .format(DateTimeFormatter.ofPattern("MMM d", Locale.US)), "news"));
                        }
                    }
                }
            }
            s.news(out);
            return true;
        } catch (Exception e) {
            return true;   // no headlines is fine
        } finally {
            if (h != null) h.disconnect();
        }
    }
}
