package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The apps panel's grid. Normal: tap an app to open it, hold it for its app settings, hold an
 * empty spot to start editing. Editing: + on every empty spot (tap to pick apps), a short hold
 * picks an app or widget up to drag it, a hold near a widget's bottom/right edge resizes it,
 * the small x removes.
 */
@SuppressLint("ViewConstructor")
final class AppsPanelView extends FrameLayout {

    interface Host {
        void launch(String pkg, View cell);
        void appInfo(String pkg);
        void changed();
        void requestEdit(boolean on);
        void addWidgetAt(int slot);
        View widgetView(int id, int wPx, int hPx);
    }

    private static final long DRAG_HOLD_MS = 140;

    private final Panel p;
    private final Host host;
    private final float dp;
    private final int ink, muted;
    private final int innerW;
    private final Handler h = new Handler(Looper.getMainLooper());
    final ScrollView sv;
    private final LinearLayout grid;
    boolean edit;

    /** Hit boxes, in grid coordinates: {index, left, top, right, bottom, isWidget}. */
    private final ArrayList<int[]> cells = new ArrayList<>();
    private int cellW, cellH;

    AppsPanelView(Context c, Panel p, int innerW, int ink, int muted, boolean edit, Host host) {
        super(c);
        this.p = p;
        this.host = host;
        this.ink = ink;
        this.muted = muted;
        this.innerW = innerW;
        this.edit = edit;
        dp = c.getResources().getDisplayMetrics().density;
        sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        View.OnLongClickListener startEdit = v -> {
            if (!this.edit) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                host.requestEdit(true);
            }
            return true;
        };
        grid.setOnLongClickListener(startEdit);
        setOnLongClickListener(startEdit);
        build();
    }

    private int dp(float v) { return Math.round(v * dp); }

    private List<String> list() {
        return p.allApps ? PanelOverlay.allApps(getContext()) : p.apps;
    }

    // ---------------------------------------------------------------- layout

    void build() {
        grid.removeAllViews();
        cells.clear();
        List<String> list = list();
        int cols = Math.max(1, p.columns);
        cellW = innerW / cols;
        int icon = dp(p.iconDp);
        cellH = icon + dp(p.appNames ? 26 : 16);
        int n = list.size();
        int rowsAfter = Math.max(edit ? 1 : 0, p.extraRows);
        int extra = p.allApps ? 0 : ((cols - n % cols) % cols) + cols * rowsAfter;
        if (n == 0 && !edit) {
            TextView t = new TextView(getContext());
            t.setText("Hold here to add apps and widgets.");
            t.setTextColor(muted);
            t.setPadding(dp(8), dp(8), dp(8), dp(8));
            t.setOnLongClickListener(v -> { host.requestEdit(true); return true; });
            grid.addView(t);
            return;
        }
        int y = 0, col = 0;
        LinearLayout row = null;
        for (int i = 0; i < n + extra; i++) {
            String e = i < n ? list.get(i) : "";
            if (Panel.isWidget(e)) {
                if (col != 0) { y += cellH; col = 0; row = null; }
                int[] w = Panel.widgetParts(e);
                int span = Math.max(1, Math.min(cols, w[1]));
                int wPx = span * cellW, hPx = dp(w[2]);
                FrameLayout box = new FrameLayout(getContext());
                View wv = host.widgetView(w[0], wPx, hPx);
                // outside editing, taps and long presses go through a box that makes sure they reach the widget
                final int wid = w[0];
                box.addView(edit ? wv : new WidgetBox(getContext(), wv, host::appInfo, () -> host.widgetView(wid, wPx, hPx)), new LayoutParams(wPx, hPx));
                if (edit) {
                    box.addView(editOutline(wPx, hPx));
                    box.addView(badge("✕"), new LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END));
                    TextView grip = badge("⤡");
                    box.addView(grip, new LayoutParams(dp(26), dp(26), Gravity.BOTTOM | Gravity.END));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wPx, hPx);
                lp.setMargins(0, 0, 0, dp(6));
                grid.addView(box, lp);
                cells.add(new int[]{i, 0, y, wPx, y + hPx, 1});
                y += hPx + dp(6);
                continue;
            }
            if (col == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cellH));
            }
            row.addView(cell(e, icon), new LinearLayout.LayoutParams(cellW, cellH));
            cells.add(new int[]{i, col * cellW, y, (col + 1) * cellW, y + cellH, 0});
            col++;
            if (col == cols) { col = 0; y += cellH; }
        }
    }

    private View editOutline(int w, int hh) {
        View o = new View(getContext());
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setStroke(dp(2), 0xAAFFFFFF, dp(6), dp(4));
        o.setBackground(g);
        o.setLayoutParams(new LayoutParams(w, hh));
        return o;
    }

    private View cell(String e, int iconPx) {
        FrameLayout f = new FrameLayout(getContext());
        LinearLayout c = new LinearLayout(getContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, dp(6), 0, dp(4));
        f.addView(c, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        boolean real = Store.isPackage(e)
                && Actions.canLaunch(getContext(), e);
        if (real) {
            ImageView iv = new ImageView(getContext());
            iv.setImageDrawable(PanelOverlay.shapedIcon(getContext(), e, iconPx, p.iconRadius));
            c.addView(iv, new LinearLayout.LayoutParams(iconPx, iconPx));
            if (p.appNames) {
                TextView t = new TextView(getContext());
                t.setText(PanelOverlay.labelFor(getContext(), e));
                t.setTextColor(ink);
                t.setTextSize(10);
                t.setMaxLines(1);
                t.setGravity(Gravity.CENTER);
                t.setPadding(dp(2), dp(3), dp(2), 0);
                c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (edit) {
                f.addView(badge("✕"), new LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END));
            } else {
                f.setOnClickListener(v -> host.launch(e, v));
                f.setOnLongClickListener(v -> {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    host.appInfo(e);
                    return true;
                });
            }
        } else {
            if (edit) {
                TextView plus = new TextView(getContext());
                plus.setText("+");
                plus.setTextSize(22);
                plus.setTextColor(0xCCD0D4D9);
                plus.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(iconPx * 0.28f);
                g.setColor(0x33D0D4D9);
                plus.setBackground(g);
                c.addView(plus, new LinearLayout.LayoutParams(iconPx, iconPx));
                if (e.startsWith("pick:") || e.startsWith("find:")) {
                    TextView hint = new TextView(getContext());
                    hint.setText(e.substring(5).split("\\|")[0]);
                    hint.setTextColor(0xAAD0D4D9);
                    hint.setTextSize(8);
                    hint.setMaxLines(2);
                    hint.setGravity(Gravity.CENTER);
                    c.addView(hint, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            } else {
                f.setOnLongClickListener(v -> {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    host.requestEdit(true);
                    return true;
                });
            }
        }
        return f;
    }

    private TextView badge(String s) {
        TextView b = new TextView(getContext());
        b.setText(s);
        b.setTextSize(11);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(0xFF1F2933);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xEEE6E9EC);
        b.setBackground(g);
        return b;
    }

    // ---------------------------------------------------------------- editing touches

    private int[] hit(float x, float yInGrid) {
        for (int[] c : cells) {
            if (x >= c[1] && x < c[3] && yInGrid >= c[2] && yInGrid < c[4]) return c;
        }
        return null;
    }

    private float downX, downY, lastY;
    private int[] downCell;
    private boolean dragging, resizing, scrolling;
    private int dragIndex = -1;
    private ImageView ghost;
    private int resizeStartSpan, resizeStartH;
    private final Runnable hold = this::holdReached;

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return edit && picker == null;   // while editing, this view handles touches itself (but not the app list)
    }

    private void holdReached() {
        if (!edit || downCell == null || scrolling) return;
        List<String> list = list();
        int i = downCell[0];
        if (i >= list.size()) return;
        String e = list.get(i);
        boolean widget = downCell[5] == 1;
        if (!widget && !Store.isPackage(e)) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (widget) {
            float gy = downY + sv.getScrollY();
            boolean nearEdge = downX > downCell[3] - dp(36) || gy > downCell[4] - dp(36);
            if (nearEdge) {
                resizing = true;
                int[] w = Panel.widgetParts(e);
                resizeStartSpan = w[1];
                resizeStartH = w[2];
                dragIndex = i;
                return;
            }
        }
        dragging = true;
        dragIndex = i;
        ghost = new ImageView(getContext());
        if (widget) {
            ghost.setImageDrawable(null);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(0x66FFFFFF);
            ghost.setBackground(g);
            addView(ghost, new LayoutParams(Math.min(downCell[3] - downCell[1], dp(160)), dp(80)));
        } else {
            ghost.setImageDrawable(PanelOverlay.shapedIcon(getContext(), e, dp(p.iconDp), p.iconRadius));
            addView(ghost, new LayoutParams(dp(p.iconDp * 1.2f), dp(p.iconDp * 1.2f)));
        }
        ghost.setAlpha(0.9f);
        moveGhost(downX, downY);
    }

    private void moveGhost(float x, float y) {
        if (ghost == null) return;
        ViewGroup.LayoutParams lp = ghost.getLayoutParams();
        ghost.setTranslationX(x - lp.width / 2f);
        ghost.setTranslationY(y - lp.height / 2f);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!edit || picker != null) return super.onTouchEvent(e);
        float x = e.getX(), y = e.getY();
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = x;
                downY = y;
                lastY = y;
                downCell = hit(x, y + sv.getScrollY());
                dragging = resizing = scrolling = false;
                h.postDelayed(hold, DRAG_HOLD_MS);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging && !resizing) {
                    if (!scrolling && Math.hypot(x - downX, y - downY) > slop) {
                        scrolling = true;
                        h.removeCallbacks(hold);
                    }
                    if (scrolling) sv.scrollBy(0, Math.round(lastY - y));
                } else if (dragging) {
                    moveGhost(x, y);
                    // scroll when dragging near the top or bottom
                    if (y < dp(40)) sv.scrollBy(0, -dp(8));
                    else if (y > getHeight() - dp(40)) sv.scrollBy(0, dp(8));
                    int[] target = hit(x, y + sv.getScrollY());
                    if (target != null && target[0] != dragIndex && !p.allApps) {
                        List<String> list = p.apps;
                        while (list.size() <= target[0]) list.add("");
                        String item = list.remove(dragIndex);
                        list.add(Math.min(target[0], list.size()), item);
                        dragIndex = target[0];
                        build();
                    }
                } else {   // resizing a widget
                    String ent = p.apps.get(dragIndex);
                    int[] w = Panel.widgetParts(ent);
                    int cols = Math.max(1, p.columns);
                    int span = Math.max(1, Math.min(cols, resizeStartSpan + Math.round((x - downX) / cellW)));
                    int hDp = Math.max(60, Math.min(900, resizeStartH + Math.round((y - downY) / dp)));
                    String next = Panel.widgetEntry(w[0], span, hDp);
                    if (!next.equals(ent)) {
                        p.apps.set(dragIndex, next);
                        build();
                    }
                }
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                h.removeCallbacks(hold);
                if (ghost != null) {
                    removeView(ghost);
                    ghost = null;
                }
                if (dragging || resizing) {
                    dragging = resizing = false;
                    host.changed();
                    build();
                    return true;
                }
                if (scrolling || e.getActionMasked() == MotionEvent.ACTION_CANCEL) return true;
                if (downCell == null) {   // a tap on empty space: done editing
                    host.requestEdit(false);
                    return true;
                }
                tap(downCell, x, y + sv.getScrollY());
                return true;
            }
            default:
                return true;
        }
    }

    private void tap(int[] c, float x, float gy) {
        if (p.allApps) return;
        List<String> list = p.apps;
        int i = c[0];
        String e = i < list.size() ? list.get(i) : "";
        boolean onBadge = x > c[3] - dp(26) && gy < c[2] + dp(26);
        if (c[5] == 1) {   // widget: the corner x removes it
            if (onBadge) {
                list.set(i, "");
                host.changed();
                build();
            }
            return;
        }
        if (Store.isPackage(e)) {
            if (onBadge) {
                list.set(i, "");
                trimEnd();
                host.changed();
                build();
            }
            return;
        }
        openPicker(i);
    }

    private void trimEnd() {
        while (!p.apps.isEmpty() && p.apps.get(p.apps.size() - 1).isEmpty()) p.apps.remove(p.apps.size() - 1);
    }

    // ---------------------------------------------------------------- app picker with search

    private View picker;

    boolean pickerOpen() { return picker != null; }

    void closePicker() {
        if (picker != null) removeView(picker);
        picker = null;
    }

    private void openPicker(int slot) {
        closePicker();
        Context c = getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2181B1F);
        bg.setCornerRadius(dp(16));
        box.setBackground(bg);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.setClickable(true);

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = new EditText(c);
        search.setHint("Search apps");
        search.setHintTextColor(0xFF8A939C);
        search.setTextColor(0xFFF2F4F7);
        search.setTextSize(14);
        search.setSingleLine(true);
        GradientDrawable sb = new GradientDrawable();
        sb.setCornerRadius(dp(10));
        sb.setColor(0x22FFFFFF);
        search.setBackground(sb);
        search.setPadding(dp(10), dp(6), dp(10), dp(6));
        top.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = new TextView(c);
        close.setText("✕");
        close.setTextColor(0xFFF2F4F7);
        close.setTextSize(16);
        close.setPadding(dp(12), dp(6), dp(6), dp(6));
        close.setOnClickListener(v -> closePicker());
        top.addView(close);
        box.addView(top);

        TextView widgetRow = new TextView(c);
        widgetRow.setText("+ Put a widget here");
        widgetRow.setTextColor(0xFF7FD6CC);
        widgetRow.setTextSize(13);
        widgetRow.setTypeface(Typeface.DEFAULT_BOLD);
        widgetRow.setPadding(dp(6), dp(10), dp(6), dp(6));
        widgetRow.setOnClickListener(v -> { closePicker(); host.addWidgetAt(slot); });
        box.addView(widgetRow);

        TextView addMany = new TextView(c);
        addMany.setTextColor(0xFF1F2933);
        addMany.setTextSize(13);
        addMany.setTypeface(Typeface.DEFAULT_BOLD);
        addMany.setGravity(Gravity.CENTER);
        addMany.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable ab = new GradientDrawable();
        ab.setCornerRadius(dp(10));
        ab.setColor(0xFF7FD6CC);
        addMany.setBackground(ab);
        addMany.setVisibility(GONE);
        box.addView(addMany);

        TextView tip = new TextView(c);
        tip.setText("Tap an app to put it here. Hold to pick several at once.");
        tip.setTextColor(0xFF8A939C);
        tip.setTextSize(11);
        tip.setPadding(dp(6), dp(2), dp(6), dp(4));
        box.addView(tip);

        ScrollView list = new ScrollView(c);
        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        list.addView(rows);
        box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        List<String> all = new ArrayList<>(PanelOverlay.allApps(c));
        Set<String> chosen = new java.util.LinkedHashSet<>();
        boolean[] multi = {false};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            rows.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase();
            for (String pkg : all) {
                String label = PanelOverlay.labelFor(c, pkg);
                if (!q.isEmpty() && !label.toLowerCase().contains(q)) continue;
                LinearLayout r = new LinearLayout(c);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(dp(4), dp(6), dp(4), dp(6));
                if (chosen.contains(pkg)) r.setBackgroundColor(0x337FD6CC);
                ImageView iv = new ImageView(c);
                iv.setImageDrawable(PanelOverlay.iconFor(c, pkg));
                r.addView(iv, new LinearLayout.LayoutParams(dp(32), dp(32)));
                TextView t = new TextView(c);
                t.setText((chosen.contains(pkg) ? "✓  " : "") + label);
                t.setTextColor(0xFFF2F4F7);
                t.setTextSize(14);
                t.setPadding(dp(10), 0, 0, 0);
                r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                r.setOnClickListener(v -> {
                    if (multi[0]) {
                        if (!chosen.remove(pkg)) chosen.add(pkg);
                        addMany.setText("Add " + chosen.size() + " app" + (chosen.size() == 1 ? "" : "s") + " here");
                        addMany.setVisibility(chosen.isEmpty() ? GONE : VISIBLE);
                        fill[0].run();
                    } else {
                        List<String> one = new ArrayList<>();
                        one.add(pkg);
                        place(slot, one);
                    }
                });
                r.setOnLongClickListener(v -> {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    multi[0] = true;
                    chosen.add(pkg);
                    addMany.setText("Add " + chosen.size() + " app" + (chosen.size() == 1 ? "" : "s") + " here");
                    addMany.setVisibility(VISIBLE);
                    tip.setText("Tap more apps to add them too, then press Add.");
                    fill[0].run();
                    return true;
                });
                rows.addView(r);
            }
        };
        addMany.setOnClickListener(v -> place(slot, new ArrayList<>(chosen)));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            public void onTextChanged(CharSequence s, int a, int b, int d) { }
            public void afterTextChanged(Editable ed) { fill[0].run(); }
        });
        fill[0].run();
        picker = box;
        addView(box, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    /** Puts apps at a spot: the first fills it, the rest go into the following empty spots (or are inserted). */
    private void place(int slot, List<String> pkgs) {
        if (pkgs.isEmpty()) return;
        List<String> list = p.apps;
        while (list.size() <= slot) list.add("");
        int at = slot;
        for (String pkg : pkgs) {
            if (at < list.size() && !Store.isPackage(list.get(at)) && !Panel.isWidget(list.get(at))) list.set(at, pkg);
            else list.add(Math.min(at, list.size()), pkg);
            at++;
        }
        host.changed();
        closePicker();
        build();
    }

    void setEdit(boolean on) {
        edit = on;
        closePicker();
        if (on && p.allApps) {
            // editing turns "all apps" into your own arrangement
            p.allApps = false;
            p.apps.clear();
            p.apps.addAll(PanelOverlay.allApps(getContext()));
            host.changed();
        }
        build();
    }
}
