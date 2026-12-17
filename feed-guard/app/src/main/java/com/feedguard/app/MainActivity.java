package com.feedguard.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Setup and settings: turn the guard on, set the story limit, choose what to hide. */
public class MainActivity extends Activity {
    private int INK, PAPER, MUTED, ACCENT;

    private Prefs prefs;
    private Look look;
    private LinearLayout col, pageMain, pageLook, pageFeed, previewPosts;
    private Button tabMain, tabLook, tabFeed;
    private int tab;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable rebuildPreview = this::fillPreview;
    private FrameLayout preview;
    private View previewCover;
    private TextView previewText, opacityLabel, appOpacityLabel;
    private ScrollView sv;
    private boolean shadow;
    private TextView status, updateText;
    private final TextView[] limitValue = new TextView[2], watched = new TextView[2];
    private static final String[] APPS = {Prefs.IG, Prefs.FB};
    private Button turnOn;
    private boolean checkedThisOpen, busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        look = new Look(this);
        PAPER = look.appBg();
        INK = Look.ink(PAPER);
        MUTED = Look.muted(PAPER);
        ACCENT = look.accent();
        shadow = look.appOpacity() < 70;   // keep text readable over the wallpaper
        getWindow().setStatusBarColor(look.appBgWithAlpha());
        getWindow().setNavigationBarColor(look.appBgWithAlpha());
        getWindow().getDecorView().setSystemUiVisibility(
                Look.light(PAPER) ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);

        sv = new ScrollView(this);
        sv.setBackgroundColor(look.appBgWithAlpha());
        sv.setFitsSystemWindows(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(40));
        sv.addView(col);
        setContentView(sv);

        TextView h = text("Feed Guard", 28, INK, true);
        col.addView(h);
        col.addView(text("Hides the Instagram and Facebook feeds and stops stories after your daily limit.",
                15, MUTED, false));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(0, dp(12), 0, 0);
        tabMain = tabButton("Settings", v -> showTab(0));
        tabFeed = tabButton("My feed", v -> showTab(1));
        tabLook = tabButton("Appearance", v -> showTab(2));
        tabs.addView(tabMain);
        tabs.addView(tabFeed);
        tabs.addView(tabLook);
        col.addView(tabs);

        LinearLayout outer = col;
        pageMain = new LinearLayout(this);
        pageMain.setOrientation(LinearLayout.VERTICAL);
        pageLook = new LinearLayout(this);
        pageLook.setOrientation(LinearLayout.VERTICAL);
        pageFeed = new LinearLayout(this);
        pageFeed.setOrientation(LinearLayout.VERTICAL);
        outer.addView(pageMain);
        outer.addView(pageFeed);
        outer.addView(pageLook);
        col = pageMain;

