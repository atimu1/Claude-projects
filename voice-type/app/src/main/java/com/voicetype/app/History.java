package com.voicetype.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Everything you've dictated, kept on the phone only. */
final class History extends SQLiteOpenHelper {
    static final class Entry {
        final long id, time;
        final String text, app;
        Entry(long id, long time, String text, String app) {
            this.id = id; this.time = time; this.text = text; this.app = app;
        }
    }

    History(Context c) {
        super(c.getApplicationContext(), "history.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE said (id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "time INTEGER NOT NULL, text TEXT NOT NULL, app TEXT)");
        db.execSQL("CREATE INDEX said_time ON said(time)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    void add(String text, String app) {
        ContentValues v = new ContentValues();
        v.put("time", System.currentTimeMillis());
        v.put("text", text);
        v.put("app", app);
        getWritableDatabase().insert("said", null, v);
    }

    /** Newest first. Every word in the query must appear (in the text or the app name). */
    List<Entry> search(String query, int limit) {
        StringBuilder where = new StringBuilder();
        List<String> args = new ArrayList<>();
        if (query != null) {
            for (String w : query.trim().split("\\s+")) {
                if (w.isEmpty()) continue;
                if (where.length() > 0) where.append(" AND ");
                where.append("(text LIKE ? ESCAPE '\\' OR app LIKE ? ESCAPE '\\')");
                String like = "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                args.add(like);
                args.add(like);
            }
        }
        List<Entry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("said", new String[]{"id", "time", "text", "app"},
                where.length() == 0 ? null : where.toString(), args.toArray(new String[0]),
                null, null, "time DESC", String.valueOf(limit))) {
            while (c.moveToNext()) {
                out.add(new Entry(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3)));
            }
        }
        return out;
    }

    int count() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM said", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    void delete(long id) {
        getWritableDatabase().delete("said", "id = ?", new String[]{String.valueOf(id)});
    }

    void clear() {
        getWritableDatabase().delete("said", null, null);
    }
}
