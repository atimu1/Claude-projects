package com.fanswitch.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

/**
 * Sensi's own sign-in page. You type the password there; the app only picks up the key Sensi
 * answers with, saves it on this phone, and forgets the page.
 */
public class LoginActivity extends Activity {
    private static final String HOST = "manager.sensicomfort.com", PAGE = "https://" + HOST + "/";
    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView where;
    private ProgressBar bar;
    private String hook;
    private boolean early, done;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        hook = asset("hook.js");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setFitsSystemWindows(true);
        col.setBackgroundColor(0xFFFFFFFF);
        where = new TextView(this);
        where.setTextColor(0xFF33414B);
        where.setTextSize(13);
        where.setGravity(Gravity.CENTER_VERTICAL);
        where.setPadding(Math.round(16 * d), Math.round(10 * d), Math.round(16 * d), Math.round(10 * d));
        where.setText("Sign in with your Sensi account");
        col.addView(where);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        col.addView(bar, new LinearLayout.LayoutParams(-1, Math.round(4 * d)));
        web = new WebView(this);
        col.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(col);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);   // the page's "not a robot" check
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, hook, Collections.singleton("https://" + HOST));
            early = true;
        }
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int n) {
                bar.setProgress(n);
                bar.setVisibility(n < 100 ? View.VISIBLE : View.INVISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"https".equals(r.getUrl().getScheme());
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap i) {
                where.setText("🔒 " + Uri.parse(url).getHost());
                if (!early && ours(url)) v.evaluateJavascript(hook, null);
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (ours(url)) v.evaluateJavascript(hook, null);   // does nothing if it's already there
            }
        });
        web.loadUrl(PAGE);
        h.postDelayed(poll, 700);
    }

    private static boolean ours(String url) {
        Uri u = url == null ? Uri.EMPTY : Uri.parse(url);
        return "https".equals(u.getScheme()) && HOST.equals(u.getHost());
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (done || isFinishing()) return;
            if (ours(web.getUrl())) web.evaluateJavascript("window.__fanSwitch ? window.__fanSwitch.read() : ''", s -> {
                try {
                    Object o = new JSONTokener(s == null ? "\"\"" : s).nextValue();
                    if (o instanceof String && ((String) o).length() > 20) got((String) o);
                } catch (org.json.JSONException ignored) { }
            });
            h.postDelayed(this, 400);
        }
    };

    private void got(String key) {
        if (done) return;
        done = true;
        Fans.signIn(this, key);
        web.stopLoading();
        web.loadUrl("about:blank");
        CookieManager.getInstance().removeAllCookies(null);
        WebStorage.getInstance().deleteAllData();
        web.clearCache(true);
        web.clearFormData();
        setResult(RESULT_OK);
        finish();
    }

    private String asset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } catch (IOException e) {
            return "";
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        ((LinearLayout) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
