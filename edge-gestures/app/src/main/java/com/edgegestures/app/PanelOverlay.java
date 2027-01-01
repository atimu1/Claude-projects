package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.SizeF;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Picture;
import android.graphics.RectF;
import android.view.VelocityTracker;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.ArrayList;
import java.util.List;

/** The edge panels that slide in over everything. Swipe sideways to switch panels. */
final class PanelOverlay {
    private final EdgeService svc;
    private final WindowManager wm;
    private final Store store;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final float dp;

    private AppWidgetHost host;
    private Root root;
    private View card;
    private List<Panel> panels;
    private int index;
    private int side = Zone.RIGHT;
    boolean shown;

    private final Runnable saveNotes = this::saveNow;

    private void saveNow() {
        if (panels != null) store.savePanels(panels);
    }

    PanelOverlay(EdgeService svc, WindowManager wm, Store store) {
        this.svc = svc;
        this.wm = wm;
        this.store = store;
        dp = svc.getResources().getDisplayMetrics().density;
    }

    private int dp(float v) { return Math.round(v * dp); }

    /** Animation length at the chosen panel animation speed. */
    private long ms(float base) {
        return Math.max(30, Math.round(base * 100f / Math.max(10, store.panelAnimSpeed())));
    }

    private int screenW() { return svc.getResources().getDisplayMetrics().widthPixels; }

    private int screenH() { return svc.getResources().getDisplayMetrics().heightPixels; }

    /** Always opens on the panel the gesture points at. */
    /** A text box in the panel has the cursor (search, notes, to-do): the keyboard is ours. */
    boolean typing() {
        View f = root == null ? null : root.findFocus();
        return f instanceof android.widget.EditText;
    }

    void open(String panelId, int fromSide) {
        panels = store.panels();
        if (panels.isEmpty()) return;
        index = 0;
        for (int i = 0; i < panels.size(); i++) if (panels.get(i).id.equals(panelId)) index = i;
        side = fromSide;
        editing = false;
        tapLaunching = false;
        pullAll();
        settingsCol = null;
        if (!shown) addWindow();
        if (root == null) return;
        if (card != null) root.removeView(card);
        card = buildCard(panels.get(index));
        root.addView(card);
        animateIn(card);
    }

    // ---------------------------------------------------------------- window

    /**
     * Full-screen layer: the dimmed/blurred background plus the panel. Touches that start on
     * one of the edge bars are handed to that bar, so every gesture still works with a panel open.
     */
    final class Root extends FrameLayout {
        private ZoneView target;

