package com.blackhole.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/** The list on the Home screen or in a side panel: tap the color to change urgency, ✓ to finish, Talk to add. */
public class ListWidget extends AppWidgetProvider {
    private static final String ACT = "com.blackhole.app.ROW";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, build(c));
    }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, ListWidget.class));
        if (ids.length > 0) try { m.updateAppWidget(ids, build(c)); } catch (RuntimeException ignored) { }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (!ACT.equals(i.getAction())) { super.onReceive(c, i); return; }
        String id = i.getStringExtra("id");
        if (id == null) return;
        if (i.getBooleanExtra("done", false)) Tasks.edit(c, id, t -> t.done = System.currentTimeMillis());
        else Tasks.cycle(c, id);
    }

    private static RemoteViews build(Context c) {
        SharedPreferences p = Look.get(c);
        int ink = p.getInt("w_ink", Look.W_INK), op = p.getInt("w_op", 78);
        boolean flash = p.getBoolean("flash", true);
        List<Tasks.Task> list = Tasks.open(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.w_bg, "setColorFilter", p.getInt("w_bg", Look.W_BG));
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(op * 2.55f));
        v.setTextViewText(R.id.w_title, list.isEmpty() ? "Black Hole" : "Black Hole · " + list.size());
        v.setTextColor(R.id.w_title, ink);
        v.setTextColor(R.id.w_empty, Look.alpha(ink, 70));
        v.setViewVisibility(R.id.w_empty, list.isEmpty() ? View.VISIBLE : View.GONE);
        int accent = p.getInt("accent", Look.ACCENT);
        v.setColorStateList(R.id.w_talk, "setBackgroundTintList", ColorStateList.valueOf(accent));
        v.setTextColor(R.id.w_talk, Look.ink(accent));
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        v.setOnClickPendingIntent(R.id.w_title, PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class)
                .putExtra("page", "list").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.w_talk, PendingIntent.getActivity(c, 2, new Intent(c, TalkActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_IMMUTABLE));

        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                .setHasStableIds(true).setViewTypeCount(2);
        int n = 0;
        for (Tasks.Task t : list) {
            if (n++ >= 60) break;
            boolean fl = flash && t.p == 0;
            int col = Tasks.color(c, t.p);
            RemoteViews r = new RemoteViews(c.getPackageName(), fl ? R.layout.row_flash : R.layout.row);
            r.setInt(R.id.r_a, "setColorFilter", col);
            r.setInt(R.id.r_a, "setImageAlpha", 40);
            if (fl) {
                r.setInt(R.id.r_b, "setColorFilter", col);
                r.setInt(R.id.r_b, "setImageAlpha", 165);
            }
            r.setTextViewText(R.id.r_p, Tasks.NAMES[t.p]);
            r.setColorStateList(R.id.r_p, "setBackgroundTintList", ColorStateList.valueOf(col));
            r.setTextColor(R.id.r_p, Look.ink(col));
            r.setTextViewText(R.id.r_t, t.text);
            r.setTextColor(R.id.r_t, ink);
            r.setTextColor(R.id.r_d, ink);
            r.setContentDescription(R.id.r_d, "Done: " + t.text);
            r.setOnClickFillInIntent(R.id.r_p, new Intent().putExtra("id", t.id));
            r.setOnClickFillInIntent(R.id.r_d, new Intent().putExtra("id", t.id).putExtra("done", true));
            items.addItem(t.id.hashCode() * 31L + t.id.length(), r);
        }
        v.setRemoteAdapter(R.id.w_list, items.build());
        v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getBroadcast(c, 3,
                new Intent(c, ListWidget.class).setAction(ACT), f | PendingIntent.FLAG_MUTABLE));
        return v;
    }
}
