package com.tuesdaysaver.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/** Home Screen card: the perks you can use now and what's coming next Tuesday. */
public class TuesdayWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        WidgetJob.plan(c);
        redraw(c);
        PendingResult r = goAsync();
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try { if (Link.poll(app) | News.refresh(app, false)) redraw(app); } finally { r.finish(); }
        }).start();
    }

    static void redraw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, TuesdayWidget.class));
        if (ids.length > 0) try { m.updateAppWidget(ids, build(c)); } catch (RuntimeException ignored) { }
    }

    private static RemoteViews build(Context c) {
        Look look = new Look(c);
        int bg = look.widgetBg(), accent = look.accent();
        boolean clear = look.widgetOpacity() < 40;
        int ink = clear ? 0xFFFFFFFF : Look.ink(bg), muted = clear ? 0xFFE6E9EC : Look.muted(bg);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.w_bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(look.widgetOpacity() * 2.55f));
        v.setTextColor(R.id.w_title, ink);
        v.setTextViewText(R.id.w_status, Lines.status(c));
        v.setTextColor(R.id.w_status, muted);
        v.setTextColor(R.id.w_run, accent);
        v.setViewVisibility(R.id.w_run, Saver.busy() ? View.INVISIBLE : View.VISIBLE);
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_head, open);
        v.setOnClickPendingIntent(R.id.w_run, PendingIntent.getActivity(c, 2,
                new Intent(c, RunActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_IMMUTABLE));

        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(false).setViewTypeCount(3);
        List<Lines.Tile> tiles = Lines.tiles(c);
        for (int i = 0; i < tiles.size(); i++) {
            Lines.Tile x = tiles.get(i);
            boolean big = x.size == Lines.Tile.BIG;
            RemoteViews r = new RemoteViews(c.getPackageName(), x.size == Lines.Tile.HEAD ? R.layout.row_head : big ? R.layout.row_big : R.layout.row_small);
            r.setTextViewText(R.id.r_name, x.name);
            r.setTextColor(R.id.r_name, x.size == Lines.Tile.HEAD ? accent : big ? ink : muted);
            if (x.size != Lines.Tile.HEAD) {
                r.setTextViewText(R.id.r_tag, x.tag);
                r.setTextColor(R.id.r_tag, x.hot ? accent : muted);
                r.setViewVisibility(R.id.r_tag, x.tag.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (big) {
                r.setInt(R.id.r_bg, "setColorFilter", ink);
                r.setInt(R.id.r_bg, "setImageAlpha", 24);
                r.setTextViewText(R.id.r_note, x.note);
                r.setTextColor(R.id.r_note, ink);
                r.setViewVisibility(R.id.r_note, x.note.isEmpty() ? View.GONE : View.VISIBLE);
            }
            r.setOnClickFillInIntent(R.id.r_root, new Intent());
            items.addItem(i, r);
        }
        v.setRemoteAdapter(R.id.w_list, items.build());
        v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getActivity(c, 3,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_MUTABLE));
        return v;
    }
}