        // ---- On / off
        status = text("", 17, INK, true);
        status.setPadding(0, dp(20), 0, dp(4));
        col.addView(status);
        turnOn = button("Turn on in Accessibility settings", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(turnOn);
        col.addView(text("In that list, tap Feed Guard (it may be under \"Downloaded apps\" or "
                + "\"Installed apps\") and switch it on. If the switch is greyed out, tap the button "
                + "below, then the ⋮ menu at the top right, then \"Allow restricted settings\", and try again.",
                13, MUTED, false));
        col.addView(button("Open Feed Guard's App info", v -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        // ---- Master switches
        section("Blocking");
        toggle("Instagram blocking", Prefs.IG_ON);
        toggle("Facebook blocking", Prefs.FB_ON);
        col.addView(text("Off means that app is left completely alone: no covers and no story limit.",
                13, MUTED, false));

        // ---- Stories
        section("Stories");
        for (int i = 0; i < 2; i++) {
            String app = APPS[i];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text(i == 0 ? "Instagram stories" : "Facebook stories", 16, INK, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(small("−", v -> { prefs.setLimit(app, prefs.limit(app) - 1); refresh(); }));
            limitValue[i] = text("", 20, INK, true);
            limitValue[i].setGravity(Gravity.CENTER);
            row.addView(limitValue[i], new LinearLayout.LayoutParams(dp(52), -2));
            row.addView(small("+", v -> { prefs.setLimit(app, prefs.limit(app) + 1); refresh(); }));
            col.addView(row);
            watched[i] = text("", 14, MUTED, false);
            col.addView(watched[i]);
        }

        LinearLayout rr = new LinearLayout(this);
        rr.setGravity(Gravity.CENTER_VERTICAL);
        rr.addView(text("Reset every", 16, INK, false), new LinearLayout.LayoutParams(0, -2, 1));
        int rm = prefs.resetMinutes();
        EditText hrs = number(rm / 60), mins = number(rm % 60);
        rr.addView(hrs, new LinearLayout.LayoutParams(dp(56), -2));
        rr.addView(text(" h  ", 15, INK, false));
        rr.addView(mins, new LinearLayout.LayoutParams(dp(56), -2));
        rr.addView(text(" min", 15, INK, false));
        col.addView(rr);
        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(Editable e) {
                prefs.setResetMinutes(parse(hrs) * 60 + parse(mins));
                refresh();
            }
        };
        hrs.addTextChangedListener(tw);
        mins.addTextChangedListener(tw);
        col.addView(text("Applies to both apps. Leave both at 0 to reset once a day at midnight. Intervals count from midnight, "
                + "so 1 h resets on the hour.", 13, MUTED, false));
        col.addView(text("A story here means one person's or page's story, however many slides it has. "
                + "Ads don't count. Rewatching someone you already saw this period doesn't count again.",
                13, MUTED, false));

        // ---- What to hide
        section("Instagram");
        toggle("Home feed (the stories row stays visible)", Prefs.IG_HOME);
        toggle("Reels", Prefs.IG_REELS);
        toggle("Explore (search still works)", Prefs.IG_EXPLORE);
        toggle("Let a reel sent to me in messages play", Prefs.IG_DM_REELS);
        section("Facebook");
        toggle("Home feed (the stories row stays visible)", Prefs.FB_HOME);
        toggle("Video / Reels tab", Prefs.FB_VIDEO);

        // ---- Screen report
        section("If something isn't hidden right");
        col.addView(text("Instagram and Facebook change their screens often. Open the screen that's wrong, "
                + "come back here, copy its report and send it to Claude to fix the rules. The report "
                + "includes names and text that were on that screen.", 13, MUTED, false));
        col.addView(button("Copy last Instagram screen report", v -> copyReport(GuardService.lastIg,
                GuardService.lastIgVerdict, "Instagram")));
        col.addView(button("Copy last Facebook screen report", v -> copyReport(GuardService.lastFb,
                GuardService.lastFbVerdict, "Facebook")));

        // ---- Updates
        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")", 13, MUTED, false));
        Button upd = button("Check for update", v -> check(true));
        updateText = upd;
        col.addView(upd);

        col = pageLook;
        buildLook();
        col = pageFeed;
        buildFeed();
        col = outer;
        showTab(b != null ? b.getInt("tab") : 0);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    private void showTab(int t) {
        tab = t;
        pageMain.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        pageFeed.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        pageLook.setVisibility(t == 2 ? View.VISIBLE : View.GONE);
        styleTab(tabMain, t == 0);
        styleTab(tabFeed, t == 1);
        styleTab(tabLook, t == 2);
    }

    // ---- My feed tab

    private void buildFeed() {
        android.content.SharedPreferences sp = getSharedPreferences("guard", MODE_PRIVATE);

        section("Cover message");
        col.addView(text("Shown at the top of the cover. Leave it blank for a different built-in "
                + "motivational line each time. Several lines take turns.", 13, MUTED, false));
        col.addView(field("cover_msg", "e.g. Go call one new lead.\nYour family is the real feed.", 3));

        section("Motivational feed");
        feedSwitch("Show a feed of motivational posts on the cover", "faux_feed");
        col.addView(text("Scroll it like Instagram. If it's off, the cover shows just your message.",
                13, MUTED, false));

        section("Themes and ideas");
        col.addView(text("What you want to focus on, separated by commas or new lines. Feed Guard writes "
                + "posts about each one and picks a picture that fits.", 13, MUTED, false));
        col.addView(field("themes", "e.g. real estate, family, health, learning Chinese", 3));

        section("Your own posts");
        col.addView(text("One post per line. Each goes over a picture that matches its words "
                + "(money and work: city; health: mountains; family: sunrise; learning: night sky…).",
                13, MUTED, false));
        col.addView(field("own_posts", "e.g. Every deal starts with one call.", 5));
        feedSwitch("Also include built-in motivational posts", "builtin_posts");

        section("AI posts and pictures");
        feedSwitch("Use AI-written posts with AI pictures", "ai_on");
        feedSwitch("Make a fresh batch every day", "ai_daily");
        LinearLayout cnt = new LinearLayout(this);
        cnt.setGravity(Gravity.CENTER_VERTICAL);
        cnt.addView(text("Posts per batch", 16, INK, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView cv = text(String.valueOf(sp.getInt("ai_count", 10)), 20, INK, true);
        cv.setGravity(Gravity.CENTER);
        cnt.addView(small("−", v -> {
            int n = Math.max(3, sp.getInt("ai_count", 10) - 1);
            sp.edit().putInt("ai_count", n).apply();
            cv.setText(String.valueOf(n));
        }));
        cnt.addView(cv, new LinearLayout.LayoutParams(dp(52), -2));
        cnt.addView(small("+", v -> {
            int n = Math.min(30, sp.getInt("ai_count", 10) + 1);
            sp.edit().putInt("ai_count", n).apply();
            cv.setText(String.valueOf(n));
        }));
        col.addView(cnt);
        aiStatus = text("", 14, MUTED, false);
        col.addView(button("Make AI posts now", v -> { AiGen.start(this); pollAi(); }));
        col.addView(aiStatus);
        col.addView(text("Free AI from Pollinations.ai writes the posts and paints the pictures: your themes "
                + "and your own lines are sent to it. It allows one picture about every 45 seconds, so 10 posts "
                + "take around 8 minutes. They keep coming while the guard is on, even with this app closed. "
                + "Free pictures carry a small Pollinations logo.", 13, MUTED, false));
        col.addView(text("Optional: paste a Claude API key (from console.anthropic.com) for better-written "
                + "posts. That's billed to your Anthropic account, a fraction of a cent per batch. The key "
                + "stays on this phone; pictures still come from Pollinations.", 13, MUTED, false));
        EditText key = field("claude_key", "Claude API key (optional)", 1);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        col.addView(key);
        pollAi();

        section("Preview");
        col.addView(button("Shuffle", v -> {
            sp.edit().putInt("shuffle", sp.getInt("shuffle", 0) + 1).apply();
            fillPreview();
        }));
        previewPosts = new LinearLayout(this);
        previewPosts.setOrientation(LinearLayout.VERTICAL);
        col.addView(previewPosts);
        fillPreview();
    }

    private TextView aiStatus;
    private final Runnable aiTick = this::pollAi;

    /** Shows the AI batch's progress, and refreshes the preview as posts arrive. */
    private void pollAi() {
        if (aiStatus == null) return;
        String st = AiGen.status;
        if (st.isEmpty()) {
            long last = getSharedPreferences("guard", MODE_PRIVATE).getLong("ai_last", 0);
            st = last == 0 ? "No AI posts yet." : "Last batch: " + android.text.format.DateUtils
                    .getRelativeTimeSpanString(last, System.currentTimeMillis(), 60000);
        }
        boolean changed = !st.equals(aiStatus.getText().toString());
        aiStatus.setText(st);
        if (changed && previewPosts != null) fillPreview();
        ui.removeCallbacks(aiTick);
        if (AiGen.running) ui.postDelayed(aiTick, 3000);
    }

    private void fillPreview() {
        previewPosts.removeAllViews();
        java.util.List<Feed.Post> posts = Feed.build(this);
        for (int i = 0; i < Math.min(3, posts.size()); i++) {
            PostView pv = new PostView(this);
            pv.bind(posts.get(i), look.cover(), i == 1);   // middle one in the Facebook look
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(10), 0, 0);
            previewPosts.addView(pv, lp);
        }
    }

    private EditText field(String key, String hint, int lines) {
        android.content.SharedPreferences sp = getSharedPreferences("guard", MODE_PRIVATE);
        EditText e = new EditText(this);
        e.setText(sp.getString(key, ""));
        e.setHint(hint.replace("\\n", "\n"));
        e.setHintTextColor(MUTED);
        e.setTextColor(INK);
        e.setMinLines(lines);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(Editable ed) {
                sp.edit().putString(key, ed.toString()).apply();
                ui.removeCallbacks(rebuildPreview);
                ui.postDelayed(rebuildPreview, 700);
            }
        });
        return e;
    }

