package com.tuesdaysaver.app;

final class Perk {
    /** saved = seen as saved; unsure = tapped, not confirmed; you = has no Save button; drawing = left for you to enter. */
    static final String SAVED = "saved", UNSURE = "unsure", YOU = "you", DRAWING = "drawing";
    String name = "", detail = "", ends = "", state = SAVED;

    Perk() { }
    Perk(String name, String detail, String ends, String state) {
        this.name = name; this.detail = detail; this.ends = ends; this.state = state;
    }
}
