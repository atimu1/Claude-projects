package com.blackhole.app;

/** The earthquake: where the screen, or each of its 18 pieces, is at a moment. Plain math, no Android. */
final class Quake {
    static final int N = 18, COLS = 3, ROWS = 6;
    final float[] whole = {0, 0, 0, 1}, a = new float[N * 4], b = new float[N * 2];
    boolean broken;
    private final float[] seed = new float[N * 6];

    Quake(java.util.Random r) {
        for (int i = 0; i < seed.length; i++) seed[i] = r.nextFloat();
    }

    private static float wob(double t, float s) {
        return (float) (0.62 * Math.sin(t * 6.283 * (0.8 + 0.5 * s) + s * 40) + 0.38 * Math.sin(t * 6.283 * (2.1 + s) + s * 91));
    }

    /**
     * big = 0..1 the great quake, shards = 0..1 how much the pieces go their own way,
     * reach = how far things fly at most (px), small = size of the rumble (px), speed = 1 normally,
     * width = the canvas (px).
     */
    void at(float t, float big, float shards, float reach, float small, float speed, float width) {
        double q = t * speed;
        float jitter = small * (float) (0.6 + 0.4 * Math.sin(q * 5.1));
        float rx = jitter * (float) (Math.sin(q * 61) * 0.6 + Math.sin(q * 97 + 1) * 0.4);
        float ry = jitter * (float) (Math.sin(q * 71 + 2) * 0.6 + Math.sin(q * 89 + 4) * 0.4);
        whole[0] = rx + big * reach * wob(q * 1.9, 0.31f);
        whole[1] = ry + big * reach * wob(q * 1.6, 0.77f);
        whole[2] = big * 0.45f * wob(q * 1.3, 0.13f) + (reach > 0 ? jitter / 900f * (float) Math.sin(q * 53) : 0);
        whole[3] = (float) Math.exp(big * 0.75f * wob(q * 1.5, 0.55f)) * (1 + 2.6f * small / width);
        broken = shards * big > 0.004f;
        if (!broken) return;
        float s = shards * big;
        float g = 1 - 0.75f * shards;   // the more it shatters, the less it moves as one
        for (int i = 0; i < N; i++) {
            float s0 = seed[i * 6], s1 = seed[i * 6 + 1], s2 = seed[i * 6 + 2], s3 = seed[i * 6 + 3], s4 = seed[i * 6 + 4];
            float fly = reach * s * (0.45f + 0.75f * s4);
            float ang = whole[2] * g + s * 2.4f * wob(q * 0.9, s2);
            a[i * 4] = rx + (whole[0] - rx) * g + fly * wob(q * 1.7, s0);
            a[i * 4 + 1] = ry + (whole[1] - ry) * g + fly * wob(q * 1.5, s1);
            a[i * 4 + 2] = (float) Math.cos(ang);
            a[i * 4 + 3] = (float) Math.sin(ang);
            float zoom = (1 + 2.6f * small / width) * (float) Math.exp(s * 0.8f * wob(q * 1.2, s3));
            b[i * 2] = zoom;
            b[i * 2 + 1] = 1 - 0.25f * s + 0.35f * s * (zoom - 0.8f) + 0.03f * Math.min(1, s * 20);   // nearer pieces are brighter
        }
    }
}
