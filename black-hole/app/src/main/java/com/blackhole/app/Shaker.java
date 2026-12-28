package com.blackhole.app;

import java.util.Random;

/** Decides when and how hard it quakes: the great one at the start, then random ones. Plain math, no Android. */
final class Shaker {
    /** 0..1 right now: the opening quake, and whichever random quake is running. */
    float great, shock;
    /** Strength of the running random quake, 0..1. */
    float strength;
    /** The galaxy's own shaking: shift x, y (px), rotation, zoom. */
    final float[] galaxy = {0, 0, 0, 1};
    private final Random rnd;
    private final float every, bigShare;
    private float next = -1, t0 = -9, len = 1;

    /** every = seconds between quakes (0 = none), bigShare = 0..1 how many are big. */
    Shaker(Random r, float every, float bigShare) {
        rnd = r;
        this.every = every;
        this.bigShare = bigShare;
    }

    /** steady = the hole is there and not closing. */
    void at(float t, float great, boolean steady) {
        this.great = great;
        if (steady && every > 0) {
            if (next < 0) next = t + every * 0.4f;
            if (t >= next) {
                boolean big = rnd.nextFloat() < bigShare;
                strength = big ? 0.6f + 0.4f * rnd.nextFloat() : 0.10f + 0.28f * rnd.nextFloat();
                t0 = t;
                // it's over before the next one, so each can be felt
                len = Math.min(every * 0.95f, big ? 0.7f + 0.4f * rnd.nextFloat() : 0.25f + 0.25f * rnd.nextFloat());
                next = t + every * (0.7f + 0.6f * rnd.nextFloat());
            }
        }
        float x = (t - t0) / len;
        shock = x < 0 || x >= 1 ? 0 : strength * Math.min(1, x / 0.08f) * (1 - x) * (1 - 0.4f * x);
    }

    /** px = how far the galaxy may be thrown, small = rumble (px). */
    void shake(float t, float px, float small, float speed) {
        double q = t * speed;
        float e = Math.min(1.2f, great + shock);
        double slow = Math.sin(q * 17.3) * 0.6 + Math.sin(q * 28.9 + 1.3) * 0.4, slow2 = Math.sin(q * 20.7 + 2) * 0.6 + Math.sin(q * 33.1 + 4) * 0.4;
        double fast = Math.sin(q * 83 + 0.5), fast2 = Math.sin(q * 97 + 2.2);
        galaxy[0] = (float) (px * e * (0.75 * slow + 0.25 * fast) + small * 0.5 * fast);
        galaxy[1] = (float) (px * e * (0.75 * slow2 + 0.25 * fast2) + small * 0.5 * fast2);
        float amt = px <= 0 ? 0 : e;
        galaxy[2] = (float) (amt * 0.32 * (Math.sin(q * 14.1 + 0.7) * 0.7 + Math.sin(q * 41) * 0.3));
        galaxy[3] = (float) Math.exp(amt * 0.30 * (Math.sin(q * 15.7 + 3) * 0.7 + Math.sin(q * 37 + 1) * 0.3));
    }
}
