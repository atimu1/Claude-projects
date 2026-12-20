package com.fivegswitch.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.widget.RemoteViews;

/** Home Screen button: shows 5G or 4G, and switches when tapped. Colors come from {@link Look}. */
public class NetWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c, m); }

    static void updateAll(Context c, AppWidgetManager m) {
        int[] ids = m.getAppWidgetIds(new ComponentName(c, NetWidget.class));
        if (ids == null || ids.length == 0) return;
        Look look = new Look(c);
        String mode = Net.mode(c);
        boolean on = "5g".equals(mode);
        int bg = look.widgetBg();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.bg, "setImageAlpha", Math.round(look.widgetOpacity() * 255 / 100f));
        int ink = look.widgetOpacity() < 40 ? 0xFFFFFFFF : Look.ink(bg);
        v.setTextViewText(R.id.big, mode.isEmpty() ? "5G" : on ? "5G" : "4G");
        v.setTextColor(R.id.big, on ? look.widgetAccent() : ink);
        v.setTextViewText(R.id.small, mode.isEmpty() ? "set up" : on ? "tap for 4G" : "tap for 5G");
        v.setTextColor(R.id.small, ink);
        PendingIntent tap = PendingIntent.getActivity(c, 2, Net.toggleIntent(c),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, tap);
        m.updateAppWidget(ids, v);
    }
}
