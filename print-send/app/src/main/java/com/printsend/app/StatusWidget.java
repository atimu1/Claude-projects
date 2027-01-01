package com.printsend.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home Screen card: printer status and progress, refreshed every 30 min and whenever the app is open. Tap opens the app; colors come from {@link Look}. */
public class StatusWidget extends AppWidgetProvider {
    static final String REFRESH = "com.printsend.app.REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c, this); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (REFRESH.equals(i.getAction())) { refresh(c, this); return; }
        super.onReceive(c, i);
    }

    private static void refresh(Context c, StatusWidget self) {
        WidgetJob.plan(c);
        final PendingResult pend = self.goAsync();
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try { refresh(app); } finally { if (pend != null) pend.finish(); }
        }).start();
    }

    /** Blocking: asks the printer and draws the answer. */
    static void refresh(Context c) {
        Printer pr = new Printer(c);
        if (!pr.ready()) { draw(c, "Print Send", "Open the app to set up"); return; }
        draw(c, pr.lastBig(), "Checking…");
        Printer.Reply r = pr.detail();
        if (r.ok() && r.json != null) {
            org.json.JSONObject d = r.json.optJSONObject("detail");
            String big = Printer.statusLine(d);
            String small = Printer.detailLines(d).replace('\n', ' ').trim();
            pr.remember(big, small);
            draw(c, big, pr.label() + " · " + small);
        } else {
            draw(c, "Offline", r.why());
        }
    }

    /** Redraws from the last saved status (no network). */
    static void redraw(Context c) {
        Printer pr = new Printer(c);
        draw(c, pr.ready() ? pr.lastBig() : "Print Send", pr.ready() ? pr.label() + " · " + pr.lastSmall() : "Open the app to set up");
    }

    static void draw(Context c, String big, String small) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, StatusWidget.class));
        if (ids == null || ids.length == 0) return;
        Look look = new Look(c);
        int bg = look.widgetBg();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.bg, "setImageAlpha", Math.round(look.widgetOpacity() * 255 / 100f));
        boolean seeThrough = look.widgetOpacity() < 40;
        v.setTextViewText(R.id.big, big);
        v.setTextColor(R.id.big, look.widgetAccent());
        v.setTextViewText(R.id.small, small);
        v.setTextColor(R.id.small, seeThrough ? 0xFFFFFFFF : Look.muted(bg));
        // Tap opens the app (which refreshes the status and this card).
        Intent tap = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 3, tap,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }
}
