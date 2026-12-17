package com.feedguard.app;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The opaque panel drawn over the part of Instagram or Facebook that is blocked. */
final class Overlay {
    private final AccessibilityService svc;
    private final WindowManager wm;
    private final LinearLayout root;
    private final TextView title, sub;
    private final LinearLayout buttons;
    private boolean shown;
    private final Rect cur = new Rect();
    private final Look look;
    private final Button[] btns = new Button[2];

    Overlay(AccessibilityService svc) {
        this.svc = svc;
        look = new Look(svc);
        wm = (WindowManager) svc.getSystemService(AccessibilityService.WINDOW_SERVICE);

        root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setClickable(true);   // swallow taps and scrolls on the covered area
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);

        title = text(20, Look.ink(look.cover()), true);
        sub = text(15, Look.muted(look.cover()), false);
        root.addView(title);
        root.addView(sub);

        buttons = new LinearLayout(svc);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, dp(20), 0, 0);
        buttons.addView(btns[0] = button("Back", v -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)));
        buttons.addView(btns[1] = button("Leave app", v -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)));
        root.addView(buttons);
    }

    void show(Rect r, String head, String line) {
        if (r.height() < dp(24)) { hide(); return; }
        style();
        boolean words = look.coverText();
        title.setText(head);
        title.setVisibility(words ? View.VISIBLE : View.GONE);
        sub.setText(line);
        sub.setVisibility(!words || line == null || line.isEmpty() ? View.GONE : View.VISIBLE);
        buttons.setVisibility(words && r.height() > dp(260) ? View.VISIBLE : View.GONE);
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
            if (shown) wm.updateViewLayout(root, lp);
            else { wm.addView(root, lp); shown = true; }
        } catch (RuntimeException e) {
            shown = false;
        }
    }

    /** Applies the Appearance tab's colors. */
    private void style() {
        int c = look.cover();
        root.setBackgroundColor(look.coverWithAlpha());
        // Over a see-through cover the app shows behind, so pick text for the solid color.
        title.setTextColor(Look.ink(c));
        sub.setTextColor(Look.muted(c));
        for (Button b : btns) {
            b.setTextColor(c | 0xFF000000);
            ((GradientDrawable) b.getBackground()).setColor(Look.ink(c));
        }
    }

    void hide() {
        if (!shown) return;
        try { wm.removeView(root); } catch (RuntimeException ignored) { }
        shown = false;
    }

    boolean isShown() { return shown; }

    private TextView text(int sp, int color, boolean bold) {
        TextView t = new TextView(svc);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(svc);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(0xFF1F2933);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF5F1E8);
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
