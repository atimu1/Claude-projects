package com.staypayout.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;

/**
 * Invisible step between a tap and a listing's Airbnb calendar. In "browser" mode it
 * sends the link straight to a web browser, because the Airbnb app takes over
 * airbnb.com links and drops the listing, landing on the list of calendars.
 */
public class OpenActivity extends Activity {
    static final String EXTRA_URL = "url";

    static boolean inBrowser(SharedPreferences p) { return !"app".equals(p.getString("openIn", "browser")); }
    static void setInBrowser(SharedPreferences p, boolean b) { p.edit().putString("openIn", b ? "browser" : "app").apply(); }

    static Intent intent(android.content.Context c, String url) {
        return new Intent(c, OpenActivity.class).putExtra(EXTRA_URL, url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null) open(url);
        finish();
    }

    private void open(String url) {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        if (inBrowser(Calc.prefs(this))) {
            String pkg = browserPackage();
            if (pkg != null) {
                try {
                    startActivity(new Intent(view).setPackage(pkg));
                    return;
                } catch (ActivityNotFoundException ignored) {
                    // fall through to the normal way
                }
            }
        }
        try {
            startActivity(view);
        } catch (ActivityNotFoundException ignored) {
            // nothing can open web links
        }
    }

    /** The default web browser, or Chrome if there's no clear default. */
    private String browserPackage() {
        PackageManager pm = getPackageManager();
        ResolveInfo r = pm.resolveActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                PackageManager.MATCH_DEFAULT_ONLY);
        String pkg = r == null || r.activityInfo == null ? null : r.activityInfo.packageName;
        if (pkg == null || pkg.equals("android") || pkg.contains("resolver") || pkg.contains("airbnb")) {
            try {
                pm.getPackageInfo("com.android.chrome", 0);
                return "com.android.chrome";
            } catch (PackageManager.NameNotFoundException e) {
                return null;
            }
        }
        return pkg;
    }
}
