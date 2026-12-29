package com.chinesereader.wear;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.wear.tiles.TileService;

import java.util.List;

/** Home: the current word (turn the bezel for the next one) and buttons to look up, talk and set up. */
public class MainActivity extends Base {
    private TextView count, big, py, en;
    private LinearLayout card;
    private float spin;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH)) { phoneWarning(); return; }
        build();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
        }
        Reminders.schedule(this);
        boolean launched = b == null && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && !getIntent().getBooleanExtra("fromReminder", false);
        if (launched && st.listenOnOpen()) ui.postDelayed(() -> listen("en"), 350);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        render();
    }

    /** The watch app was installed on a phone by mistake: point to the phone version. */
    private void phoneWarning() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        int pad = Ui.dp(this, 28);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(0xFF000000);
        col.addView(Ui.text(this, "This is the watch version", 22, Ui.INK, true));
        col.addView(Ui.text(this, "It belongs on your Galaxy Watch. Install the phone version here instead; "
                + "it replaces this one and keeps your settings.", 15, Ui.MUT, false), Ui.wrap(this, 10));
        Button get = Ui.button(this, "Get the phone version", st.accent(), 16);
        get.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Updater.BASE + "ChineseReader.apk"))); }
            catch (Exception ignored) { }
        });
        col.addView(get, Ui.wrap(this, 18));
        setContentView(col);
    }

    private void build() {
        int pad = Ui.dp(this, 22);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(pad, Ui.dp(this, 18), pad, Ui.dp(this, 14));

        count = Ui.text(this, "", 12, Ui.MUT, false);
        col.addView(count);

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8));
        big = Ui.text(this, "", 44, st.accent(), true);
        py = Ui.text(this, "", 17, Ui.INK, true);
        en = Ui.text(this, "", 13, Ui.MUT, false);
        en.setMaxLines(2);
        en.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(big);
        card.addView(py);
        card.addView(en);
        card.setOnClickListener(v -> {
            Store.Word w = st.current();
            if (w != null && !Voice.say(this, w.w)) toast("No Chinese voice on the watch. See Settings → Test voice.");
        });
        card.setOnLongClickListener(v -> {
            Store.Word w = st.current();
            if (w == null) return true;
            st.setKnown(w.w, true);
            toast("Marked " + w.w + " as known");
            render();
            refreshTile();
            return true;
        });
        col.addView(card, Ui.wrap(this, 2));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(round("🎤", v -> listen("en")));
        row.addView(round("中", v -> listen("zh")));
        row.addView(round("💬", v -> startActivity(new Intent(this, ChatActivity.class))));
        row.addView(round("⚙", v -> startActivity(new Intent(this, SettingsActivity.class))));
        col.addView(row, Ui.wrap(this, 8));

        root.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.setOnGenericMotionListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
                spin += -ev.getAxisValue(MotionEvent.AXIS_SCROLL);
                if (Math.abs(spin) >= 1f) {
                    st.step(spin > 0 ? 1 : -1);
                    spin = 0;
                    render();
                    refreshTile();
                }
                return true;
            }
            return false;
        });
        setContentView(root);
        root.post(root::requestFocus);
    }

    private Button round(String label, android.view.View.OnClickListener l) {
        Button b = Ui.button(this, label, st.accent(), 18);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        int s = Ui.dp(this, 44);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 3);
        b.setLayoutParams(lp);
        return b;
    }

    private void render() {
        card.setBackground(Ui.round(Ui.withAlpha(Ui.CARD, st.cardOpacity()), 20, this));
        big.setTextColor(st.accent());
        List<Store.Word> l = st.learning();
        Store.Word w = st.current();
        if (w == null) {
            count.setText("");
            big.setTextSize(Ui.size(st, 30));
            big.setText("读读");
            py.setText("");
            en.setText("No words yet. Send them from the phone app, or tap 🎤 to look one up and save it.");
            en.setMaxLines(4);
            return;
        }
        count.setText((Math.floorMod(st.idx(), l.size()) + 1) + " / " + l.size() + "  ·  turn the bezel");
        big.setTextSize(Ui.size(st, w.w.length() > 3 ? 30 : 44));
        big.setText(w.w);
        py.setTextSize(Ui.size(st, 17));
        py.setText(Ui.pinyin(w.p));
        en.setTextSize(Ui.size(st, 13));
        en.setMaxLines(2);
        en.setText(w.e);
    }

    private void refreshTile() {
        try { TileService.getUpdater(this).requestUpdate(WordTile.class); } catch (Exception ignored) { }
    }

    @Override
    void onHeard(String text, String lang) {
        if (text == null || text.trim().isEmpty()) return;
        startActivity(new Intent(this, LookupActivity.class).putExtra("q", text).putExtra("lang", lang));
    }

    @Override
    void onNoVoiceInput() {
        startActivity(new Intent(this, LookupActivity.class).putExtra("type", true));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
