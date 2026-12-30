package com.pixelgesture;

/** Two opposed acceleration pulses, with a slow time-based gravity estimate. No callback allocations. */
final class HardwareShake {
    private static final long SECOND = 1_000_000_000L, MAX_GAP = SECOND / 2;
    private static final float THRESHOLD_SQUARED = 8.5f * 8.5f;
    private long last = -1, first = -1, fired = -1, notBefore = -1;
    private float gx, gy, gz, px, py, pz, bx, by, bz;
    void reset() { resetAt(-1); }

    /** Input samples and this boundary both use elapsed-realtime nanoseconds. */
    void resetAt(long stamp) { last = first = fired = -1; notBefore = stamp; }

    boolean sample(long stamp, long now, float x, float y, float z) {
        // A delayed batched packet from before suspend must not fire a shortcut on wake.
        if (stamp < 0 || stamp < notBefore || stamp <= last || now - stamp > MAX_GAP || stamp > now
                || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return false;
        long dt = stamp - last;
        if (last < 0 || dt > MAX_GAP) {
            gx = x; gy = y; gz = z; first = -1; last = stamp; return false;
        }
        last = stamp;
        float weight = (float) dt / (350_000_000f + dt);
        float ax = x - gx, ay = y - gy, az = z - gz;
        float oldGx = gx, oldGy = gy, oldGz = gz;
        gx += weight * ax; gy += weight * ay; gz += weight * az;
        if (fired >= 0 && stamp - fired < SECOND) return false;
        if (ax * ax + ay * ay + az * az < THRESHOLD_SQUARED) return false;
        if (first < 0 || stamp - first > 420_000_000L) {
            first = stamp; px = ax; py = ay; pz = az;
            bx = oldGx; by = oldGy; bz = oldGz; return false;
        }
        // Compare both pulses against the same pre-impact baseline: a large single
        // bump returning to rest is not deliberate movement in the opposite direction.
        float dx = x - bx, dy = y - by, dz = z - bz;
        if (stamp - first >= 35_000_000L && dx * dx + dy * dy + dz * dz >= THRESHOLD_SQUARED
                && px * dx + py * dy + pz * dz < -THRESHOLD_SQUARED / 2f) {
            first = -1; fired = stamp; return true;
        }
        return false;
    }
}
