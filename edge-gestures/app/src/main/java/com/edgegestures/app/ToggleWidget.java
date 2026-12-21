package com.edgegestures.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home Screen widget: one tap turns the edge gestures on or off. */
public class ToggleWidget extends AppWidgetProvider {
    static final String ACTION_TOGGLE = "com.edgegestures.app.TOGGLE";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        draw(c, m, ids);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (ACTION_TOGGLE.equals(i.getAction())) {
            Store s = new Store(c);
            s.setPaused(!s.paused());   // also redraws the widget and tile
            return;
        }
        super.onReceive(c, i);
    }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, ToggleWidget.class));
        if (ids != null && ids.length > 0) draw(c, m, ids);
    }

    private static void draw(Context c, AppWidgetManager m, int[] ids) {
        boolean on = !new Store(c).paused();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.label, on ? "Gestures ON" : "Gestures OFF");
        v.setInt(R.id.root, "setBackgroundResource", on ? R.drawable.widget_on : R.drawable.widget_off);
        Intent i = new Intent(c, ToggleWidget.class).setAction(ACTION_TOGGLE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, pi);
        m.updateAppWidget(ids, v);
    }
}
