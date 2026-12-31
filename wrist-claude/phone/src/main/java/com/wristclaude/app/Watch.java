package com.wristclaude.app;

import android.content.Context;

import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

/** Sends settings to the watch app and keeps its latest report. */
final class Watch {
    static final String HAIKU = "claude-haiku-5-5", SONNET = "claude-sonnet-5-6", OPUS = "claude-opus-5-6";
    static final java.util.Set<Runnable> listeners = new java.util.concurrent.CopyOnWriteArraySet<>();

    interface Said { void say(boolean ok); }

    private Watch() {}

    /** Sent through Google's own watch connection; it arrives later by itself if the watch is away. */
    static void send(Context c, Said then) {
        Look l = new Look(c);
        try {
            PutDataMapRequest r = PutDataMapRequest.create("/settings");
            DataMap m = r.getDataMap();
            m.putString("claude_key", l.str("claude_key"));
            m.putString("groq_key", l.str("groq_key"));
            m.putString("model", l.str("model", HAIKU));
            m.putString("about", l.str("about"));
            m.putString("words", l.str("words"));
            m.putBoolean("search", l.flag("search", true));
            m.putBoolean("speak", l.flag("speak", true));
            m.putInt("follow", l.num("follow", 6));
            m.putInt("rate", l.num("rate", 45));
            m.putInt("sens", l.num("sens", 50));
            m.putInt("wake_hours", l.num("wake_hours", 3));
            m.putInt("accent", l.accent());
            m.putInt("watch_bg", l.watchBg());
            m.putInt("watch_opacity", l.watchOpacity());
            m.putInt("fx_glow", l.num("fx_glow", 60));
            m.putInt("fx_motion", l.num("fx_motion", 60));
            m.putInt("fx_size", l.num("fx_size", 50));
            m.putInt("fx_text", l.num("fx_text", 40));
            m.putInt("fx_buzz", l.num("fx_buzz", 60));
            m.putBoolean("wake", l.flag("wake_want", false));
            m.putLong("wake_at", l.time("wake_at"));
            m.putLong("sent", System.currentTimeMillis());
            Wearable.getDataClient(c.getApplicationContext()).putDataItem(r.asPutDataRequest().setUrgent())
                    .addOnCompleteListener(t -> { if (then != null) then.say(t.isSuccessful()); });
        } catch (RuntimeException e) {
            if (then != null) then.say(false);
        }
    }

    static void setWake(Context c, boolean on) {
        Look l = new Look(c);
        l.set("wake_want", on);
        l.set("wake_at", System.currentTimeMillis());
        send(c, null);
        changed(c);
    }

    /** What was asked for, until the watch has answered; then what the watch says. */
    static boolean wake(Context c) {
        Look l = new Look(c);
        return !waiting(c) ? l.flag("w_wake", false) : l.flag("wake_want", false);
    }

    static boolean waiting(Context c) {
        Look l = new Look(c);
        return l.time("w_wake_at") < l.time("wake_at");
    }

    static void took(Context c, DataMap m) {
        Look l = new Look(c);
        l.set("w_build", m.getInt("build"));
        l.set("w_wake", m.getBoolean("wake"));
        l.set("w_mic", m.getBoolean("mic"));
        l.set("w_key", m.getBoolean("key"));
        l.set("w_problem", m.getString("problem", ""));
        l.set("w_q", m.getString("last_q", ""));
        l.set("w_a", m.getString("last_a", ""));
        l.set("w_until", m.getLong("wake_until"));
        l.set("w_wake_at", m.getLong("wake_at"));
        l.set("w_at", m.getLong("at"));
        changed(c);
    }

    private static void changed(Context c) {
        WakeWidget.redraw(c);
        for (Runnable r : listeners) r.run();
    }

    /** Asks the watch app for a fresh report; says whether a watch is in reach. */
    static void hello(Context c, Said then) {
        try {
            Wearable.getNodeClient(c).getConnectedNodes().addOnCompleteListener(t -> {
                boolean any = t.isSuccessful() && !t.getResult().isEmpty();
                if (any) for (Node n : t.getResult()) Wearable.getMessageClient(c).sendMessage(n.getId(), "/hello", null);
                then.say(any);
            });
        } catch (RuntimeException e) { then.say(false); }
    }
}
