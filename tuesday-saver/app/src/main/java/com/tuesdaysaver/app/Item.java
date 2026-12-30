package com.tuesdaysaver.app;

import java.util.ArrayList;
import java.util.List;

/** One thing on another app's screen. Plain Java, so the tapping logic can be tested without a phone. */
final class Item {
    String text = "";
    boolean click, scroll, password, edit;
    /** A text box with nothing typed in it. */
    boolean empty;
    /** An option you can pick, and whether it is; a spinner. */
    boolean radio, checked, busy;
    int l, t, r, b;
    Item parent;
    final List<Item> kids = new ArrayList<>();
    /** The real node behind it. */
    Object node;

    Item add(Item k) { k.parent = this; kids.add(k); return this; }
    int h() { return b - t; }
    int w() { return r - l; }

    /** This and everything inside, in screen order. */
    List<Item> all() {
        List<Item> out = new ArrayList<>();
        fill(out);
        return out;
    }

    private void fill(List<Item> out) {
        out.add(this);
        for (Item k : kids) k.fill(out);
    }

    List<String> texts() {
        List<String> out = new ArrayList<>();
        for (Item i : all()) {
            String s = i.text.trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }
}
