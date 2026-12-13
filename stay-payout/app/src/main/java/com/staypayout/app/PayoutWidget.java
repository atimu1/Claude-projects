package com.staypayout.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/**
 * Home-screen widget. Android widgets cannot hold text fields, so the rate is
 * changed with -5 / -1 / +1 / +5 buttons and nights with preset chips; tapping
 * the payout opens the app to type exact values (fee, cleaning, any nights).
 */
public class PayoutWidget extends AppWidgetProvider {
    static final String ACTION_RATE = "com.staypayout.app.RATE";
    static final String ACTION_NIGHTS = "com.staypayout.app.NIGHTS";
    static final String EXTRA_DELTA = "delta";
    static final String EXTRA_NIGHTS = "nights";

    private static final int[] CHIP_IDS = {
            R.id.n7, R.id.n14, R.id.n28, R.id.n30, R.id.n31
    };

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, build(c));
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        SharedPreferences p = Calc.prefs(c);
        if (ACTION_RATE.equals(a)) {
            float r = Math.max(0f, Calc.rate(p) + i.getFloatExtra(EXTRA_DELTA, 0f));
            p.edit().putFloat("rate", r).apply();
            updateAll(c);
        } else if (ACTION_NIGHTS.equals(a)) {
            p.edit().putInt("nights", i.getIntExtra(EXTRA_NIGHTS, 30)).apply();
            updateAll(c);
        }
    }

    /** Redraw every placed copy of the widget. Safe to call when none exist. */
    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, PayoutWidget.class));
        if (ids != null && ids.length > 0) m.updateAppWidget(ids, build(c));
    }

    static RemoteViews build(Context c) {
        SharedPreferences p = Calc.prefs(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_payout);
        int n = Calc.nights(p);

        v.setTextViewText(R.id.w_net, Calc.money(Calc.net(p)));
        v.setTextViewText(R.id.w_detail, n + (n == 1 ? " night" : " nights")
                + " · fee " + Calc.plain(Calc.fee(p)) + "% · −" + Calc.money(Calc.feeAmount(p)));
        v.setTextViewText(R.id.w_rate, "$" + Calc.plain(Calc.rate(p)) + "/night");

        rateButton(c, v, R.id.r_m5, -5f, 1);
        rateButton(c, v, R.id.r_m1, -1f, 2);
        rateButton(c, v, R.id.r_p1, 1f, 3);
        rateButton(c, v, R.id.r_p5, 5f, 4);

        for (int k = 0; k < CHIP_IDS.length; k++) {
            int nights = Calc.PRESET_NIGHTS[k];
            boolean on = nights == n;
            v.setInt(CHIP_IDS[k], "setBackgroundResource", on ? R.drawable.chip_on : R.drawable.chip_off);
            v.setTextColor(CHIP_IDS[k], on ? 0xFFFFFFFF : 0xFF10131A);
            Intent i = new Intent(c, PayoutWidget.class)
                    .setAction(ACTION_NIGHTS)
                    .putExtra(EXTRA_NIGHTS, nights);
            v.setOnClickPendingIntent(CHIP_IDS[k], PendingIntent.getBroadcast(c, 10 + k, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        PendingIntent open = PendingIntent.getActivity(c, 100, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_top, open);
        return v;
    }

    private static void rateButton(Context c, RemoteViews v, int id, float delta, int code) {
        Intent i = new Intent(c, PayoutWidget.class)
                .setAction(ACTION_RATE)
                .putExtra(EXTRA_DELTA, delta);
        v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
}
