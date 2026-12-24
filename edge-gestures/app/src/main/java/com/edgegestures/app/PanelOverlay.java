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
    private FrameLayout root;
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

    void open(String panelId, int fromSide) {
        panels = store.panels();
        if (panels.isEmpty()) return;
        index = 0;
        for (int i = 0; i < panels.size(); i++) if (panels.get(i).id.equals(panelId)) index = i;
        side = fromSide;
        if (!shown) addWindow();
        showCard(0);
    }

    // ---------------------------------------------------------------- window

    @SuppressLint("ClickableViewAccessibility")
    private void addWindow() {
        root = new FrameLayout(svc) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) close();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        root.setBackgroundColor(Math.round(store.panelDim() * 2.55f) << 24);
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
        if (store.panelSlide()) {
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(160).start();
        }
    }

    void close() {
        if (!shown) return;
        shown = false;
        h.removeCallbacks(saveNotes);
        if (panels != null) store.savePanels(panels);
        final FrameLayout r = root;
        Runnable remove = () -> {
            try { wm.removeViewImmediate(r); } catch (RuntimeException ignored) { }
            if (host != null) {
                try { host.stopListening(); } catch (RuntimeException ignored) { }
                host = null;
            }
        };
        if (store.panelSlide() && card != null && r != null) {
            card.animate().translationX(edgeOffset()).setDuration(160).start();
            r.animate().alpha(0f).setDuration(170).withEndAction(remove).start();
        } else {
            remove.run();
        }
        root = null;
        card = null;
    }

    /** How far off-screen the panel sits, toward its edge. */
    private float edgeOffset() {
        int w = card != null ? card.getWidth() + dp(20) : dp(400);
        return currentSide() == Zone.LEFT ? -w : w;
    }

    private int currentSide() {
        Panel p = panels.get(index);
        return p.side == Panel.FOLLOW ? side : p.side;
    }

    // ---------------------------------------------------------------- cards

    /** dir: 0 = slide in from the edge; -1/+1 = came from swiping to the next/previous panel. */
    private void showCard(int dir) {
        if (root == null) return;
        if (card != null) root.removeView(card);
        Panel p = panels.get(index);
        int screenW = svc.getResources().getDisplayMetrics().widthPixels;
        int screenH = svc.getResources().getDisplayMetrics().heightPixels;
        int w = Math.min(dp(p.widthDp), screenW - dp(16));
        int hgt = Math.round(screenH * p.heightPct / 100f);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(w, hgt,
                Gravity.CENTER_VERTICAL | (currentSide() == Zone.LEFT ? Gravity.START : Gravity.END));
        flp.setMargins(dp(8), 0, dp(8), 0);
        card = buildCard(p, w, hgt);
        root.addView(card, flp);
        if (!store.panelSlide()) return;
        float from = dir == 0 ? (currentSide() == Zone.LEFT ? -(w + dp(20)) : w + dp(20)) : -dir * w * 0.6f;
        card.setTranslationX(from);
        card.setAlpha(dir == 0 ? 1f : 0.3f);
        card.animate().translationX(0).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    private void go(int newIndex, int dir) {
        if (newIndex < 0 || newIndex >= panels.size()) return;
        index = newIndex;
        showCard(dir);
    }

    private View buildCard(Panel p, int w, int hgt) {
        Swipe s = new Swipe(svc);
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
        col.setPadding(dp(10), dp(12), dp(10), dp(8));

        TextView title = new TextView(svc);
        title.setText(p.name);
        title.setTextColor(ink);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(6), 0, dp(6), dp(8));
        col.addView(title);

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

        s.listener = new Swipe.Listener() {
            @Override public void drag(float dx) { s.setTranslationX(dx); }
            @Override public void done(float dx) {
                float t = w * 0.22f;
                boolean towardEdge = currentSide() == Zone.RIGHT ? dx > 0 : dx < 0;
                if (dx < -t && index < panels.size() - 1) go(index + 1, -1);
                else if (dx > t && index > 0) go(index - 1, 1);
                else if (towardEdge && Math.abs(dx) > w * 0.3f) close();
                else s.animate().translationX(0).setDuration(150).start();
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

    /** A panel card that can be dragged sideways to switch panels, without stealing taps or scrolling. */
    static final class Swipe extends FrameLayout {
        interface Listener { void drag(float dx); void done(float dx); }

        Listener listener;
        private float sx, sy;
        private boolean dragging;
        private final int slop;

        Swipe(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        }

        private boolean horizontal(MotionEvent e) {
            float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
            return Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.3f;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = e.getRawX();
                    sy = e.getRawY();
                    dragging = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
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
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && horizontal(e)) dragging = true;
                    if (dragging && listener != null) listener.drag(e.getRawX() - sx);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && listener != null) listener.done(e.getRawX() - sx);
                    dragging = false;
                    return true;
                default:
                    return true;
            }
        }
    }
}
