package com.edgegestures.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One floating button on the screen (Screen Buttons tab). */
final class ScreenBtn {
    static final String KEY = "sbtns";

    static final int BOTTOM = 0, LEFT = 1, RIGHT = 2, TOP = 3;
    static final String[] EDGES = {"Bottom", "Left", "Right", "Top"};
    static final String[] SHAPES = {"C curve", "Bell curve", "Pill", "Orb", "Drop", "Slim bar", "Rounded square", "Diamond"};
    static final String[] COLOR_SRC = {"My colors", "Match screen", "Match keyboard", "Glass", "Color cycle"};
    static final int CYCLE = 4;
    static final String[] SCHEMES = {"Dark", "Bright", "Glossy"};
    static final String[] IDLE = {"None", "Breathe", "Glow", "Color shift", "Shimmer", "Float", "Rainbow", "Heartbeat"};
    static final String[] PRESS = {"None", "Pop", "Ripple", "Flash", "Spin", "Squish", "Burst"};

    String id = "b" + System.currentTimeMillis();
    String name = "Button";
    boolean on = true;
    String tap = "", hold = "", dbl = "";
    int edge = BOTTOM;
    int pos = 50;          // % along the edge
    int lift = 0;          // dp away from the edge
    int len = 96, depth = 50;            // dp: along the edge, sticking out
    int touchLen = 96, touchDepth = 50;  // dp: the area that catches your finger
    int shape = 0;
    String symbol = "⚡";
    int symSize = 100;     // %
    int colorSrc = CYCLE;  // a glowing gradient slowly going through every color
    int scheme = 0;        // Dark, Bright, Glossy
    int c1 = 0xFF7C4DFF, c2 = 0xFF00E5FF, symColor = 0xFFFFFFFF;
    int opacity = 90, symOpacity = 100;
    int idle = 1, idleSpeed = 5, press = 1;
    static final String[] KB = {"Stay over the keyboard", "Move above the keyboard", "Hide while typing"};
    int kb = 0;            // what it does while the keyboard is open
    boolean rim = true, showArea = false, lockPos = false;
    /** Turns bright yellow while the flashlight is on (from anywhere). */
    boolean flashY = false;

