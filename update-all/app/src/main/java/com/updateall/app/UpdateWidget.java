package com.updateall.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.util.Date;

/** Home Screen button: how many updates are waiting; one tap installs them all. */
public class UpdateWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, UpdateWidget.class));
        if (ids == null || ids.length == 0) return;
        Look look = new Look(c);
        int bg = look.widgetBg();
        boolean clear = look.widgetOpacity() < 40;
        int n = Apps.updates(c);
        String big, small;
        if (Engine.running()) {
            big = "Updating…";
            small = Engine.status;
        } else if (Apps.checked(c) == 0) {
            big = "Update all";
            small = "Tap to check";
        } else if (n == 0) {
            big = "All up to date";
            small = "Checked " + DateFormat.getTimeFormat(c).format(new Date(Apps.checked(c)));
        } else {
            big = n == 1 ? "1 update" : n + " updates";
            small = Apps.needsOk(c) ? "Tap to finish in the app" : "Tap to update all";
        }
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.bg, "setImageAlpha", Math.round(look.widgetOpacity() * 255 / 100f));
        v.setTextViewText(R.id.big, big);
        v.setTextViewText(R.id.small, small);
        v.setTextColor(R.id.big, n > 0 || Engine.running() ? look.accent() : clear ? 0xFFFFFFFF : Look.ink(bg));
        v.setTextColor(R.id.small, clear ? 0xFFFFFFFF : Look.muted(bg));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.root, n > 0 && Apps.needsOk(c)
                ? PendingIntent.getActivity(c, 2, MainActivity.updateAllIntent(c), flags)
                : PendingIntent.getBroadcast(c, 3, new Intent(c, Receiver.class).setAction(Receiver.RUN), flags));
        m.updateAppWidget(ids, v);
    }
}
