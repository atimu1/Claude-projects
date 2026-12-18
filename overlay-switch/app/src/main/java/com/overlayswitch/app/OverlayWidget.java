package com.overlayswitch.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.widget.RemoteViews;

/** Home Screen button: shows whether overlays are on, and flips them when tapped. */
public class OverlayWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c, m); }

    static void updateAll(Context c, AppWidgetManager m) {
        int[] ids = m.getAppWidgetIds(new ComponentName(c, OverlayWidget.class));
        if (ids == null || ids.length == 0) return;
        boolean off = Ovl.isOff(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.root, "setBackgroundResource", off ? R.drawable.widget_off : R.drawable.widget_on);
        v.setTextViewText(R.id.label, off ? "Overlays OFF · tap" : "Overlays ON");
        PendingIntent tap = PendingIntent.getActivity(c, 2, Ovl.toggleIntent(c),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, tap);
        m.updateAppWidget(ids, v);
    }
}
