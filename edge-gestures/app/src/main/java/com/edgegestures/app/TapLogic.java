package com.edgegestures.app;

/**
 * Finds taps on the back of the phone in accelerometer readings. A tap is a very short jolt along
 * the front-to-back axis while the phone is otherwise fairly still, so walking or a phone shifting
 * around in a pocket (long, sideways movement) is ignored. Plain Java, so it can be tested on a computer.
 */
final class TapLogic {
    interface Host { void taps(int count); }

    private final Host host;
    /** How hard a tap must be, in m/s². */
    float threshold = 4f;
    /** Is a triple tap set? If not, a double tap can act right away. */
    boolean wantTriple;

    private float gx, gy, gz;
    private boolean started;
    /** Recent movement outside of taps. High = the phone is being carried or shaken. */
    private float busy;
    private long jolt, last, first;
    private boolean inJolt, badJolt;
    private int count;
    private int warm;

    TapLogic(Host host) { this.host = host; }

    void reset() { started = false; count = 0; inJolt = false; busy = 0; warm = 0; }

    void sample(long ms, float x, float y, float z) {
        if (!started) { gx = x; gy = y; gz = z; started = true; return; }
        float dx = x - gx, dy = y - gy, dz = z - gz;
        gx += dx * 0.2f; gy += dy * 0.2f; gz += dz * 0.2f;
        if (warm < 40) { warm++; return; }
        float side = (float) Math.sqrt(dx * dx + dy * dy), front = Math.abs(dz);
        float all = Math.max(side, front);

        if (!inJolt && all > threshold && ms - jolt > 90) {
            inJolt = true;
            jolt = ms;
            // sideways bump, or the phone was already moving: not a tap
            badJolt = side > front || busy > threshold * 0.28f;
        } else if (inJolt) {
            if (side > front * 1.2f && side > threshold) badJolt = true;
            if (all < threshold * 0.5f && ms - jolt > 25) {
                inJolt = false;
                if (ms - jolt > 90) badJolt = true;     // too long to be a tap
                if (badJolt) count = 0;
                else tapped(jolt);
            } else if (ms - jolt > 160) {
                inJolt = false;
                count = 0;
                jolt = ms;
            }
        }
        // leave the wobble right after a tap out of the "is it moving" measure
        if (!inJolt && ms - jolt > 90) busy += (all - busy) * 0.05f;
        if (count > 0 && !inJolt && ms - last > 420) finish();
    }

    private void tapped(long t) {
        if (count > 0 && t - last > 420) finish();
        if (count == 0) first = t;
        count++;
        last = t;
        if (count == 2 && !wantTriple) finish();
        else if (count == 3) finish();
    }

    private void finish() {
        int n = count;
        count = 0;
        if (n >= 2) host.taps(n);
    }
}
