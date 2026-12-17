package com.feedguard.app;

import android.graphics.Rect;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides, from one screen snapshot, what Feed Guard should do. */
final class Rules {
    static final String IG = "com.instagram.android";
    static final String FB = "com.facebook.katana";

    enum Kind { ALLOW, BLOCK, STORY, REEL }

    static final class Decision {
        final Kind kind;
        final Rect rect;      // area to cover (BLOCK, REEL)
        final String key;     // story owner (STORY), may be null
        final boolean ad;     // sponsored story: never counted
        final String why;

        Decision(Kind kind, Rect rect, String key, boolean ad, String why) {
            this.kind = kind; this.rect = rect; this.key = key; this.ad = ad; this.why = why;
        }

        static Decision allow(String why) { return new Decision(Kind.ALLOW, null, null, false, why); }

        static Decision block(int top, int bottom, Snap s, String why) {
            return new Decision(Kind.BLOCK, new Rect(0, Math.max(0, top), s.w, Math.min(s.h, bottom)),
                    null, false, why);
        }

        @Override public String toString() {
            return kind + " (" + why + ")" + (rect != null ? " " + rect.toShortString() : "")
                    + (key != null ? " story=" + key : "") + (ad ? " ad" : "");
        }
    }

    private Rules() {}

    static Decision decide(Snap s, Prefs p) {
        if (IG.equals(s.pkg))
            return p.on(Prefs.IG_ON) ? instagram(s, p) : Decision.allow("instagram blocking off");
        if (FB.equals(s.pkg))
            return p.on(Prefs.FB_ON) ? facebook(s, p) : Decision.allow("facebook blocking off");
        return Decision.allow("other app");
    }

    // ---------------------------------------------------------------- Instagram

    private static final String[] IG_TABS = {"feed_tab", "search_tab", "clips_tab", "direct_tab", "profile_tab"};

    private static Decision instagram(Snap s, Prefs p) {
        // Bottom tab bar and which tab is selected.
        int tabTop = s.h;
        Snap.Node bar = s.first("tab_bar");
        if (bar != null) tabTop = bar.r.top;
        String tab = null;
        int selectedCount = 0;
        for (String id : IG_TABS) {
            Snap.Node t = s.first(id);
            if (t == null) continue;
            if (bar == null) tabTop = Math.min(tabTop, t.r.top);
            if (Snap.selected(t.info, 2)) { tab = id; selectedCount++; }
        }
        if (selectedCount > 1) tab = null; // Instagram briefly reports two during a switch

        // Story viewer.
        if (s.has("reel_viewer_root") || s.has("story_viewer_container")
                || (s.has("reel_viewer_progress_bar")
                    && (s.has("reel_viewer_media_container") || s.has("reel_viewer_header_container")))
                || (s.has("reel_item_toolbar_container") && s.has("reel_viewer_media_container"))) {
            // Only the header's username is trusted here; a caption or song label must not count.
            String key = null;
            Snap.Node title = s.first("reel_viewer_title");
            if (title != null && !title.text.isEmpty()) key = title.text;
            Snap.Node header = s.first("reel_viewer_header_container");
            if (key == null && header != null) {
                for (Snap.Node n : s.nodes) {
                    if (n.text.length() < 2 || n.text.length() > 40 || !header.r.contains(n.r)) continue;
                    if (TIME.matcher(n.text).matches()) continue;
                    key = n.text;
                    break;
                }
            }
            return new Decision(Kind.STORY, null, key == null ? null : "ig:" + key, isAd(s), "ig story viewer");
        }

        boolean clipsViewer = s.hasContaining("clips_viewer", "clips_view_pager");

        // Reels tab.
        if ("clips_tab".equals(tab)) {
            if (!p.on(Prefs.IG_REELS)) return Decision.allow("ig reels tab (allowed)");
            return Decision.block(0, tabTop, s, "ig reels tab");
        }

        // A reel opened full screen from somewhere else (a post, a profile, a message).
        if (clipsViewer) {
            if (!p.on(Prefs.IG_REELS)) return Decision.allow("ig reel viewer (allowed)");
            return new Decision(Kind.REEL, new Rect(0, 0, s.w, tabTop), null, false, "ig reel viewer");
        }

        // Messages: the inbox and conversations are always allowed.
        if ("direct_tab".equals(tab) || s.has("message_composer_bar") || s.has("direct_thread_header")
                || s.has("direct_inbox_action_bar"))
            return Decision.allow("ig dm");

        // Explore / search tab.
        if ("search_tab".equals(tab)) {
            if (!p.on(Prefs.IG_EXPLORE)) return Decision.allow("ig explore (allowed)");
            if (s.hasContaining("row_search", "search_row", "recent_search"))
                return Decision.allow("ig search results");
            if (s.has("action_bar_button_back")) return Decision.allow("ig page opened from search");
            int top = 0;
            for (String id : new String[]{"explore_action_bar", "action_bar_search_edit_text", "search_layout"}) {
                Snap.Node n = s.first(id);
                if (n != null && n.r.bottom < s.h / 3) top = Math.max(top, n.r.bottom);
            }
            return Decision.block(top, tabTop, s, "ig explore");
        }

        // Home feed.
        boolean home = s.has("main_feed_action_bar")
                || ("feed_tab".equals(tab) && !s.has("action_bar_button_back")
                    && !s.hasContaining("profile_header") && !s.has("comment_thread"));
        if (home) {
            if (!p.on(Prefs.IG_HOME)) return Decision.allow("ig home (allowed)");
            Snap.Node ab = s.first("main_feed_action_bar");
            Snap.Node tray = s.first("reels_tray_container");
            int top = ab != null ? ab.r.bottom : 0;
            // Leave the stories row uncovered while there are stories left today.
            if (tray != null && p.leftToday(Prefs.IG) > 0) top = Math.max(top, tray.r.bottom);
            return Decision.block(top, tabTop, s, "ig home feed");
        }

        return Decision.allow("ig " + (tab == null ? "other screen" : tab.replace("_tab", "")));
    }