    private void feedSwitch(String label, String key) {
        android.content.SharedPreferences sp = getSharedPreferences("guard", MODE_PRIVATE);
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        s.setTextColor(INK);
        s.setChecked(sp.getBoolean(key, true));
        s.setPadding(0, dp(10), 0, dp(10));
        if (shadow) s.setShadowLayer(dp(3), 0, dp(1), Look.light(INK) ? 0xDD000000 : 0xDDFFFFFF);
        s.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(key, on).apply();
            ui.removeCallbacks(rebuildPreview);
            ui.postDelayed(rebuildPreview, 100);
        });
        col.addView(s);
    }

    // ---- Appearance tab

    private void buildLook() {
        section("Cover preview");
        preview = new FrameLayout(this);
        LinearLayout fake = new LinearLayout(this);   // stand-in for a feed under the cover
        fake.setOrientation(LinearLayout.VERTICAL);
        fake.setBackgroundColor(0xFFFFFFFF);
        int[] stripes = {0xFFFFB4A2, 0xFFB5E2FA, 0xFFFFE08A, 0xFFB9E4C9};
        for (int c : stripes) {
            View v = new View(this);
            v.setBackgroundColor(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(38));
            lp.setMargins(dp(12), dp(8), dp(12), 0);
            fake.addView(v, lp);
        }
        preview.addView(fake, new FrameLayout.LayoutParams(-1, dp(190)));
        previewCover = new View(this);
        preview.addView(previewCover, new FrameLayout.LayoutParams(-1, dp(190)));
        previewText = text("Feed hidden", 18, INK, true);
        previewText.setGravity(Gravity.CENTER);
        preview.addView(previewText, new FrameLayout.LayoutParams(-1, dp(190)));
        GradientDrawable clip = new GradientDrawable();
        clip.setCornerRadius(dp(14));
        preview.setBackground(clip);
        preview.setClipToOutline(true);
        col.addView(preview);

        section("Cover color");
        col.addView(swatches(Look.COVER, look.cover(), c -> { look.set("cover", c); updatePreview(); }));
        col.addView(hueSlider("cover_hue", c -> { look.set("cover", c); updatePreview(); }, false));

        section("Cover see-through");
        opacityLabel = text("", 15, INK, false);
        col.addView(opacityLabel);
        SeekBar sb = new SeekBar(this);
        sb.setMax(20);                                  // steps of 5%
        sb.setProgress(look.coverOpacity() / 5);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                look.set("cover_opacity", v * 5);
                updatePreview();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        col.addView(sb);
        col.addView(text("Lower means you can see more of the feed through it. At 0% the cover is invisible "
                + "but still stops taps and scrolling on the feed.", 13, MUTED, false));

        Switch words = new Switch(this);
        words.setText("Show the message and buttons on the cover");
        words.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        words.setTextColor(INK);
        words.setChecked(look.coverText());
        words.setPadding(0, dp(10), 0, dp(10));
        words.setOnCheckedChangeListener((v, on) -> { look.setCoverText(on); updatePreview(); });
        col.addView(words);

        section("App background");
        col.addView(swatches(Look.APP_BG, look.appBg(), c -> { look.set("app_bg", c); recreate(); }));
        col.addView(hueSlider("app_hue", c -> look.set("app_bg", c), true));

        section("App see-through");
        appOpacityLabel = text("", 15, INK, false);
        col.addView(appOpacityLabel);
        SeekBar ab = new SeekBar(this);
        ab.setMax(20);
        ab.setProgress(look.appOpacity() / 5);
        ab.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                look.set("app_opacity", v * 5);
                sv.setBackgroundColor(look.appBgWithAlpha());
                getWindow().setStatusBarColor(look.appBgWithAlpha());
                getWindow().setNavigationBarColor(look.appBgWithAlpha());
                labelAppOpacity();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { recreate(); }
        });
        col.addView(ab);
        labelAppOpacity();
        col.addView(text("Lower lets your wallpaper show through this screen.", 13, MUTED, false));

        section("App accent");
        col.addView(swatches(Look.ACCENT, look.accent(), c -> { look.set("accent", c); recreate(); }));
        col.addView(hueSlider("accent_hue", c -> look.set("accent", c), true));

        col.addView(button("Reset to default colors", v -> {
            look.set("app_bg", Look.APP_BG[0]);
            look.set("accent", Look.ACCENT[0]);
            look.set("cover", Look.COVER[0]);
            look.set("cover_opacity", 100);
            look.set("app_opacity", 100);
            look.setCoverText(true);
            recreate();
        }));
        updatePreview();
    }

    private void updatePreview() {
        int c = look.cover();
        previewCover.setBackgroundColor(look.coverWithAlpha());
        previewText.setTextColor(Look.ink(c));
        previewText.setVisibility(look.coverText() ? View.VISIBLE : View.GONE);
        int o = look.coverOpacity();
        opacityLabel.setText(o == 100 ? "Solid" : o == 0 ? "Invisible (0%)" : o + "% solid");
    }

    interface Pick { void pick(int color); }

    /** A row of round color buttons; the current one has a ring. */
    private LinearLayout swatches(int[] colors, int current, Pick pick) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(4), 0, dp(4));
        View[] dots = new View[colors.length];
        for (int i = 0; i < colors.length; i++) {
            int c = colors[i];
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            d.setLayoutParams(lp);
            dots[i] = d;
            d.setOnClickListener(v -> {
                for (int j = 0; j < dots.length; j++) ring(dots[j], colors[j], colors[j] == c);
                pick.pick(c);
            });
            ring(d, c, c == current);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < dots.length; i++) {
            if (i % 8 == 0) {
                row = new LinearLayout(this);
                row.setPadding(0, dp(4), 0, dp(4));
                box.addView(row);
            }
            row.addView(dots[i]);
        }
        return box;
    }

    private void labelAppOpacity() {
        int o = look.appOpacity();
        appOpacityLabel.setText(o == 100 ? "Solid" : o == 0 ? "Fully see-through (0%)" : o + "% solid");
    }

    /** A rainbow slider for any color outside the swatches. */
    private View hueSlider(String key, Pick pick, boolean recreateWhenDone) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("Custom color", 13, MUTED, false));
        SeekBar sb = new SeekBar(this);
        sb.setMax(360);
        sb.setProgress(look.hue(key));
        int[] rainbow = new int[7];
        for (int i = 0; i < 7; i++) rainbow[i] = Look.fromHue(i * 60);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, rainbow);
        g.setCornerRadius(dp(8));
        sb.setProgressDrawable(g);
        sb.setMinimumHeight(dp(16));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                look.set(key, v);
                pick.pick(Look.fromHue(v));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                if (recreateWhenDone) recreate();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        box.addView(sb, lp);
        return box;
    }

    private void ring(View d, int c, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(c);
        g.setStroke(dp(on ? 3 : 1), on ? ACCENT : (Look.light(PAPER) ? 0x33000000 : 0x55FFFFFF));
        d.setBackground(g);
    }

    private Button tabButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void styleTab(Button b, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(21));
        g.setColor(on ? ACCENT : 0x00000000);
        g.setStroke(dp(1), on ? ACCENT : MUTED);
        b.setBackground(g);
        b.setTextColor(on ? Look.ink(ACCENT) : INK);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        pollAi();
        if (!checkedThisOpen) { checkedThisOpen = true; check(false); }
    }

    private void refresh() {
        boolean on = serviceEnabled();
        status.setText(on ? "● Guard is on" : "● Guard is off");
        status.setTextColor(on ? (Look.light(PAPER) ? 0xFF2E7D4F : 0xFF7BD389) : ACCENT);
        turnOn.setText(on ? "Accessibility settings" : "Turn on in Accessibility settings");
        for (int i = 0; i < 2; i++) {
            String app = APPS[i];
            limitValue[i].setText(String.valueOf(prefs.limit(app)));
            watched[i].setText("Watched: " + prefs.watchedToday(app) + " · left: " + prefs.leftToday(app)
                    + " · resets at " + prefs.nextResetText());
        }
    }

    private boolean serviceEnabled() {
        String list = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName me = new ComponentName(this, GuardService.class);
        TextUtils.SimpleStringSplitter sp = new TextUtils.SimpleStringSplitter(':');
        sp.setString(list);
        for (String s : sp) {
            ComponentName c = ComponentName.unflattenFromString(s);
            if (me.equals(c)) return true;
        }
        return false;
    }

    private void copyReport(Snap s, String verdict, String app) {
        if (s == null) {
            Toast.makeText(this, "Nothing yet: open " + app + " with the guard on first", Toast.LENGTH_LONG).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Feed Guard report", s.report(verdict)));
        Toast.makeText(this, app + " report copied", Toast.LENGTH_SHORT).show();
    }

    // ---- updates (same flow as Stay Payout)

    private void check(boolean userAsked) {
        if (busy) return;
        if (userAsked) updateText.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                if (latest > mine) {
                    updateText.setText("Update available · install now");
                    updateText.setOnClickListener(v -> install());
                } else if (userAsked) {
                    updateText.setText(latest < 0 ? "Couldn't reach GitHub · try again"
                            : "You're up to date · check again");
                }
            });
        }).start();
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Feed Guard to install updates, then tap again");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> updateText.setText(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; updateText.setText("Download failed · tap to try again"); });
            }
        }).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            updateText.setText("Install didn't finish · tap to try again");
        }
    }

    // ---- small view helpers

    private void section(String title) {
        TextView t = text(title, 13, ACCENT, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(6));
        col.addView(t);
    }

    private void toggle(String label, String key) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        s.setTextColor(INK);
        s.setChecked(prefs.on(key));
        s.setPadding(0, dp(10), 0, dp(10));
        if (shadow) s.setShadowLayer(dp(3), 0, dp(1), Look.light(INK) ? 0xDD000000 : 0xDDFFFFFF);
        s.setOnCheckedChangeListener((v, on) -> prefs.set(key, on));
        col.addView(s);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        if (shadow) t.setShadowLayer(dp(3), 0, dp(1), Look.light(INK) ? 0xDD000000 : 0xDDFFFFFF);
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(PAPER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(INK);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.setMargins(0, dp(8), 0, dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private Button small(String label, View.OnClickListener l) {
        Button b = button(label, l);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return b;
    }

    private EditText number(int v) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(v));
        e.setTextColor(INK);
        e.setGravity(Gravity.CENTER);
        e.setSelectAllOnFocus(true);
        return e;
    }

    private static int parse(EditText e) {
        try { return Integer.parseInt(e.getText().toString().trim()); }
        catch (NumberFormatException x) { return 0; }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
