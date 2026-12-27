package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

/** One tab sticking out of the right side of the page, like a divider in a ring binder. Its name reads top to bottom. */
@SuppressLint("ViewConstructor")
final class BinderTab extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final String label;
    private final boolean selected;
    private final int fill, ink;
    private final float d;

    BinderTab(Context c, String label, boolean selected, int fill, int ink) {
        super(c);
        this.label = label;
        this.selected = selected;
        this.fill = fill;
        this.ink = ink;
        d = c.getResources().getDisplayMetrics().density;
        setContentDescription(label + (selected ? " tab, open" : " tab"));
        setClickable(true);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - (selected ? 2 : 8) * d, h = getHeight(), r = 13 * d, slant = 9 * d;
        // straight against the page, slanted shoulders, rounded outer corners
        path.reset();
        path.moveTo(0, 0);
        path.lineTo(w - r, slant);
        path.quadTo(w, slant + 2 * d, w, slant + r);
        path.lineTo(w, h - slant - r);
        path.quadTo(w, h - slant - 2 * d, w - r, h - slant);
        path.lineTo(0, h);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawPath(path, p);

        p.setColor(ink);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        float size = 14 * getResources().getDisplayMetrics().scaledDensity, room = h - 2 * slant - 12 * d;
        size = Math.min(size, w * 0.55f);
        p.setTextSize(size);
        float tw = p.measureText(label);
        if (tw > room) p.setTextSize(size * room / tw);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.save();
        c.rotate(90, w / 2, h / 2);
        c.drawText(label, w / 2, h / 2 - (fm.ascent + fm.descent) / 2, p);
        c.restore();
    }
}
