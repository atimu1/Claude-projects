package com.tuesdaysaver.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** This week's pictures, in order. Opens at the last snag. */
public class ShotsActivity extends Activity {
    private static final int SHARE = 12;
    private List<File> files;
    private int snag;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Look look = new Look(this);
        int bg = look.appBg() | 0xFF000000, ink = Look.ink(bg);
        files = Shots.list(this);
        snag = files.size() - 1;
        for (int i = 0; i < files.size(); i++) if (Shots.snag(files.get(i))) snag = i;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(bg);
        col.setFitsSystemWindows(true);
        TextView t = new TextView(this);
        t.setText(files.isEmpty() ? "No screenshots yet. They're taken during a run." : files.size() + " screenshots from this week. Problems are marked SNAG.\nThey can show your Shell code, so share them with care.");
        t.setTextColor(ink);
        t.setTextSize(15);
        t.setPadding(dp(18), dp(18), dp(18), dp(8));
        col.addView(t);
        if (!files.isEmpty()) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(dp(12), 0, dp(12), dp(8));
            row.addView(button("Share the " + Math.min(SHARE, snag + 1) + " up to the snag", ink, v -> share()), new LinearLayout.LayoutParams(0, dp(50), 2));
            row.addView(button("Delete all", ink, v -> { Shots.clear(this); finish(); }), new LinearLayout.LayoutParams(0, dp(50), 1));
            col.addView(row);
        }
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return files.size(); }
            @Override public Object getItem(int i) { return files.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup up) {
                LinearLayout r = (LinearLayout) old;
                if (r == null) {
                    r = new LinearLayout(ShotsActivity.this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setPadding(dp(18), dp(6), dp(18), dp(6));
                    r.addView(new ImageView(ShotsActivity.this), new LinearLayout.LayoutParams(dp(90), dp(180)));
                    TextView x = new TextView(ShotsActivity.this);
                    x.setTextSize(15);
                    x.setPadding(dp(14), 0, 0, 0);
                    r.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
                }
                File f = files.get(i);
                ((ImageView) r.getChildAt(0)).setImageBitmap(read(f, 4));
                TextView x = (TextView) r.getChildAt(1);
                x.setText(Shots.caption(f));
                x.setTextColor(Shots.snag(f) ? 0xFFFF7B72 : ink);
                return r;
            }
        });
        list.setOnItemClickListener((p, v, i, id) -> big(files.get(i)));
        col.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(col);
        if (!files.isEmpty()) list.setSelection(Math.max(0, snag - 1));
    }

    private static Bitmap read(File f, int less) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = less;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private void big(File f) {
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ImageView v = new ImageView(this);
        v.setImageBitmap(read(f, 1));
        v.setContentDescription(Shots.caption(f));
        v.setOnClickListener(x -> d.dismiss());
        d.setContentView(v);
        d.show();
    }

    private void share() {
        ArrayList<Uri> l = new ArrayList<>();
        for (int i = Math.max(0, snag - SHARE + 1); i <= snag; i++) l.add(ShotFiles.uri(files.get(i)));
        Intent s = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, l)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData c = ClipData.newRawUri("", l.get(0));
        for (int i = 1; i < l.size(); i++) c.addItem(new ClipData.Item(l.get(i)));
        s.setClipData(c);
        startActivity(Intent.createChooser(s, "Share screenshots"));
    }

    private Button button(String s, int ink, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Look.alpha(ink, 0.15f)));
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
