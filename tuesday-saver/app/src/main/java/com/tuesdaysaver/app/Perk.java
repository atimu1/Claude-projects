package com.tuesdaysaver.app;

final class Perk {
    /** saved = seen as saved; unsure = tapped, not confirmed; you = has no Save button; drawing = left for you to enter; passed = you picked the other one. */
    static final String SAVED = "saved", UNSURE = "unsure", YOU = "you", DRAWING = "drawing", PASSED = "passed";
    /** For Shell: loaded = the Shell app showed it; retry = three tries and no luck. choose = you pick;
     *  ready = saved or ready, with only Redeem left; today = has to be used the day it comes out. */
    static final String LOADED = "loaded", RETRY = "retry", CHOOSE = "choose", READY = "ready", TODAY = "today";
    /** In order of importance. */
    static final int FOOD = 0, GAS = 1, SNACK = 2, OTHER = 3;

    String name = "", detail = "", ends = "", state = SAVED;
    /** From the perk's own page: who it's from and the offer in its own words. */
    String brand = "", offer = "", more = "";
    /** Last full day it works, as 2027-01-04; empty if the page doesn't say. */
    String by = "";
    int kind = -1, cents;
    /** Same perk, same id, however its words get tidied later. */
    String id = "";
    /** Came from the other phone. */
    boolean far;

    Perk() { }
    Perk(String name, String detail, String ends, String state) {
        this.name = name; this.detail = detail; this.ends = ends; this.state = state;
    }

    String id() { return id.isEmpty() ? Rules.norm(name + "|" + detail) : id; }
    int kind() { return kind >= 0 ? kind : Rules.kind(name + " " + detail); }

    /** "Last call for bonus savings" says nothing; "Shell" does. */
    String title() {
        if (kind() == GAS) return cents > 0 ? "Shell: " + cents + "\u00a2 off a gallon" : "Shell gas discount";
        return brand.isEmpty() ? name : brand;
    }

    String what() {
        if (kind() == GAS) return "";
        String o = !offer.isEmpty() ? offer : detail;
        return !o.isEmpty() ? o : brand.isEmpty() ? "" : name;
    }
}
