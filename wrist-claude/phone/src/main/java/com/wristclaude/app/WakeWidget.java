package com.wristclaude.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.RemoteViews;

/** Home Screen card: the "Hey Claude" switch and the last answer. */
public class WakeWidget extends AppWidgetProvider {
    private static final String FLIP = "com.wristclaude.app.FLIP";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { redraw(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (FLIP.equals(i.getAction())) Watch.setWake(c, i.getBooleanExtra("on", true));
        else super.onReceive(c, i);
    }

    static void redraw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, WakeWidget.class));
        if (ids.length > 0) try { m.updateAppWidget(ids, build(c)); } catch (RuntimeException ignored) { }
    }

    private static RemoteViews build(Context c) {
        Look l = new Look(c);
        int bg = l.widgetBg(), accent = l.accent();
        int ink = l.widgetOpacity() < 40 ? 0xFFFFFFFF : Look.ink(bg);
        boolean on = Watch.wake(c);
        String problem = l.str("w_problem"), q = l.str("w_q");
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.w_bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(l.widgetOpacity() * 2.55f));
        v.setTextViewText(R.id.w_title, !problem.isEmpty() ? problem : on ? "Say \"Hey Claude\" to your watch" : "\"Hey Claude\" is off");
        v.setTextColor(R.id.w_title, ink);
        v.setTextViewText(R.id.w_btn, Watch.waiting(c) ? "…" : on ? "ON" : "OFF");
        v.setContentDescription(R.id.w_btn, "Hey Claude is " + (on ? "on" : "off") + ". Tap to turn " + (on ? "off" : "on"));
        v.setColorStateList(R.id.w_btn, "setBackgroundTintList", ColorStateList.valueOf(on ? accent : Look.alpha(ink, 0.18f)));
        v.setTextColor(R.id.w_btn, on ? Look.ink(accent) : ink);
        v.setTextViewText(R.id.w_last, q + "\n" + l.str("w_a"));
        v.setTextColor(R.id.w_last, ink);
        v.setViewVisibility(R.id.w_last, q.isEmpty() ? View.GONE : View.VISIBLE);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.w_btn, PendingIntent.getBroadcast(c, 2,
                new Intent(c, WakeWidget.class).setAction(FLIP).putExtra("on", !on), f));
        v.setOnClickPendingIntent(R.id.w_all, PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f));
        return v;
    }
}
