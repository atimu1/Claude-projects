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
    void open(String panelId, int fromSide) {
        panels = store.panels();
        if (panels.isEmpty()) return;
        index = 0;
        for (int i = 0; i < panels.size(); i++) if (panels.get(i).id.equals(panelId)) index = i;
        side = fromSide;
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

    /** Closes with the chosen close animation. */
    void close() {
        if (!shown) return;
        if (store.panelCloseStyle() == 2 && card != null) {
            int[] loc = new int[2];
            card.getLocationOnScreen(loc);
            shatter(loc[0] + card.getWidth() / 2f, loc[1] + card.getHeight() / 2f);
            return;
        }
        shown = false;
        h.removeCallbacks(saveNotes);
        saveNow();
        final Root r = root;
        final View cd = card;
        root = null;
        card = null;
        if (r == null) return;
        Runnable remove = () -> removeWindow(r);
        if (cd != null) {
            if (store.panelCloseStyle() == 1) cd.animate().alpha(0f).scaleX(0.95f).scaleY(0.95f).setDuration(ms(170)).start();
            else cd.animate().translationX(edgeOffset(cd)).setInterpolator(new AccelerateInterpolator()).setDuration(ms(200)).start();
        }
        r.animate().alpha(0f).setDuration(ms(210)).withEndAction(remove).start();
    }

    /** Breaks the panel into hundreds of pieces that fly out from (fx, fy). */
    void shatter(float fx, float fy) {
        if (!shown) return;
        shown = false;
        h.removeCallbacks(saveNotes);
        saveNow();
        final Root r = root;
        final View cd = card;
        root = null;
        card = null;
        if (r == null) return;
        if (cd != null && cd.getWidth() > 0) {
            int[] loc = new int[2];
            cd.getLocationOnScreen(loc);
            RectF rect = new RectF(loc[0], loc[1], loc[0] + cd.getWidth(), loc[1] + cd.getHeight());
            Panel p = (Panel) cd.getTag();
            svc.fxShatter(snapshot(cd), rect, p != null ? p.colorWithAlpha() : 0xFF202326, fx, fy,
                    store.panelAnimSpeed() / 100f);
        }
        r.setVisibility(View.INVISIBLE);
        h.post(() -> removeWindow(r));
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
     * Moves to the next (dir = -1, swiped left) or previous (dir = +1) panel, wrapping around.
     * The old panel keeps going the way it was thrown; the new one comes in behind it.
     */
    private void switchTo(int dir, float startDx, float velocity) {
        if (root == null || card == null || panels.size() < 2) {
            if (card != null) card.animate().translationX(0).rotation(0).alpha(1f).setDuration(ms(160)).start();
            return;
        }
        int n = panels.size();
        index = ((index - dir) % n + n) % n;
        final View old = card;
        card = buildCard(panels.get(index));
        root.addView(card);
        View nw = card;
        float sw = screenW();
        float sign = dir;   // -1 = going left
        long dur = ms(Math.max(140, Math.min(320, 260 - Math.abs(velocity) / dp(10))));
        switch (store.panelSwitchStyle()) {
            case 1: // slide
                old.animate().translationX(sign * sw).setDuration(dur).withEndAction(() -> root(old)).start();
                nw.setTranslationX(-sign * sw);
                nw.animate().translationX(0).setInterpolator(new DecelerateInterpolator(2f)).setDuration(dur).start();
                break;
            case 2: // zoom
                old.animate().scaleX(1.3f).scaleY(1.3f).alpha(0f).translationX(startDx + sign * dp(40)).setDuration(dur).withEndAction(() -> root(old)).start();
                nw.setScaleX(0.7f); nw.setScaleY(0.7f); nw.setAlpha(0f);
                nw.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(dur).start();
                break;
            case 3: // flip
                old.setCameraDistance(dp(1200));
                nw.setCameraDistance(dp(1200));
                old.animate().rotationY(-sign * 90).alpha(0.4f).setDuration(dur / 2).withEndAction(() -> root(old)).start();
                nw.setRotationY(sign * 90);
                nw.setAlpha(0.4f);
                nw.animate().rotationY(0).alpha(1f).setStartDelay(dur / 2).setDuration(dur / 2).start();
                break;
            default: // fly through: thrown off with a spin, the next one flies in
                old.animate().translationX(sign * (sw + old.getWidth())).rotation(sign * 22).scaleX(0.85f).scaleY(0.85f)
                        .alpha(0.7f).setInterpolator(new AccelerateInterpolator(1.2f)).setDuration(dur).withEndAction(() -> root(old)).start();
                nw.setTranslationX(-sign * (sw * 0.9f));
                nw.setRotation(-sign * 14);
                nw.setScaleX(0.85f); nw.setScaleY(0.85f);
                nw.animate().translationX(0).rotation(0).scaleX(1f).scaleY(1f)
                        .setInterpolator(new DecelerateInterpolator(2f)).setDuration(ms(300)).start();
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

        LinearLayout col = new LinearLayout(svc);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(10), dp(p.showTitle ? 12 : 10), dp(10), dp(8));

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
            case Panel.APPS: body = appsBody(p, w - dp(20), ink); break;
            case Panel.NOTES: body = notesBody(p, ink, muted); break;
            default: body = widgetsBody(p, w - dp(20), muted); break;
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
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(w, hgt,
                Gravity.CENTER_VERTICAL | (sd == Zone.LEFT ? Gravity.START : Gravity.END));
        flp.setMargins(dp(8), 0, dp(8), 0);
        s.setLayoutParams(flp);

        // Drag it: it follows your finger. Throw it, or drag it far, for the next panel.
        s.listener = new Swipe.Listener() {
            @Override public void drag(float dx) {
                s.setTranslationX(dx);
                s.setRotation(dx / w * 8f);
                s.setAlpha(1f - Math.min(0.35f, Math.abs(dx) / w * 0.35f));
            }
            @Override public void done(float dx, float vx) {
                boolean thrown = Math.abs(vx) > dp(700);
                boolean far = Math.abs(dx) > w * 0.3f;
                if (thrown || far) {
                    float dirVal = thrown ? vx : dx;
                    switchTo(dirVal < 0 ? -1 : 1, dx, vx);
                } else {
                    s.animate().translationX(0).rotation(0).alpha(1f).setDuration(ms(160)).start();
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
            list.addView(emptyText("No widgets yet. Add them in Edge Gestures → Panels → " + p.name + ".", muted));
            return sv;
        }
        AppWidgetManager awm = AppWidgetManager.getInstance(svc);
        Context themed = new ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault);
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
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(wd[1]));
                lp.setMargins(0, dp(4), 0, dp(6));
                list.addView(v, lp);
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
            grid.addView(emptyText("No apps yet. Pick them in Edge Gestures → Panels → " + p.name + ".", ink));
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
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<String[]> rows = new ArrayList<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || !seen.add(pkg)) continue;
            String label = r.loadLabel(pm).toString();
            LABELS.put(pkg, label);
            rows.add(new String[]{label, pkg});
        }
        java.util.Collections.sort(rows, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        List<String> out = new ArrayList<>();
        for (String[] r : rows) out.add(r[1]);
        allCache = out;
        return out;
    }

    /** Loads the list and every icon ahead of time, off the main thread. */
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
            d = c.getPackageManager().getApplicationIcon(pkg);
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
            }
        });
        return e;
    }

    private static boolean isLight(int c) {
        double l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c);
        return l > 150;
    }

    /** A panel that follows your finger sideways, without stealing taps or up/down scrolling. */
    static final class Swipe extends FrameLayout {
        interface Listener { void drag(float dx); void done(float dx, float vx); }

        Listener listener;
        private float sx, sy;
        private boolean dragging;
        private final int slop;
        private VelocityTracker vt;

        Swipe(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        }

        private boolean horizontal(MotionEvent e) {
            float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
            return Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f;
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
                    if (!dragging && horizontal(e)) {
                        dragging = true;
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
                    sx = e.getRawX();
                    sy = e.getRawY();
                    dragging = false;
                    if (vt != null) vt.clear();
                    track(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (!dragging && horizontal(e)) dragging = true;
                    if (dragging && listener != null) listener.drag(e.getRawX() - sx);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    track(e);
                    float vx = 0;
                    if (vt != null) {
                        vt.computeCurrentVelocity(1000);
                        vx = vt.getXVelocity();
                    }
                    if (dragging && listener != null) listener.done(e.getRawX() - sx, vx);
                    dragging = false;
                    return true;
                default:
                    return true;
            }
        }
    }
}
