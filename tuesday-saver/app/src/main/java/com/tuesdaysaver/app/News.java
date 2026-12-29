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

/** TmoNews posts early looks at some Tuesdays. Reads the headlines from its public feed. */
final class News {
    private static final String FEED = "https://www.tmonews.com/tag/t-mobile-tuesdays/feed/";
    private static final long EVERY = 6 * 3600000L, FRESH = 8 * 86400000L;

    private News() { }

    /** Blocking. True when it fetched something new to draw. */
    static synchronized boolean refresh(Context c, boolean force) {
        Store s = new Store(c);
        long now = System.currentTimeMillis();
        if (!force && now - s.newsAt() < EVERY) return false;
        s.newsTried();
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
                        if (now - at < FRESH && link.startsWith("https://") && out.size() < 4) {
                            out.add(new Perk(Rules.clip(title, 120), link, ZonedDateTime.ofInstant(Instant.ofEpochMilli(at), Rules.NY)
                                    .format(DateTimeFormatter.ofPattern("MMM d", Locale.US)), "news"));
                        }
                    }
                }
            }
            s.news(out);
            return true;
        } catch (Exception e) {
            return false;   // no headlines is fine
        } finally {
            if (h != null) h.disconnect();
        }
    }
}
