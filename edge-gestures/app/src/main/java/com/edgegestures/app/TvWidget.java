package com.edgegestures.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;

/** Home Screen (or panel) widget: one tap turns the living room TV on or off. */
public class TvWidget extends AppWidgetProvider {
    static final String ACTION_TV = "com.edgegestures.app.TV";
    static final int COLOR = 0xFF2A7F76, SOLID = 90;

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c, m, ids); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (ACTION_TV.equals(i.getAction())) {
            Tv.toggle(c);
            return;
        }
        super.onReceive(c, i);
    }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, TvWidget.class));
        if (ids != null && ids.length > 0) draw(c, m, ids);
    }

    private static void draw(Context c, AppWidgetManager m, int[] ids) {
        SharedPreferences p = Tv.prefs(c);
        int color = p.getInt("color", COLOR), solid = p.getInt("solid", SOLID);
        boolean lightBack = solid > 40 && Color.luminance(color) > 0.55f;
        int ink = lightBack ? 0xFF1F2933 : 0xFFFFFFFF;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.tv_widget);
        v.setInt(R.id.back, "setColorFilter", color | 0xFF000000);
        v.setInt(R.id.back, "setImageAlpha", Math.round(solid * 2.55f));
        v.setInt(R.id.icon, "setColorFilter", ink);
        v.setTextColor(R.id.label, ink);
        String s = Tv.status;
        v.setTextViewText(R.id.label, s == null ? "TV" : s);
        v.setViewVisibility(R.id.label, View.VISIBLE);
        // setup needs a screen, which Android lets a tapped widget open but not a background tap handler
        PendingIntent tap = Tv.paired(c)
                ? PendingIntent.getBroadcast(c, 3, new Intent(c, TvWidget.class).setAction(ACTION_TV)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.getActivity(c, 4, new Intent(c, MainActivity.class).putExtra("open_tv", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, tap);
        m.updateAppWidget(ids, v);
    }
}