    JSONObject json() throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", id); o.put("name", name); o.put("on", on);
        o.put("tap", tap); o.put("hold", hold); o.put("dbl", dbl);
        o.put("edge", edge); o.put("pos", pos); o.put("lift", lift);
        o.put("len", len); o.put("depth", depth); o.put("tlen", touchLen); o.put("tdepth", touchDepth);
        o.put("shape", shape); o.put("sym", symbol); o.put("symSize", symSize);
        o.put("src", colorSrc); o.put("srcv", 2); o.put("scheme", scheme); o.put("c1", c1); o.put("c2", c2); o.put("symColor", symColor);
        o.put("op", opacity); o.put("symOp", symOpacity);
        o.put("idle", idle); o.put("idleSp", idleSpeed); o.put("press", press);
        o.put("kb2", kb); o.put("showArea", showArea); o.put("flashY", flashY); o.put("lockPos", lockPos); o.put("rim", rim);
        return o;
    }

    static ScreenBtn from(JSONObject o) {
        ScreenBtn b = new ScreenBtn();
        b.id = o.optString("id", b.id); b.name = o.optString("name", b.name); b.on = o.optBoolean("on", true);
        b.tap = o.optString("tap", ""); b.hold = o.optString("hold", ""); b.dbl = o.optString("dbl", "");
        b.edge = o.optInt("edge", BOTTOM); b.pos = o.optInt("pos", 50); b.lift = o.optInt("lift", 0);
        b.len = o.optInt("len", 96); b.depth = o.optInt("depth", 50);
        b.touchLen = o.optInt("tlen", b.len); b.touchDepth = o.optInt("tdepth", b.depth);
        b.shape = o.optInt("shape", 0); b.symbol = o.optString("sym", "⚡"); b.symSize = o.optInt("symSize", 100);
        b.colorSrc = o.optInt("src", CYCLE);
        // screen matching is now opt-in (it costs battery): buttons that used it move to the color cycle once
        if (!o.has("srcv") && (b.colorSrc == 1 || b.colorSrc == 2)) b.colorSrc = CYCLE;
        b.scheme = o.optInt("scheme", 0); b.c1 = o.optInt("c1", b.c1); b.c2 = o.optInt("c2", b.c2);
        b.symColor = o.optInt("symColor", b.symColor);
        b.opacity = o.optInt("op", 90); b.symOpacity = o.optInt("symOp", 100);
        b.idle = o.optInt("idle", 1); b.idleSpeed = o.optInt("idleSp", 5); b.press = o.optInt("press", 1);
        b.kb = o.optInt("kb2", 0); b.showArea = o.optBoolean("showArea", false);
        b.flashY = o.optBoolean("flashY", "flash".equals(b.tap) || "flash".equals(b.hold) || "flash".equals(b.dbl)); b.lockPos = o.optBoolean("lockPos", false); b.rim = o.optBoolean("rim", true);
        return b;
    }

    static List<ScreenBtn> load(SharedPreferences p) {
        List<ScreenBtn> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static void save(SharedPreferences p, List<ScreenBtn> list) {
        try {
            JSONArray a = new JSONArray();
            for (ScreenBtn b : list) a.put(b.json());
            p.edit().putString(KEY, a.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** A new button: like the voice bubble, lying at the bottom. */
    static ScreenBtn fresh(int n) {
        ScreenBtn b = new ScreenBtn();
        b.name = "Button " + n;
        b.pos = n % 2 == 1 ? 50 : 25 + (n * 17) % 50;
        return b;
    }

    // ---- the symbol list

    static final String[][] SYMBOLS = {
            {"Phone & tools", "⚡", "🔦", "☎", "✆", "📱", "📞", "📷", "🎤", "🎙", "🔊", "🔉", "🔇", "🔔", "🔕", "🔋",
                    "🪫", "📶", "💡", "🔒", "🔓", "🔑", "⚙", "🛠", "🔧", "✂", "📋", "🗑", "📎", "🖊", "✏", "🔍",
                    "⏰", "⏱", "⏲", "⌚", "⌛", "📡", "🛰", "🖥", "⌨", "🖱", "🖨", "💾", "📀", "🔌", "🧲", "🧰"},
            {"Arrows", "←", "→", "↑", "↓", "↖", "↗", "↘", "↙", "↔", "↕", "↺", "↻", "⟲", "⟳", "⇦", "⇨",
                    "⇧", "⇩", "➜", "➤", "➔", "⮌", "⤴", "⤵", "«", "»", "‹", "›", "⏎", "⇄", "⇅", "⤢"},
            {"Shapes", "●", "○", "◉", "◎", "⬤", "◐", "◑", "◒", "◓", "■", "□", "▣", "▢", "▪", "▫", "▲",
                    "△", "▼", "▽", "◀", "▶", "◆", "◇", "◈", "❖", "★", "☆", "✦", "✧", "✪", "✫", "✬", "✯", "✰",
                    "♥", "♡", "♦", "♣", "♠", "⬟", "⬢", "⬡", "⬣", "✚", "✖", "✕", "✔", "✓", "✱", "✳", "✴",
                    "❋", "✿", "❀", "❁", "☸", "⚛", "∞", "☯", "⊕", "⊗", "⊙", "⌘", "⌥", "⎔"},
            {"Media", "▶", "⏸", "⏯", "⏹", "⏺", "⏭", "⏮", "⏩", "⏪", "⏫", "⏬", "🔀", "🔁", "🔂", "♪", "♫",
                    "🎵", "🎶", "🎧", "📻", "📺", "🎬", "🎮", "🕹", "📸", "🎥"},
            {"Apps & places", "🏠", "⌂", "✉", "📧", "💬", "🗨", "🗺", "🧭", "📍", "📅", "📆", "📝", "🗒", "📓",
                    "📚", "🧮", "🌐", "🛒", "💳", "💵", "🏦", "🚗", "✈", "🚲", "🏃", "🍔", "☕", "🛏", "🏢",
                    "🏡", "🔨", "🧹", "🩺", "💊", "🎁", "📦", "🏷", "📊", "📈", "📉", "🗂", "📁"},
            {"Weather & nature", "☀", "☼", "☾", "🌙", "⭐", "☁", "⛅", "☂", "☔", "❄", "☃", "🔥", "💧", "🌊",
                    "🌈", "⚡", "🌪", "🌋", "🌲", "🌴", "🌵", "🌸", "🍀", "🍁", "🐦", "🦜", "🐾", "🐟", "🦋"},
            {"Faces & hands", "☺", "😀", "😎", "🤖", "👻", "💀", "👽", "😴", "🤔", "👍", "👎", "👌", "✌",
                    "🤞", "👋", "✋", "👆", "👇", "👈", "👉", "🙏", "💪", "👁", "👀", "🧠", "❤", "💜", "💙",
                    "💚", "💛", "🧡", "🖤", "🤍"},
            {"Signs", "✓", "✗", "!", "?", "‼", "⁉", "#", "@", "&", "%", "$", "€", "£", "¥", "+", "−", "×", "÷",
                    "=", "≠", "≈", "∑", "π", "Ω", "μ", "∆", "√", "©", "®", "™", "§", "¶", "†", "⚠", "⛔", "🚫",
                    "♻", "⚕", "☢", "☣", "⚜", "♔", "♛", "♞", "⚓", "⚔", "🛡", "🏁", "🚩", "🎯", "💎", "👑"},
            {"Letters & numbers", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O",
                    "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "0", "1", "2", "3", "4", "5", "6",
                    "7", "8", "9", "①", "②", "③", "④", "⑤", "Ⓐ", "Ⓑ", "Ⓒ"},
    };
}