        Root(Context c) { super(c); }

        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) close();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                target = svc.isReplaying() ? null : svc.zoneAt(e.getRawX(), e.getRawY());
            }
            if (target != null) {
                ZoneView t = target;
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) target = null;
                t.onTouchEvent(e);
                return true;
            }
            return super.dispatchTouchEvent(e);
        }
    }

    private void addWindow() {
        root = new Root(svc);
        int dim = Math.round(store.panelDim() * 2.55f);
        root.setBackgroundColor((dim << 24) | (store.panelBgColor() & 0x00FFFFFF));
        root.setOnClickListener(v -> close());   // tap outside the panel

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if (Build.VERSION.SDK_INT >= 31 && store.panelBlur() > 0) {
            lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(dp(store.panelBlur()));
        }
        try {
            wm.addView(root, lp);
            shown = true;
        } catch (RuntimeException e) {
            root = null;
            return;
        }
        try {
            host = new AppWidgetHost(svc, Store.WIDGET_HOST_ID);
            host.startListening();
        } catch (RuntimeException e) {
            host = null;
        }
        root.setAlpha(0f);
        root.animate().alpha(1f).setDuration(ms(180)).start();
    }

    private void removeWindow(Root r) {
        try { wm.removeViewImmediate(r); } catch (RuntimeException ignored) { }
        if (host != null) {
            try { host.stopListening(); } catch (RuntimeException ignored) { }
            host = null;
        }
    }

    /** Closing by tapping outside or Back. */
    void close() {
        float[] c = cardCenter();
        exit(store.panelCloseStyle(), c[0], c[1]);
    }

    /**
     * Closing because a bar gesture was used while the panel was open. A shatter here becomes a
     * black hole at the screen edge the swipe points to, sucking the pieces in.
     */
    void closeByGesture(float fx, float fy, float dx, float dy) {
        float W = screenW(), H = screenH(), m = dp(28);
        float hx, hy;
        if (Math.abs(dx) > 0.35f && Math.abs(dy) > 0.35f) {      // diagonal: that corner
            hx = dx > 0 ? W - m : m;
            hy = dy > 0 ? H - m : m;
        } else if (Math.abs(dx) >= Math.abs(dy)) {              // sideways: that edge, at the swipe's height
            hx = dx > 0 ? W - m : m;
            hy = Math.max(m, Math.min(H - m, fy));
        } else {                                                // up or down: top or bottom edge
            hx = W / 2f;
            hy = dy > 0 ? H - m : m;
        }
        nextShatter = FxView.SHATTER_HOLE;
        nextHoleX = hx;
        nextHoleY = hy;
        exit(store.panelGestureCloseStyle(), fx, fy);
    }

    /** -1 = pick an explosion at random (classic, fine dust, swirl). */
    private int nextShatter = -1;
    private float nextHoleX, nextHoleY;
    private final java.util.Random rnd = new java.util.Random();

    /** Closing because you went home or another app came up. */
    void flyAway() {
        if (!shown) return;
        if (tapLaunching) {   // it's the app tapped in the panel: use that closing instead
            closeForApp();
            return;
        }
        float[] c = cardCenter();
        exit(store.panelHomeCloseStyle(), c[0], c[1]);
    }

    /** Closing because you opened an app from the panel. */
    private void closeForApp() {
        exit(store.panelAppCloseStyle(), tapX, tapY);
    }

    void shatter(float fx, float fy) { exit(2, fx, fy); }

    private float tapX, tapY;

    private float[] cardCenter() {
        if (card == null || card.getWidth() == 0) return new float[]{screenW() / 2f, screenH() / 2f};
        int[] loc = new int[2];
        card.getLocationOnScreen(loc);
        return new float[]{loc[0] + card.getWidth() / 2f, loc[1] + card.getHeight() / 2f};
    }

    /** Puts the panel away with one of the closing styles (Store.PANEL_CLOSE). (fx, fy) = where it came from. */
    private void exit(int style, float fx, float fy) {
        if (!shown) return;
        if (style != 2) nextShatter = -1;
        h.removeCallbacks(cloudPush);
        if (cloudPanel != null) pushNow();
        shown = false;
        tapLaunching = false;
        h.removeCallbacks(saveNotes);
        saveNow();
        final Root r = root;
        final View cd = card;
        root = null;
        card = null;
        if (r == null) return;
        Runnable remove = () -> removeWindow(r);
        if (cd == null || cd.getWidth() == 0) { r.setVisibility(View.INVISIBLE); h.post(remove); return; }
        if (style == 2) {   // shatter
            int[] loc = new int[2];
            cd.getLocationOnScreen(loc);
            RectF rect = new RectF(loc[0], loc[1], loc[0] + cd.getWidth(), loc[1] + cd.getHeight());
            Panel p = (Panel) cd.getTag();
            int mode = nextShatter >= 0 ? nextShatter : rnd.nextInt(3);
            svc.fxShatter(snapshot(cd), rect, p != null ? p.colorWithAlpha() : 0xFF202326, fx, fy,
                    store.panelAnimSpeed() / 100f, mode, nextHoleX, nextHoleY);
            nextShatter = -1;
            r.setVisibility(View.INVISIBLE);
            h.post(remove);
            return;
        }
        long d;
        long fadeDelay = 0;
        float sign = cd.getRotation() >= 0 ? 1 : -1;
        switch (style) {
            case 1: // fade
                d = ms(190);
                cd.animate().alpha(0f).scaleX(0.95f).scaleY(0.95f).setDuration(d).start();
                break;
            case 3: // spin away up
                d = ms(520);
                cd.animate().translationY(cd.getTranslationY() - (screenH() + cd.getHeight())).translationX(cd.getTranslationX() * 0.5f)
                        .rotation(cd.getRotation() + sign * 1800f).scaleX(0.6f).scaleY(0.6f)
                        .setInterpolator(new AccelerateInterpolator(1.4f)).setDuration(d).start();
                fadeDelay = d * 2 / 5;
                break;
            case 4: // zoom out
                d = ms(230);
                cd.animate().scaleX(1.35f).scaleY(1.35f).alpha(0f).setInterpolator(new AccelerateInterpolator()).setDuration(d).start();
                break;
            case 5: // drop down
                d = ms(440);
                cd.animate().translationY(cd.getTranslationY() + screenH()).rotation(cd.getRotation() + sign * 25f)
                        .setInterpolator(new AccelerateInterpolator(1.8f)).setDuration(d).start();
                fadeDelay = d / 2;
                break;
            case 6: { // shrink away into the spot it came from
                d = ms(280);
                int[] loc = new int[2];
                cd.getLocationOnScreen(loc);
                cd.setPivotX(Math.max(0, Math.min(cd.getWidth(), fx - loc[0])));
                cd.setPivotY(Math.max(0, Math.min(cd.getHeight(), fy - loc[1])));
                cd.animate().scaleX(0f).scaleY(0f).alpha(0.3f).setInterpolator(new AccelerateInterpolator()).setDuration(d).start();
                break;
            }
            case 7: // flip away
                d = ms(280);
                cd.setCameraDistance(dp(1200));
                cd.animate().rotationY(sideOf(cd) == Zone.LEFT ? -90 : 90).alpha(0.3f).setDuration(d).start();
                break;
            default: // slide away
                d = ms(220);
                cd.animate().translationX(edgeOffset(cd)).setInterpolator(new AccelerateInterpolator()).setDuration(d).start();
        }
        r.animate().alpha(0f).setStartDelay(fadeDelay).setDuration(Math.max(80, d - fadeDelay + 20)).withEndAction(remove).start();
    }

    /** A picture of the panel for the shatter effect (null if Android won't draw it off-screen). */
    private Bitmap snapshot(View v) {
        try {
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        } catch (RuntimeException e) {
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    Picture pic = new Picture();
                    v.draw(pic.beginRecording(v.getWidth(), v.getHeight()));
                    pic.endRecording();
                    return Bitmap.createBitmap(pic);
                } catch (RuntimeException ignored) { }
            }
            return null;
        }
    }

    /** How far off-screen a panel sits, toward its edge. */
    private float edgeOffset(View v) {
        int w = v.getWidth() + dp(24);
        return sideOf(v) == Zone.LEFT ? -w : w;
    }

    private int sideOf(View v) {
        Panel p = (Panel) v.getTag();
        int s = p == null ? Panel.FOLLOW : p.side;
        return s == Panel.FOLLOW ? side : s;
    }

    // ---------------------------------------------------------------- animations

    private void animateIn(View v) {
        int w = ((FrameLayout.LayoutParams) v.getLayoutParams()).width;
        float from = sideOf(v) == Zone.LEFT ? -(w + dp(24)) : w + dp(24);
        switch (store.panelOpenStyle()) {
            case 1:
                v.setAlpha(0f); v.setScaleX(0.96f); v.setScaleY(0.96f);
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms(200)).start();
                break;
            case 2:
                v.setAlpha(0f); v.setScaleX(0.6f); v.setScaleY(0.6f);
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(new OvershootInterpolator(1.4f)).setDuration(ms(300)).start();
                break;
            case 3:
                v.setTranslationX(from); v.setRotation(sideOf(v) == Zone.LEFT ? -25 : 25);
                v.animate().translationX(0).rotation(0).setInterpolator(new OvershootInterpolator(1.2f)).setDuration(ms(380)).start();
                break;
            default:
                v.setTranslationX(from);
                v.animate().translationX(0).setInterpolator(new DecelerateInterpolator(2f)).setDuration(ms(230)).start();
        }
    }

    /**
     * Moves to the next (dir = -1: thrown left or up) or previous (dir = +1) panel, wrapping around.
     * The old panel keeps flying the way it was thrown, spinning faster the harder you threw it.
     */
    private void switchTo(int dir, float dx, float dy, float vx, float vy) {
        if (root == null || card == null || panels.size() < 2) {
            if (card != null) card.animate().translationX(0).translationY(0).rotation(0).alpha(1f).setDuration(ms(160)).start();
            return;
        }
        int n = panels.size();
        index = ((index - dir) % n + n) % n;
        final View old = card;
        card = buildCard(panels.get(index));
        root.addView(card);
        View nw = card;
        float sw = screenW(), sh = screenH();
        float speed = (float) Math.hypot(vx, vy);
        // which way it travels: the throw, else the drag, else sideways
        float tx, ty;
        if (speed > dp(300)) { tx = vx / speed; ty = vy / speed; }
        else {
            float d = (float) Math.hypot(dx, dy);
            if (d > 1) { tx = dx / d; ty = dy / d; } else { tx = dir; ty = 0; }
        }
        float dist = (float) Math.hypot(sw, sh);
        float spinSign = (tx + ty * 0.3f) >= 0 ? 1 : -1;
        // a real throw spins at least two full turns, up to six on a hard flick
        float spin = speed > dp(700)
                ? spinSign * Math.max(720f, Math.min(2160f, speed / dp * 0.8f))
                : spinSign * Math.max(30f, Math.min(360f, speed / dp * 0.5f));
        long dur = ms(Math.max(220, Math.min(480, 300 + speed / dp * 0.02f)));
        switch (store.panelSwitchStyle()) {
            case 1: // slide
                old.animate().translationX(dir * sw).translationY(0).rotation(0).setDuration(ms(240)).withEndAction(() -> root(old)).start();
                nw.setTranslationX(-dir * sw);
                nw.animate().translationX(0).setInterpolator(new DecelerateInterpolator(2f)).setDuration(ms(240)).start();
                break;
            case 2: // zoom
                old.animate().scaleX(1.3f).scaleY(1.3f).alpha(0f).setDuration(ms(240)).withEndAction(() -> root(old)).start();
                nw.setScaleX(0.7f); nw.setScaleY(0.7f); nw.setAlpha(0f);
                nw.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(ms(240)).start();
                break;
            case 3: // flip
                old.setCameraDistance(dp(1200));
                nw.setCameraDistance(dp(1200));
                old.animate().rotationY(-dir * 90).alpha(0.4f).setDuration(ms(130)).withEndAction(() -> root(old)).start();
                nw.setRotationY(dir * 90);
                nw.setAlpha(0.4f);
                nw.animate().rotationY(0).alpha(1f).setStartDelay(ms(130)).setDuration(ms(130)).start();
                break;
            default: // fly through: thrown off spinning like a top, the next one flies in from the other way
                old.animate().translationX(old.getTranslationX() + tx * dist).translationY(old.getTranslationY() + ty * dist)
                        .rotation(old.getRotation() + spin).scaleX(0.8f).scaleY(0.8f).alpha(0.75f)
                        .setInterpolator(new DecelerateInterpolator(0.8f)).setDuration(dur).withEndAction(() -> root(old)).start();
                nw.setTranslationX(-tx * sw * 0.9f);
                nw.setTranslationY(-ty * sh * 0.6f);
                nw.setRotation(-spinSign * 14);
                nw.setScaleX(0.85f); nw.setScaleY(0.85f);
                nw.animate().translationX(0).translationY(0).rotation(0).scaleX(1f).scaleY(1f)
                        .setInterpolator(new DecelerateInterpolator(2f)).setDuration(ms(320)).start();
        }
    }

    private void root(View old) {
        if (root != null) root.removeView(old);
    }

    // ---------------------------------------------------------------- cards

    private View buildCard(Panel p) {
        int w = Math.round(screenW() * Math.max(20, Math.min(100, p.widthPct)) / 100f) - dp(16);
        int hgt = Math.round(screenH() * p.heightPct / 100f);
        Swipe s = new Swipe(svc);
        appsView = null;
        s.setTag(p);
        boolean light = isLight(p.color);
        int ink = light ? 0xFF1F2933 : 0xFFF2F4F7;
        int muted = light ? 0xFF5B6670 : 0xFFA9B2BC;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.colorWithAlpha());
        bg.setCornerRadius(dp(store.panelRadius()));
        s.setBackground(bg);
        s.setClipToOutline(true);
        s.setClickable(true);   // taps on the panel don't close it
        s.setOnClickListener(v -> { if (editing) setEditing(false); });   // ...but a tap on its empty space ends editing

        LinearLayout col = new LinearLayout(svc);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(10), dp(p.showTitle ? 12 : 10), dp(10), dp(8));

        if (editing) col.addView(editBar(p, s, ink));

        if (p.showTitle) {
            TextView title = new TextView(svc);
            title.setText(p.name);
            title.setTextColor(ink);
            title.setTextSize(16);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setPadding(dp(6), 0, dp(6), dp(8));
            col.addView(title);
        }

        View body;
        switch (p.type) {
            case Panel.APPS: {
                appsView = new AppsPanelView(svc, p, w - dp(20), ink, muted, editing, appsHost);
                body = appsView;
                s.scroll = appsView.sv;
                // remember where each panel was scrolled to, and come back to exactly that spot
                final ScrollView psv = appsView.sv;
                psv.setOnScrollChangeListener((v, x, y, ox, oy) -> { if (psv.isAttachedToWindow()) SCROLLS.put(p.id, y); });
                Integer at = SCROLLS.get(p.id);
                if (at != null && at > 0) {
                    psv.post(() -> psv.scrollTo(0, at));
                    psv.postDelayed(() -> psv.scrollTo(0, at), 80);
                }
                break;
            }
            case Panel.NOTES: body = notesBody(p, ink, muted); s.scroll = body; break;
            case Panel.TODO: {
                ScrollView tsv = new ScrollView(svc);
                tsv.setVerticalScrollBarEnabled(false);
                LinearLayout tl = new LinearLayout(svc);
                tl.setOrientation(LinearLayout.VERTICAL);
                tsv.addView(tl);
                fillTodo(tl, p, ink, muted, -1);
                body = tsv;
                s.scroll = tsv;
                break;
            }
            default: body = widgetsBody(p, w - dp(20), muted); s.scroll = body; break;
        }
        col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (panels.size() > 1) {
            LinearLayout dots = new LinearLayout(svc);
            dots.setGravity(Gravity.CENTER);
            dots.setPadding(0, dp(6), 0, 0);
            for (int i = 0; i < panels.size(); i++) {
                View d = new View(svc);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(i == index ? ink : (muted & 0x00FFFFFF) | 0x66000000);
                d.setBackground(g);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(7), dp(7));
                lp.setMargins(dp(4), 0, dp(4), 0);
                dots.addView(d, lp);
            }
            col.addView(dots);
        }
        s.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int sd = p.side == Panel.FOLLOW ? side : p.side;
        int top = (screenH() - hgt) / 2 + Math.round(p.offsetPct * screenH() / 100f);
        top = Math.max(dp(8), Math.min(screenH() - hgt - dp(8), top));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(w, hgt,
                Gravity.TOP | (sd == Zone.LEFT ? Gravity.START : Gravity.END));
        flp.setMargins(dp(8), top, dp(8), 0);
        s.setLayoutParams(flp);
        if (editing) s.addView(new EdgeResizer(p, s), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Drag it any way: it follows your finger. Throw it, or drag it far, for the next panel.
        s.listener = new Swipe.Listener() {
            @Override public void drag(float dx, float dy) {
                s.setTranslationX(dx);
                s.setTranslationY(dy);
                s.setRotation(dx / w * 8f);
                float d = (float) Math.hypot(dx, dy);
                s.setAlpha(1f - Math.min(0.35f, d / w * 0.35f));
            }
            @Override public void edgeHold() {
                if (!editing) {
                    setEditing(true);
                    toggleSettings(panels.get(index));
                } else if (settingsCol == null) {
                    toggleSettings(panels.get(index));
                }
            }
            @Override public void done(float dx, float dy, float vx, float vy) {
                if (editing) {
                    s.animate().translationX(0).translationY(0).rotation(0).alpha(1f).setDuration(ms(160)).start();
                    return;
                }
                float speed = (float) Math.hypot(vx, vy);
                boolean thrown = speed > dp(700);
                boolean far = Math.hypot(dx, dy) > Math.min(w, hgt) * 0.3f;
                if (thrown || far) {
                    float ux = thrown ? vx : dx, uy = thrown ? vy : dy;
                    // left or up = next panel; right or down = previous
                    int dir = Math.abs(ux) >= Math.abs(uy) ? (ux < 0 ? -1 : 1) : (uy < 0 ? -1 : 1);
                    switchTo(dir, dx, dy, vx, vy);
                } else {
                    s.animate().translationX(0).translationY(0).rotation(0).alpha(1f).setDuration(ms(160)).start();
                }
            }
        };
        return s;
    }

    private View emptyText(String msg, int color) {
        TextView t = new TextView(svc);
        t.setText(msg);
        t.setTextColor(color);
        t.setTextSize(13);
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        return t;
    }

    @SuppressWarnings("deprecation")
    private View widgetsBody(Panel p, int innerW, int muted) {
        ScrollView sv = new ScrollView(svc);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(svc);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        if (p.widgets.isEmpty() || host == null) {
            list.addView(emptyText("No widgets yet. Add them in " + Store.name(svc) + " → Panels → " + p.name + ".", muted));
            return sv;
        }
        AppWidgetManager awm = AppWidgetManager.getInstance(svc);
        Context themed = new WidgetContext(svc);
        for (int[] wd : p.widgets) {
            AppWidgetProviderInfo info = awm.getAppWidgetInfo(wd[0]);
            if (info == null) {
                list.addView(emptyText("A widget here was removed by its app.", muted));
                continue;
            }
            try {
                AppWidgetHostView v = host.createView(themed, wd[0], info);
                v.setPadding(0, 0, 0, 0);
                float wDp = innerW / dp, hDp = wd[1];
                if (Build.VERSION.SDK_INT >= 31) {
                    List<SizeF> sizes = new ArrayList<>();
                    sizes.add(new SizeF(wDp, hDp));
                    v.updateAppWidgetSize(new Bundle(), sizes);
                } else {
                    v.updateAppWidgetSize(null, (int) wDp, (int) hDp, (int) wDp, (int) hDp);
                }
                ResizeFrame rf = new ResizeFrame(svc, wd, this::saveSoon);
                rf.addView(new WidgetBox(svc, v, null, null), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(wd[1]));
                lp.setMargins(0, dp(4), 0, dp(6));
                list.addView(rf, lp);
            } catch (RuntimeException e) {
                list.addView(emptyText("This widget couldn't load.", muted));
            }
        }
        return sv;
    }

    private View appsBody(Panel p, int innerW, int ink) {
        ScrollView sv = new ScrollView(svc);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(svc);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        List<String> list = p.allApps ? allApps(svc) : p.apps;
        if (list.isEmpty()) {
            grid.addView(emptyText("No apps yet. Pick them in " + Store.name(svc) + " → Panels → " + p.name + ".", ink));
            return sv;
        }
        PackageManager pm = svc.getPackageManager();
        int cols = Math.max(1, p.columns);
        LinearLayout row = null;
        int n = 0;
        for (String pkg : list) {
            if (!Store.isPackage(pkg)) continue;
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) continue;
            if (n % cols == 0) {
                row = new LinearLayout(svc);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row);
            }
            n++;
            LinearLayout cell = new LinearLayout(svc);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(6), 0, dp(6));
            ImageView icon = new ImageView(svc);
            icon.setImageDrawable(iconFor(svc, pkg));
            cell.addView(icon, new LinearLayout.LayoutParams(dp(p.iconDp), dp(p.iconDp)));
            if (p.appNames) {
                TextView t = new TextView(svc);
                t.setText(labelFor(svc, pkg));
                t.setTextColor(ink);
                t.setTextSize(10);
                t.setMaxLines(1);
                t.setGravity(Gravity.CENTER);
                t.setPadding(dp(2), dp(3), dp(2), 0);
                cell.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            cell.setOnClickListener(v -> {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                try { svc.startActivity(launch); } catch (RuntimeException ignored) { }
                close();
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        // fill the last row so icons line up
        while (n % cols != 0 && row != null) {
            row.addView(new View(svc), new LinearLayout.LayoutParams(0, 1, 1));
            n++;
        }
        return sv;
    }

    // ---- app list + icon cache (so the All apps panel opens fast)

    private static final java.util.Map<String, android.graphics.drawable.Drawable> ICONS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, String> LABELS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile List<String> allCache;

    /** Every launchable app except this one, A to Z. Cached; refreshed in the background. */
    static List<String> allApps(Context c) {
        List<String> cached = allCache;
        if (cached != null) {
            new Thread(() -> loadAll(c.getApplicationContext())).start();
            return cached;
        }
        return loadAll(c);
    }

    static List<String> loadAll(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> all = pm.queryIntentActivities(main, 0);
        java.util.Map<String, Integer> perPkg = new java.util.HashMap<>();
        for (android.content.pm.ResolveInfo r : all) {
            String pkg = r.activityInfo.packageName;
            perPkg.put(pkg, perPkg.containsKey(pkg) ? perPkg.get(pkg) + 1 : 1);
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<String[]> rows = new ArrayList<>();
        for (android.content.pm.ResolveInfo r : all) {
            String pkg = r.activityInfo.packageName;
            String entry = perPkg.get(pkg) > 1 ? pkg + "/" + r.activityInfo.name : pkg;
            if (!seen.add(entry)) continue;
            String label = r.loadLabel(pm).toString();
            LABELS.put(entry, label);
            rows.add(new String[]{label, entry});
        }
        java.util.Collections.sort(rows, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        List<String> out = new ArrayList<>();
        for (String[] r : rows) out.add(r[1]);
        allCache = out;
        return out;
    }

    /** Loads the list and every icon ahead of time, off the main thread. */
    /** Memory is short: app icons load again when a panel needs them. */
    static void dropIcons() { ICONS.clear(); }

    static void warmUp(Context c) {
        new Thread(() -> {
            try {
                for (String pkg : loadAll(c)) iconFor(c, pkg);
            } catch (RuntimeException ignored) { }
        }).start();
    }

    static android.graphics.drawable.Drawable iconFor(Context c, String pkg) {
        android.graphics.drawable.Drawable d = ICONS.get(pkg);
        if (d != null) return d;
        try {
            android.content.ComponentName cn = Actions.component(pkg);
            d = cn != null ? c.getPackageManager().getActivityIcon(cn) : c.getPackageManager().getApplicationIcon(pkg);
            ICONS.put(pkg, d);
        } catch (PackageManager.NameNotFoundException ignored) { }
        return d;
    }

    static String labelFor(Context c, String pkg) {
        String l = LABELS.get(pkg);
        if (l != null) return l;
        l = Actions.appName(c, pkg);
        LABELS.put(pkg, l);
        return l;
    }

    private View notesBody(Panel p, int ink, int muted) {
        EditText e = new EditText(svc);
        e.setText(p.notes);
        e.setTextColor(ink);
        e.setHintTextColor(muted);
        e.setHint("Type a note…");
        e.setTextSize(15);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setBackground(null);
        e.setPadding(dp(6), 0, dp(6), 0);
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                p.notes = ed.toString();
                h.removeCallbacks(saveNotes);
                h.postDelayed(saveNotes, 600);
                cloudSoon(p);
            }
        });
        return e;
    }

    // ---------------------------------------------------------------- editing a panel in place

    private boolean editing;
    /** An app tapped in the panel is opening (its tap effect is playing). */
    private boolean tapLaunching;
    /** How far each panel was scrolled, kept while the service runs. */
    private static final java.util.Map<String, Integer> SCROLLS = new java.util.HashMap<>();
    private AppsPanelView appsView;
    private View settingsCol;

    private void saveSoon() {
        h.removeCallbacks(saveNotes);
        h.postDelayed(saveNotes, 400);
    }

    // ---------------------------------------------------------------- built-in to-do list

    /** Rows: checkbox, editable text, x. Open items first, done items after. A box at the end adds items. */
    private void fillTodo(LinearLayout tl, Panel p, int ink, int muted, int focusIndex) {
        tl.removeAllViews();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < p.todos.size(); i++) if (!"1".equals(p.todos.get(i)[1])) order.add(i);
        for (int i = 0; i < p.todos.size(); i++) if ("1".equals(p.todos.get(i)[1])) order.add(i);
        for (int i : order) {
            String[] t = p.todos.get(i);
            boolean done = "1".equals(t[1]);
            LinearLayout r = new LinearLayout(svc);
            r.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.CheckBox cb = new android.widget.CheckBox(svc);
            cb.setChecked(done);
            cb.setButtonTintList(android.content.res.ColorStateList.valueOf(ink));
            cb.setOnCheckedChangeListener((b, c) -> {
                t[1] = c ? "1" : "0";
                todoChanged(p);
                h.post(() -> fillTodo(tl, p, ink, muted, -1));
            });
            r.addView(cb);
            EditText e = new EditText(svc);
            e.setText(t[0]);
            e.setTextSize(15);
            e.setTextColor(done ? muted : ink);
            if (done) e.setPaintFlags(e.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            e.setBackground(null);
            e.setPadding(dp(2), dp(4), dp(2), dp(4));
            e.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                public void onTextChanged(CharSequence s, int a, int b, int c) { }
                public void afterTextChanged(Editable ed) { t[0] = ed.toString(); todoChanged(p); }
            });
            r.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView x = new TextView(svc);
            x.setText("✕");
            x.setTextColor(muted);
            x.setTextSize(14);
            x.setPadding(dp(10), dp(6), dp(6), dp(6));
            x.setOnClickListener(v -> {
                p.todos.remove(t);
                todoChanged(p);
                fillTodo(tl, p, ink, muted, -1);
            });
            r.addView(x);
            tl.addView(r);
        }
        EditText add = new EditText(svc);
        add.setHint("+ Add a task");
        add.setHintTextColor(muted);
        add.setTextColor(ink);
        add.setTextSize(15);
        add.setSingleLine(true);
        add.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        add.setBackground(null);
        add.setPadding(dp(10), dp(10), dp(4), dp(10));
        add.setOnEditorActionListener((tv, id, ev) -> {
            String txt = add.getText().toString().trim();
            if (!txt.isEmpty()) {
                p.todos.add(new String[]{txt, "0"});
                todoChanged(p);
                fillTodo(tl, p, ink, muted, 1);   // keep typing the next one
            }
            return true;
        });
        tl.addView(add);
        if (focusIndex >= 0) add.post(add::requestFocus);
    }

    private void todoChanged(Panel p) {
        saveSoon();
        cloudSoon(p);
    }

    // ---------------------------------------------------------------- cloud copy (Google Drive file)

    private Panel cloudPanel;
    private final Runnable cloudPush = this::pushNow;

    private void cloudSoon(Panel p) {
        if (!CloudSync.linked(p)) return;
        cloudPanel = p;
        h.removeCallbacks(cloudPush);
        h.postDelayed(cloudPush, 1500);
    }

    private void pushNow() {
        Panel p = cloudPanel;
        if (p == null) return;
        Context app = svc.getApplicationContext();
        new Thread(() -> {
            String wrote = CloudSync.push(app, p);
            if (wrote != null) h.post(() -> { p.cloudLast = wrote; saveNow(); });
        }).start();
    }

    /** When panels open: pick up anything edited in the file elsewhere (e.g. on a laptop). */
    private void pullAll() {
        if (panels == null) return;
        Context app = svc.getApplicationContext();
        for (Panel p : panels) {
            if (!CloudSync.linked(p)) continue;
            new Thread(() -> {
                String text = CloudSync.pull(app, p.cloudUri);
                if (text == null || text.equals(p.cloudLast) || text.equals(CloudSync.render(p))) return;
                h.post(() -> {
                    CloudSync.parseInto(p, text);
                    p.cloudLast = text;
                    saveNow();
                    if (shown && !editing && panels.indexOf(p) == index) rebuildCard();
                });
            }).start();
        }
    }

    private void openNow(String pkg) {
        if (!Actions.launchApp(svc, pkg)) {
            android.widget.Toast.makeText(svc, "Can't open " + Actions.appName(svc, pkg), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        // put the panel away a moment later, so it isn't vanishing while the app starts
        tapLaunching = true;
        h.postDelayed(() -> { if (shown) closeForApp(); }, 250);
    }

    private static ImageView findIcon(View v) {
        if (v instanceof ImageView) return (ImageView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ImageView f = findIcon(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /** A bright version of the icon's main color, for ripples and ink. */
    private static int iconColor(android.graphics.drawable.Drawable d) {
        if (d == null) return 0xFF7FD6CC;
        try {
            Bitmap b = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            android.graphics.Rect old = d.copyBounds();
            d.setBounds(0, 0, 12, 12);
            d.draw(cv);
            d.setBounds(old);
            float[] best = null;
            float bestScore = -1;
            for (int y = 0; y < 12; y++) for (int x = 0; x < 12; x++) {
                int px = b.getPixel(x, y);
                if (Color.alpha(px) < 128) continue;
                float[] hsv = new float[3];
                Color.colorToHSV(px, hsv);
                float score = hsv[1] * hsv[2];
                if (score > bestScore) { bestScore = score; best = hsv; }
            }
            if (best == null || bestScore < 0.15f) return 0xFFFFFFFF;
            best[1] = Math.max(best[1], 0.6f);
            best[2] = 1f;
            return Color.HSVToColor(best);
        } catch (RuntimeException e) {
            return 0xFF7FD6CC;
        }
    }

    private final AppsPanelView.Host appsHost = new AppsPanelView.Host() {
        @Override public void launch(String pkg, View cell) {
            int style = store.panelTapFx();
            ImageView iv = cell == null ? null : findIcon(cell);
            if (iv != null) {
                int[] at = new int[2];
                iv.getLocationOnScreen(at);
                tapX = at[0] + iv.getWidth() / 2f;
                tapY = at[1] + iv.getHeight() / 2f;
            } else {
                float[] c = cardCenter();
                tapX = c[0];
                tapY = c[1];
            }
            if (style <= 0 || iv == null || root == null || card == null) {
                openNow(pkg);
                return;
            }
            // the effect: a sharp copy of the icon over the panel, the rest blurred
            int[] at = new int[2], base = new int[2];
            iv.getLocationOnScreen(at);
            root.getLocationOnScreen(base);
            RectF r = new RectF(at[0] - base[0], at[1] - base[1], at[0] - base[0] + iv.getWidth(), at[1] - base[1] + iv.getHeight());
            // never squeezed below ~0.4 s, so the effect is always visible even at high panel speeds
            long dur = Math.max(420, ms(560));
            TapFx fx = new TapFx(svc, style, iv.getDrawable(), r, iconColor(iv.getDrawable()), dur);
            root.addView(fx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setVisibility(View.INVISIBLE);
            if (store.panelTapBlur() && Build.VERSION.SDK_INT >= 31) {
                final View cd = card;
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0.1f, dp(14));
                va.setDuration(ms(160));
                va.addUpdateListener(an -> {
                    float b = (float) an.getAnimatedValue();
                    cd.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(b, b, android.graphics.Shader.TileMode.CLAMP));
                });
                va.start();
            }
            tapLaunching = true;
            h.postDelayed(() -> openNow(pkg), Math.round(dur * 0.9f));
        }
        @Override public void appInfo(String pkg) {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + Actions.pkgOf(pkg)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { svc.startActivity(i); } catch (RuntimeException ignored) { }
            close();
        }
        @Override public void changed() { saveSoon(); }
        @Override public void requestEdit(boolean on) { setEditing(on); }
        @Override public void addWidgetAt(int slot) {
            Panel p = panels.get(index);
            saveNow();
            Intent i = new Intent(svc, MainActivity.class)
                    .putExtra("add_widget_panel", p.id)
                    .putExtra("add_widget_slot", slot)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            editing = false;
            close();
            try { svc.startActivity(i); } catch (RuntimeException ignored) { }
        }
        @Override public View widgetView(int id, int wPx, int hPx) { return makeWidgetView(id, wPx, hPx); }
    };

    @SuppressWarnings("deprecation")
    private View makeWidgetView(int id, int wPx, int hPx) {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(svc).getAppWidgetInfo(id);
        if (info == null || host == null) return emptyText("Widget removed", 0xFFA9B2BC);
        try {
            Context themed = new WidgetContext(svc);
            AppWidgetHostView v = host.createView(themed, id, info);
            v.setPadding(0, 0, 0, 0);
            float wDp = wPx / dp, hDp = hPx / dp;
            if (Build.VERSION.SDK_INT >= 31) {
                List<SizeF> sizes = new ArrayList<>();
                sizes.add(new SizeF(wDp, hDp));
                v.updateAppWidgetSize(new Bundle(), sizes);
            } else {
                v.updateAppWidgetSize(null, (int) wDp, (int) hDp, (int) wDp, (int) hDp);
            }
            return v;
        } catch (RuntimeException e) {
            return emptyText("This widget couldn't load.", 0xFFA9B2BC);
        }
    }

    private void setEditing(boolean on) {
        editing = on;
        if (!on) {
            saveNow();
            if (settingsCol != null && root != null) root.removeView(settingsCol);
            settingsCol = null;
        }
        rebuildCard();
    }

    /** Replaces the open panel's card with a fresh one, without animating. */
    private void rebuildCard() {
        if (root == null || panels == null) return;
        int keepY = appsView != null ? appsView.sv.getScrollY() : 0;
        if (card != null) root.removeView(card);
        card = buildCard(panels.get(index));
        root.addView(card, 0);
        if (appsView != null && keepY > 0) {
            final AppsPanelView av = appsView;
            av.sv.post(() -> av.sv.scrollTo(0, keepY));
            av.sv.postDelayed(() -> av.sv.scrollTo(0, keepY), 60);
        }
    }

    private TextView chip(String text, boolean filled) {
        TextView t = new TextView(svc);
        t.setText(text);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(filled ? 0xFF1F2933 : 0xFFF2F4F7);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        if (filled) g.setColor(0xFF7FD6CC);
        else { g.setColor(0x33000000); g.setStroke(dp(1), 0x88FFFFFF); }
        t.setBackground(g);
        return t;
    }

    /** Editing bar: drag "Move" to move the panel (across to switch sides), Settings, Done. */
    @SuppressLint("ClickableViewAccessibility")
    private View editBar(Panel p, View cardView, int ink) {
        LinearLayout bar = new LinearLayout(svc);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, 0, 0, dp(8));
        TextView move = chip("✥ Move", false);
        final float[] st = new float[2];
        move.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    st[0] = e.getRawX(); st[1] = e.getRawY();
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    cardView.setTranslationX(e.getRawX() - st[0]);
                    cardView.setTranslationY(e.getRawY() - st[1]);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    int[] loc = new int[2];
                    cardView.getLocationOnScreen(loc);
                    float cx = loc[0] + cardView.getWidth() / 2f, cy = loc[1] + cardView.getHeight() / 2f;
                    p.side = cx < screenW() / 2f ? Zone.LEFT : Zone.RIGHT;
                    p.offsetPct = Math.max(-45, Math.min(45, Math.round((cy - screenH() / 2f) / screenH() * 100)));
                    saveNow();
                    rebuildCard();
                    return true;
                }
                default:
                    return true;
            }
        });
        bar.addView(move);
        View gap = new View(svc);
        bar.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
        TextView set = chip("Settings", false);
        set.setOnClickListener(v -> toggleSettings(p));
        bar.addView(set);
        View gap2 = new View(svc);
        bar.addView(gap2, new LinearLayout.LayoutParams(dp(8), 1));
        TextView done = chip("Done", true);
        done.setOnClickListener(v -> setEditing(false));
        bar.addView(done);
        return bar;
    }

    /** Corner handle: drag to make the panel wider/narrower and taller/shorter. */
    @SuppressLint("ClickableViewAccessibility")
    private View resizeHandle(Panel p, View cardView, int sd) {
        TextView hnd = chip("⤡ Resize", false);
        hnd.setGravity(Gravity.CENTER);
        hnd.setPadding(dp(8), dp(4), dp(8), dp(4));
        hnd.setContentDescription("Drag to resize the panel");
        final float[] st = new float[4];
        hnd.setOnTouchListener((v, e) -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cardView.getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = lp.width; st[3] = lp.height;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                    // handle is on the inner side: dragging it away from the edge makes the panel wider
                    lp.width = Math.round(Math.max(dp(120), Math.min(screenW() - dp(16), st[2] + (sd == Zone.LEFT ? dx : -dx))));
                    lp.height = Math.round(Math.max(dp(120), Math.min(screenH() - dp(16), st[3] + dy)));
                    cardView.setLayoutParams(lp);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (Math.hypot(e.getRawX() - st[0], e.getRawY() - st[1]) < dp(6)) {
                        android.widget.Toast.makeText(svc, "Drag this corner to make the panel bigger or smaller", android.widget.Toast.LENGTH_SHORT).show();
                        return true;
                    }
                    p.widthPct = Math.max(20, Math.min(100, Math.round((lp.width + dp(16)) * 100f / screenW())));
                    p.heightPct = Math.max(20, Math.min(100, Math.round(lp.height * 100f / screenH())));
                    saveNow();
                    rebuildCard();
                    return true;
                default:
                    return true;
            }
        });
        return hnd;
    }

    /**
     * Edit mode: drag any edge or corner of the panel to resize it. Sits on top of the panel but
     * only takes touches that start on an edge; everything else passes through to the panel.
     */
    @SuppressLint("ViewConstructor")
    final class EdgeResizer extends View {
        private static final int L = 1, R = 2, T = 4, B = 8;
        private final Panel p;
        private final View cardView;
        private final android.graphics.Paint grip = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint dash = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private int edges;
        private float sx, sy;
        private int x0, y0, w0, h0;

        EdgeResizer(Panel p, View cardView) {
            super(svc);
            this.p = p;
            this.cardView = cardView;
            grip.setColor(0xEEFFFFFF);
            dash.setStyle(android.graphics.Paint.Style.STROKE);
            dash.setStrokeWidth(dp(1.5f));
            dash.setColor(0x99FFFFFF);
            dash.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(6), dp(5)}, 0));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), in = dp(3), r = dp(store.panelRadius());
            c.drawRoundRect(new RectF(in, in, w - in, hh - in), r, r, dash);
            float gl = dp(34), gt = dp(5);
            c.drawRoundRect(new RectF(w / 2 - gl / 2, in, w / 2 + gl / 2, in + gt), gt, gt, grip);            // top
            c.drawRoundRect(new RectF(w / 2 - gl / 2, hh - in - gt, w / 2 + gl / 2, hh - in), gt, gt, grip);  // bottom
            c.drawRoundRect(new RectF(in, hh / 2 - gl / 2, in + gt, hh / 2 + gl / 2), gt, gt, grip);           // left
            c.drawRoundRect(new RectF(w - in - gt, hh / 2 - gl / 2, w - in, hh / 2 + gl / 2), gt, gt, grip);   // right
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cardView.getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    // thin grab zones, so the buttons at the top and apps near the sides still work
                    float side = dp(14), top = dp(9), bottom = dp(18);
                    float x = e.getX(), y = e.getY();
                    edges = 0;
                    if (x < side) edges |= L;
                    if (x > getWidth() - side) edges |= R;
                    if (y < top) edges |= T;
                    if (y > getHeight() - bottom) edges |= B;
                    if (edges == 0) return false;   // not an edge: let the panel have it
                    getParent().requestDisallowInterceptTouchEvent(true);
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    // switch to plain left/top positioning so every edge can move
                    int[] loc = new int[2], base = new int[2];
                    cardView.getLocationOnScreen(loc);
                    if (root != null) root.getLocationOnScreen(base);
                    x0 = loc[0] - base[0];
                    y0 = loc[1] - base[1];
                    w0 = cardView.getWidth();
                    h0 = cardView.getHeight();
                    cardView.setTranslationX(0);
                    cardView.setTranslationY(0);
                    lp.gravity = Gravity.TOP | Gravity.START;
                    lp.setMargins(x0, y0, 0, 0);
                    lp.width = w0;
                    lp.height = h0;
                    cardView.setLayoutParams(lp);
                    sx = e.getRawX();
                    sy = e.getRawY();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                    int min = dp(110);
                    int x = x0, y = y0, w = w0, hh = h0;
                    if ((edges & L) != 0) { w = Math.max(min, Math.round(w0 - dx)); x = x0 + w0 - w; }
                    if ((edges & R) != 0) w = Math.max(min, Math.round(w0 + dx));
                    if ((edges & T) != 0) { hh = Math.max(min, Math.round(h0 - dy)); y = y0 + h0 - hh; }
                    if ((edges & B) != 0) hh = Math.max(min, Math.round(h0 + dy));
                    x = Math.max(0, x);
                    y = Math.max(0, y);
                    w = Math.min(w, screenW() - x);
                    hh = Math.min(hh, screenH() - y);
                    lp.setMargins(x, y, 0, 0);
                    lp.width = w;
                    lp.height = hh;
                    cardView.setLayoutParams(lp);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float cx = lp.leftMargin + lp.width / 2f, cy = lp.topMargin + lp.height / 2f;
                    p.widthPct = Math.max(20, Math.min(100, Math.round((lp.width + dp(16)) * 100f / screenW())));
                    p.heightPct = Math.max(15, Math.min(100, Math.round(lp.height * 100f / screenH())));
                    p.side = cx < screenW() / 2f ? Zone.LEFT : Zone.RIGHT;
                    p.offsetPct = Math.max(-45, Math.min(45, Math.round((cy - screenH() / 2f) / screenH() * 100)));
                    saveNow();
                    rebuildCard();
                    return true;
                }
                default:
                    return true;
            }
        }
    }

    interface IntSet { void set(int v); }

    /** The settings column that pops up beside a panel while editing it. */
    private void toggleSettings(Panel p) {
        if (root == null) return;
        if (settingsCol != null) {
            root.removeView(settingsCol);
            settingsCol = null;
            return;
        }
        ScrollView sv = new ScrollView(svc);
        LinearLayout c = new LinearLayout(svc);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        sv.addView(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181B1F);
        bg.setCornerRadius(dp(18));
        sv.setBackground(bg);
        sv.setClickable(true);

        setHead(c, "Panel color");
        c.addView(ColorSlider.make(svc, p.color, col -> { p.color = col; restyleCard(p); }, this::saveNow), sliderLp());
        setSeek(c, "Panel see-through", 0, 100, p.opacity, v -> { p.opacity = v; restyleCard(p); });
        setHead(c, "Background color");
        c.addView(ColorSlider.make(svc, store.panelBgColor(), col -> { store.setInt("pn_bg", col); restyleBg(); }, null), sliderLp());
        setSeek(c, "Background see-through", 0, 95, store.panelDim(), v -> { store.setInt("pn_dim", v); restyleBg(); });
        if (p.type == Panel.APPS) {
            setSeek(c, "Icon corners (0 = square, 50 = round)", 0, 50, Math.max(0, p.iconRadius),
                    v -> { p.iconRadius = v; if (appsView != null) appsView.build(); saveSoon(); });
            setSwitch(c, "Apps' own icon shapes", p.iconRadius < 0, on -> {
                p.iconRadius = on ? -1 : 22;
                if (appsView != null) appsView.build();
                saveSoon();
            });
            setSeek(c, "Icon size", 28, 80, p.iconDp, v -> { p.iconDp = v; if (appsView != null) appsView.build(); saveSoon(); });
            setStepper(c, "Columns", 1, 10, p.columns, v -> { p.columns = v; if (appsView != null) appsView.build(); saveSoon(); });
            setStepper(c, "Empty rows at the end", 0, 30, p.extraRows, v -> { p.extraRows = v; if (appsView != null) appsView.build(); saveSoon(); });
            setSwitch(c, "App names", p.appNames, on -> { p.appNames = on; if (appsView != null) appsView.build(); saveSoon(); });
        }
        setSwitch(c, "Panel name at the top", p.showTitle, on -> { p.showTitle = on; saveNow(); rebuildCard(); });
        setSeek(c, "Corner roundness", 0, 48, store.panelRadius(), v -> { store.setInt("pn_radius", v); restyleCard(p); });
        setHead(c, "Animations");
        setCycle(c, "Opening", Store.PANEL_OPEN, store.panelOpenStyle(), v -> store.setInt("pn_open", v));
        setCycle(c, "Switching", Store.PANEL_SWITCH, store.panelSwitchStyle(), v -> store.setInt("pn_switch", v));
        setCycle(c, "Closing (tap outside / Back)", Store.PANEL_CLOSE, store.panelCloseStyle(), v -> store.setInt("pn_close", v));
        setCycle(c, "Closing by another gesture", Store.PANEL_CLOSE, store.panelGestureCloseStyle(), v -> store.setInt("pn_close_gesture", v));
        setCycle(c, "Closing when opening an app", Store.PANEL_CLOSE, store.panelAppCloseStyle(), v -> store.setInt("pn_close_app", v));
        setCycle(c, "Closing when going home", Store.PANEL_CLOSE, store.panelHomeCloseStyle(), v -> store.setInt("pn_close_home", v));
        setCycle(c, "Tapping an app", TapFx.NAMES, store.panelTapFx(), v -> store.setInt("pn_tap", v));
        setSwitch(c, "Blur the rest when an app is tapped", store.panelTapBlur(), on -> store.setBool("pn_tap_blur", on));
        setSeek(c, "Animation speed %", 25, 500, store.panelAnimSpeed(), v -> store.setInt("pn_speed", v));

        int sd = panels.get(index).side == Panel.FOLLOW ? side : panels.get(index).side;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(screenW() * 0.46f), Math.round(screenH() * 0.7f),
                Gravity.CENTER_VERTICAL | (sd == Zone.LEFT ? Gravity.END : Gravity.START));
        lp.setMargins(dp(8), 0, dp(8), 0);
        settingsCol = sv;
        root.addView(sv, lp);
    }

    private LinearLayout.LayoutParams sliderLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
        lp.setMargins(0, dp(2), 0, dp(8));
        return lp;
    }

    private void setHead(LinearLayout c, String s) {
        TextView t = new TextView(svc);
        t.setText(s);
        t.setTextColor(0xFF7FD6CC);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(8), 0, dp(2));
        c.addView(t);
    }

    private void setSeek(LinearLayout c, String name, int min, int max, int value, IntSet on) {
        TextView t = new TextView(svc);
        t.setText(name + ": " + value);
        t.setTextColor(0xFFF2F4F7);
        t.setTextSize(12);
        t.setPadding(0, dp(6), 0, 0);
        c.addView(t);
        android.widget.SeekBar sb = new android.widget.SeekBar(svc);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s2, int v, boolean user) {
                if (!user) return;
                t.setText(name + ": " + (v + min));
                on.set(v + min);
            }
            public void onStartTrackingTouch(android.widget.SeekBar s2) { }
            public void onStopTrackingTouch(android.widget.SeekBar s2) { saveNow(); }
        });
        c.addView(sb);
    }

    /** "Name   −  N  +" */
    private void setStepper(LinearLayout c, String name, int min, int max, int value, IntSet on) {
        LinearLayout r = new LinearLayout(svc);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(6), 0, dp(2));
        TextView t = new TextView(svc);
        t.setText(name);
        t.setTextColor(0xFFF2F4F7);
        t.setTextSize(12);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final int[] v = {value};
        TextView num = new TextView(svc);
        num.setText(String.valueOf(value));
        num.setTextColor(0xFFF2F4F7);
        num.setTextSize(14);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setGravity(Gravity.CENTER);
        TextView minus = chip("−", false);
        minus.setOnClickListener(x -> { if (v[0] > min) { v[0]--; num.setText(String.valueOf(v[0])); on.set(v[0]); } });
        TextView plus = chip("+", false);
        plus.setOnClickListener(x -> { if (v[0] < max) { v[0]++; num.setText(String.valueOf(v[0])); on.set(v[0]); } });
        r.addView(minus);
        r.addView(num, new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(plus);
        c.addView(r);
    }

    private void setSwitch(LinearLayout c, String name, boolean on, java.util.function.Consumer<Boolean> set) {
        android.widget.Switch sw = new android.widget.Switch(svc);
        sw.setText(name);
        sw.setTextColor(0xFFF2F4F7);
        sw.setTextSize(12);
        sw.setChecked(on);
        sw.setPadding(0, dp(8), 0, dp(4));
        sw.setOnCheckedChangeListener((b, v) -> set.accept(v));
        c.addView(sw);
    }

    private void setCycle(LinearLayout c, String name, String[] options, int cur, IntSet on) {
        TextView t = chip(name + ": " + options[cur] + "  ›", false);
        final int[] i = {cur};
        t.setOnClickListener(v -> {
            i[0] = (i[0] + 1) % options.length;
            t.setText(name + ": " + options[i[0]] + "  ›");
            on.set(i[0]);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        c.addView(t, lp);
    }

    private void restyleCard(Panel p) {
        if (card != null && card.getBackground() instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) card.getBackground();
            g.setColor(p.colorWithAlpha());
            g.setCornerRadius(dp(store.panelRadius()));
        }
        saveSoon();
    }

    private void restyleBg() {
        if (root == null) return;
        int dim = Math.round(store.panelDim() * 2.55f);
        root.setBackgroundColor((dim << 24) | (store.panelBgColor() & 0x00FFFFFF));
    }

    // ---- icons with chosen corners

    private static final java.util.Map<String, android.graphics.drawable.Drawable> SHAPED = new java.util.concurrent.ConcurrentHashMap<>();

    /** The app's icon; with radiusPct >= 0 it's redrawn edge to edge with those rounded corners. */
    static android.graphics.drawable.Drawable shapedIcon(Context c, String pkg, int sizePx, int radiusPct) {
        android.graphics.drawable.Drawable d = iconFor(c, pkg);
        if (radiusPct < 0 || d == null || sizePx <= 0) return d;
        String key = pkg + "|" + sizePx + "|" + radiusPct;
        android.graphics.drawable.Drawable cached = SHAPED.get(key);
        if (cached != null) return cached;
        try {
            Bitmap b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            android.graphics.Path clip = new android.graphics.Path();
            float r = sizePx * radiusPct / 100f;
            clip.addRoundRect(new RectF(0, 0, sizePx, sizePx), r, r, android.graphics.Path.Direction.CW);
            cv.clipPath(clip);
            if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                android.graphics.drawable.AdaptiveIconDrawable ad = (android.graphics.drawable.AdaptiveIconDrawable) d;
                int pad = sizePx / 4;   // adaptive layers are 1.5x the visible icon
                if (ad.getBackground() != null) { ad.getBackground().setBounds(-pad, -pad, sizePx + pad, sizePx + pad); ad.getBackground().draw(cv); }
                if (ad.getForeground() != null) { ad.getForeground().setBounds(-pad, -pad, sizePx + pad, sizePx + pad); ad.getForeground().draw(cv); }
            } else {
                d.setBounds(0, 0, sizePx, sizePx);
                d.draw(cv);
            }
            android.graphics.drawable.Drawable out = new android.graphics.drawable.BitmapDrawable(c.getResources(), b);
            SHAPED.put(key, out);
            return out;
        } catch (RuntimeException e) {
            return d;
        }
    }

    /** Hold a widget, then drag up or down to change its height. */
    static final class ResizeFrame extends FrameLayout {
        private final int[] wd;
        private final Runnable saved;
        private final float dp;
        private final int slop;
        private float sx, sy;
        private int startH;
        private boolean resizing;
        private final Handler hh = new Handler(Looper.getMainLooper());
        private final Runnable longPress = this::begin;

        ResizeFrame(Context c, int[] wd, Runnable saved) {
            super(c);
            this.wd = wd;
            this.saved = saved;
            dp = c.getResources().getDisplayMetrics().density;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        private void begin() {
            resizing = true;
            startH = getHeight();
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(10 * dp);
            g.setStroke(Math.round(2 * dp), 0xCCFFFFFF, 6 * dp, 4 * dp);
            setForeground(g);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = e.getRawX();
                    sy = e.getRawY();
                    resizing = false;
                    hh.postDelayed(longPress, 380);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!resizing && Math.hypot(e.getRawX() - sx, e.getRawY() - sy) > slop) hh.removeCallbacks(longPress);
                    return resizing;
                default:
                    hh.removeCallbacks(longPress);
                    return resizing;
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!resizing) return super.onTouchEvent(e);
            ViewGroup.LayoutParams lp = getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    lp.height = Math.round(Math.max(60 * dp, Math.min(1200 * dp, startH + e.getRawY() - sy)));
                    setLayoutParams(lp);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    resizing = false;
                    setForeground(null);
                    wd[1] = Math.round(lp.height / dp);
                    saved.run();
                    return true;
                default:
                    return true;
            }
        }
    }

    private static boolean isLight(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /**
     * A panel that follows your finger in any direction. Up/down drags only move the panel when
     * its contents can't scroll further that way, so scrolling a list still works.
     */
    static final class Swipe extends FrameLayout {
        interface Listener {
            void drag(float dx, float dy);
            void done(float dx, float dy, float vx, float vy);
            /** Held still on the panel's edge (its border, not an app or widget). */
            default void edgeHold() { }
        }

        private boolean held;
        private final Runnable hold = this::holdReached;

        private void holdReached() {
            if (!dragging && listener != null) {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                held = true;
                listener.edgeHold();
            }
        }

        Listener listener;
        View scroll;
        private float sx, sy;
        private boolean dragging;
        private final int slop;
        private VelocityTracker vt;

        Swipe(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        }

        private boolean startsDrag(MotionEvent e) {
            float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
            if (Math.hypot(dx, dy) < slop) return false;
            if (Math.abs(dx) > Math.abs(dy) * 0.6f) return true;           // sideways or diagonal
            int dir = dy < 0 ? 1 : -1;                                     // finger up = content would scroll down
            return scroll == null || !scroll.canScrollVertically(dir);
        }

        private void track(MotionEvent e) {
            if (vt == null) vt = VelocityTracker.obtain();
            MotionEvent copy = MotionEvent.obtain(e);
            copy.setLocation(e.getRawX(), e.getRawY());
            vt.addMovement(copy);
            copy.recycle();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = e.getRawX();
                    sy = e.getRawY();
                    dragging = false;
                    if (vt != null) vt.clear();
                    track(e);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (!dragging && startsDrag(e)) {
                        dragging = true;
                        removeCallbacks(hold);
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // a touch on the border itself (nothing inside took it): holding it opens editing
                    sx = e.getRawX();
                    sy = e.getRawY();
                    dragging = false;
                    held = false;
                    if (vt != null) vt.clear();
                    track(e);
                    postDelayed(hold, 450);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (held) return true;
                    if (!dragging && Math.hypot(e.getRawX() - sx, e.getRawY() - sy) > slop) {
                        dragging = true;
                        removeCallbacks(hold);
                    }
                    if (dragging && listener != null) listener.drag(e.getRawX() - sx, e.getRawY() - sy);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(hold);
                    if (held) { held = false; return true; }
                    track(e);
                    float vx = 0, vy = 0;
                    if (vt != null) {
                        vt.computeCurrentVelocity(1000);
                        vx = vt.getXVelocity();
                        vy = vt.getYVelocity();
                    }
                    if (dragging && listener != null) listener.done(e.getRawX() - sx, e.getRawY() - sy, vx, vy);
                    dragging = false;
                    return true;
                default:
                    return true;
            }
        }
    }
}
