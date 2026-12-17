package com.feedguard.app;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What is drawn over the blocked part of Instagram or Facebook: either a message panel,
 * or a scrollable feed of motivational posts with the message at the top.
 */
final class Overlay {
    /** Message, stories line and Back / Leave buttons. Built twice: alone, and atop the feed. */
    private final class Card {
        final LinearLayout box;
        final TextView title, sub;
        final LinearLayout buttons;
        final Button[] btns = new Button[2];

        Card(boolean compact) {
            box = new LinearLayout(svc);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            int pad = dp(compact ? 18 : 24);
            box.setPadding(pad, pad, pad, compact ? dp(14) : pad);
            title = text(compact ? 18 : 20, true);
            sub = text(compact ? 14 : 15, false);
            box.addView(title);
            box.addView(sub);
            buttons = new LinearLayout(svc);
            buttons.setGravity(Gravity.CENTER);
            buttons.setPadding(0, dp(compact ? 10 : 20), 0, 0);
            buttons.addView(btns[0] = button("Back", v -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)));
            buttons.addView(btns[1] = button("Leave app", v -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)));
            box.addView(buttons);
        }

        void set(String head, String line, boolean words, boolean roomForButtons) {
            int c = look.cover();
            title.setTextColor(Look.ink(c));
            sub.setTextColor(Look.muted(c));
            for (Button b : btns) {
                b.setTextColor(c | 0xFF000000);
                ((GradientDrawable) b.getBackground()).setColor(Look.ink(c));
            }
            title.setText(head);
            title.setVisibility(words ? View.VISIBLE : View.GONE);
            sub.setText(line);
            sub.setVisibility(!words || line == null || line.isEmpty() ? View.GONE : View.VISIBLE);
            buttons.setVisibility(words && roomForButtons ? View.VISIBLE : View.GONE);
        }
    }

    private final AccessibilityService svc;
    private final WindowManager wm;
    private final Look look;
    private final FrameLayout frame;
    private final Card panel, feedTop;
    private final ListView list;
    private final PostAdapter adapter = new PostAdapter();
    private final Random rnd = new Random();
    private boolean shown;
    private String message = "";
    private final Rect cur = new Rect();

    Overlay(AccessibilityService svc) {
        this.svc = svc;
        look = new Look(svc);
        wm = (WindowManager) svc.getSystemService(AccessibilityService.WINDOW_SERVICE);

        frame = new FrameLayout(svc);
        frame.setClickable(true);   // swallow taps and scrolls on the covered area

        panel = new Card(false);
        frame.addView(panel.box, new FrameLayout.LayoutParams(-1, -1));

        feedTop = new Card(true);
        list = new ListView(svc);
        list.setDivider(new ColorDrawable(0));
        list.setDividerHeight(dp(10));
        list.setVerticalScrollBarEnabled(false);
        list.addHeaderView(feedTop.box, null, false);
        list.setAdapter(adapter);
        frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
    }

    /**
     * Covers r. A null head means "use the motivational message", which is picked fresh each
     * time the cover appears. feedOk lets the motivational feed replace the plain panel.
     */
    void show(Rect r, String head, String line, boolean feedOk, boolean facebook) {
        if (r.height() < dp(24)) { hide(); return; }
        if (!shown) {
            message = Feed.message(svc, rnd);
            adapter.load(Feed.build(svc));
            list.setSelection(0);
        }
        String h = head != null ? head : message;
        boolean words = look.coverText();
        boolean feed = feedOk && svc.getSharedPreferences("guard", 0).getBoolean("faux_feed", true)
                && r.height() > dp(220);
        frame.setBackgroundColor(look.coverWithAlpha());
        adapter.bg = look.cover();
        if (adapter.fb != facebook) { adapter.fb = facebook; adapter.notifyDataSetChanged(); }
        if (feed) {
            feedTop.set(h, line, true, true);
            panel.box.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
        } else {
            panel.set(h, line, words, r.height() > dp(260));
            panel.box.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
        }
        if (shown && r.equals(cur)) return;
        cur.set(r);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                r.width(), r.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = r.left;
        lp.y = r.top;
        if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try {
            if (shown) wm.updateViewLayout(frame, lp);
            else { wm.addView(frame, lp); shown = true; }
        } catch (RuntimeException e) {
            shown = false;
        }
    }

    void hide() {
        if (!shown) return;
        try { wm.removeView(frame); } catch (RuntimeException ignored) { }
        shown = false;
    }

    boolean isShown() { return shown; }

    /** Endless list: the posts repeat in order. */
    private final class PostAdapter extends BaseAdapter {
        private List<Feed.Post> posts = new ArrayList<>();
        int bg = 0xFFFFFFFF;
        boolean fb;

        void load(List<Feed.Post> p) {
            posts = p;
            notifyDataSetChanged();
        }

        @Override public int getCount() { return posts.isEmpty() ? 0 : posts.size() * 200; }
        @Override public Object getItem(int i) { return posts.get(i % posts.size()); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View v, ViewGroup parent) {
            PostView pv = v instanceof PostView ? (PostView) v : new PostView(svc);
            if (pv.getLayoutParams() == null)
                pv.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
            pv.bind(posts.get(i % posts.size()), bg, fb);
            return pv;
        }
    }

    private TextView text(int sp, boolean bold) {
        TextView t = new TextView(svc);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(svc);
        b.setText(label);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(22));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(130), dp(44));
        lp.setMargins(dp(8), 0, dp(8), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * svc.getResources().getDisplayMetrics().density);
    }
}