    // ---------------------------------------------------------------- Facebook

    private static final Pattern FB_TAB =
            Pattern.compile("^(.+?),\\s*tab\\s+\\d+\\s+of\\s+\\d+", Pattern.CASE_INSENSITIVE);

    private static Decision facebook(Snap s, Prefs p) {
        Rect tabs = null;
        String selected = null;
        for (Snap.Node n : s.nodes) {
            Matcher m = FB_TAB.matcher(n.desc);
            if (!m.find()) continue;
            if (tabs == null) tabs = new Rect(n.r); else tabs.union(n.r);
            if (n.info.isSelected() || Snap.selected(n.info, 1)
                    || n.desc.toLowerCase(Locale.US).contains("selected"))
                selected = m.group(1).trim().toLowerCase(Locale.US);
        }

        if (tabs == null) {
            if (fbStoryViewer(s)) {
                String key = topText(s);
                return new Decision(Kind.STORY, null, key == null ? null : "fb:" + key, isAd(s), "fb story viewer");
            }
            return Decision.allow("fb screen without tab bar");
        }
        if (selected == null) return Decision.allow("fb tab unknown");

        boolean home = selected.startsWith("home") || selected.startsWith("feed");
        boolean video = selected.startsWith("video") || selected.startsWith("watch") || selected.startsWith("reels");
        if (!(home && p.on(Prefs.FB_HOME)) && !(video && p.on(Prefs.FB_VIDEO)))
            return Decision.allow("fb " + selected);

        int top, bottom;
        if (tabs.centerY() < s.h / 2) {          // tab bar under the top header
            top = tabs.bottom;
            bottom = s.h;
        } else {                                  // tab bar at the bottom
            top = 0;
            bottom = tabs.top;
            for (Snap.Node n : s.nodes) {         // keep the header (search, messages) usable
                if (n.r.bottom > s.h / 5) continue;
                String d = n.desc.toLowerCase(Locale.US);
                if (d.startsWith("search") || d.contains("messenger") || d.contains("messag") || d.contains("chats"))
                    top = Math.max(top, n.r.bottom);
            }
        }

        if (home && p.leftToday(Prefs.FB) > 0) {
            // Leave the stories row uncovered while there are stories left today.
            // Only the tall story cards count: a poster's round profile picture can also say
            // "story" (when it has a story ring) and must not widen the gap.
            Rect row = null;
            for (Snap.Node n : s.nodes) {
                if (n.r.top < top || n.r.bottom > bottom) continue;
                if (n.r.height() < s.h * 0.12f || n.r.height() <= n.r.width()) continue;
                String d = (n.desc + " " + n.text).toLowerCase(Locale.US);
                if (!d.contains("story") || d.contains("create") || d.contains("add to")) continue;
                if (row == null) row = new Rect(n.r); else row.union(n.r);
            }
            if (row != null && row.top < top + (bottom - top) / 2) top = Math.max(top, row.bottom);
        }
        return Decision.block(top, bottom, s, "fb " + selected);
    }

    private static boolean fbStoryViewer(Snap s) {
        boolean reply = false, story = false;
        for (Snap.Node n : s.nodes) {
            String t = (n.text + " | " + n.desc).toLowerCase(Locale.US);
            if (t.contains("reply to ") || t.contains("send message") || t.contains("reply…"))
                reply = true;
            if (t.contains("story") || n.cls.endsWith("ProgressBar") || n.cls.endsWith("SeekBar"))
                story = true;
        }
        return reply && story;
    }

    // ---------------------------------------------------------------- shared

    private static final Pattern TIME = Pattern.compile(
            "^\\d+\\s?(s|m|h|d|w|sec|min|hr|hrs|secs|mins|seconds?|minutes?|hours?|days?)( ago)?$",
            Pattern.CASE_INSENSITIVE);

    /** The story owner's name: the first plain text near the top of the viewer. */
    static String topText(Snap s) {
        Snap.Node best = null;
        for (Snap.Node n : s.nodes) {
            if (n.text.length() < 2 || n.text.length() > 40) continue;
            if (n.r.top > s.h * 0.22) continue;
            String t = n.text;
            if (TIME.matcher(t).matches()) continue;
            String l = t.toLowerCase(Locale.US);
            if (l.equals("sponsored") || l.equals("close") || l.equals("follow") || l.startsWith("reply"))
                continue;
            if (best == null || n.r.top < best.r.top - 4
                    || (Math.abs(n.r.top - best.r.top) <= 4 && n.r.left < best.r.left)) best = n;
        }
        return best == null ? null : best.text;
    }

    private static boolean isAd(Snap s) {
        for (Snap.Node n : s.nodes) {
            if (n.r.top > s.h * 0.3) continue;
            if (n.text.equalsIgnoreCase("Sponsored") || n.desc.equalsIgnoreCase("Sponsored")) return true;
        }
        return false;
    }
}
