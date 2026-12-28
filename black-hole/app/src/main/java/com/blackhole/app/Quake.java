package com.blackhole.app;

/** The earthquake: how the whole screen is shifted, turned and zoomed at a moment. Plain math, no Android. */
final class Quake {
    /** Shift x, y (px), rotation (radians), zoom. */
    final float[] whole = {0, 0, 0, 1};

    private static float wob(double t, float s) {
        return (float) (0.62 * Math.sin(t * 6.283 * (0.8 + 0.5 * s) + s * 40) + 0.38 * Math.sin(t * 6.283 * (2.1 + s) + s * 91));
    }

    /**
     * big = 0..1 the quake, reach = how far the screen flies at most (px), small = size of the rumble (px),
     * speed = 1 normally, width = the canvas (px).
     */
    void at(float t, float big, float reach, float small, float speed, float width) {
        double q = t * speed;
        float jitter = small * (float) (0.6 + 0.4 * Math.sin(q * 5.1));
        whole[0] = jitter * (float) (Math.sin(q * 61) * 0.6 + Math.sin(q * 97 + 1) * 0.4) + big * reach * wob(q * 1.9, 0.31f);
        whole[1] = jitter * (float) (Math.sin(q * 71 + 2) * 0.6 + Math.sin(q * 89 + 4) * 0.4) + big * reach * wob(q * 1.6, 0.77f);
        whole[2] = big * 0.45f * wob(q * 1.3, 0.13f) + jitter / width * 0.25f * (float) Math.sin(q * 53);
        whole[3] = (float) Math.exp(big * 0.75f * wob(q * 1.5, 0.55f)) * (1 + 2.6f * small / width);
    }
}
