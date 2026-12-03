package com.pixelgesture;

/** Tracks only the two volume keys. Times are Android input-event uptime in milliseconds. */
final class HardwareKeys {
    static final int UP_DOUBLE = 1, DOWN_DOUBLE = 2, UP_LONG = 4, DOWN_LONG = 8, CHORD = 16;
    static final long DOUBLE_MS = 360, CHORD_MS = 500, LONG_MS = 650;
    static final long NEVER = Long.MAX_VALUE;
    interface Output {
        void gesture(int binding);
        void volume(boolean up);
    }

    private static final class Key {
        long down = -1, supersededDown = -1, firstUp = -1, drainUntil = NEVER;
        boolean used, second, forwarding;
        int repeat;
        void release() { down = -1; drainUntil = NEVER; used = second = forwarding = false; repeat = 0; }
    }
    private static final class Device {
        int id;
        final Key up = new Key(), down = new Key();
        boolean idle() {
            return up.down < 0 && down.down < 0 && up.firstUp < 0 && down.firstUp < 0;
        }
    }

    // Recycle idle slots instead of allocating a recognizer for each tap. Don't steal
    // an active sequence if more input devices appear; unrelated keys pass through.
    private final Device[] devices = new Device[4];
    private final Output out;
    private int mask;
    HardwareKeys(Output output) { out = output; }

    void configure(int enabled, long now) {
        // Preserve ownership of already consumed DOWNs through their UP, but don't
        // let an in-flight tap execute a freshly assigned action.
        for (Device d : devices) if (d != null) {
            // These UPs were already completed. Rebinding can cancel a shortcut,
            // not retroactively discard someone's ordinary volume adjustment.
            flushFirst(d.up, true);
            flushFirst(d.down, false);
            invalidate(d.up, now);
            invalidate(d.down, now);
        }
        mask = enabled;
    }
    private static void invalidate(Key k, long now) {
        if (k.down >= 0 && k.drainUntil == NEVER) k.drainUntil = now + 10_000;
        k.firstUp = -1;
        k.used = true;
        k.second = false;
        k.forwarding = false;
    }
    void clear() {
        for (Device d : devices) if (d != null) {
            d.up.release(); d.up.firstUp = d.up.supersededDown = -1;
            d.down.release(); d.down.firstUp = d.down.supersededDown = -1;
        }
    }
    boolean hasHeld() {
        for (Device d : devices) if (d != null && (d.up.down >= 0 || d.down.down >= 0)) return true;
        return false;
    }
    private Device device(int id, boolean create) {
        int free = -1;
        for (int i = 0; i < devices.length; i++) {
            Device d = devices[i];
            if (d != null && d.id == id) return d;
            if (free < 0 && (d == null || d.idle())) free = i;
        }
        if (!create || free < 0) return null;
        Device d = devices[free];
        if (d == null) devices[free] = d = new Device();
        d.up.supersededDown = d.down.supersededDown = -1;
        d.id = id;
        return d;
    }
    private int dbl(boolean up) { return up ? UP_DOUBLE : DOWN_DOUBLE; }
    private int lng(boolean up) { return up ? UP_LONG : DOWN_LONG; }
    private boolean enabled(int bit) { return (mask & bit) != 0; }

    boolean key(int id, boolean up, boolean downEvent, boolean canceled, int repeat,
                long downTime, long time) {
        boolean interested = enabled(CHORD | dbl(up) | lng(up));
        Device d = device(id, downEvent && !canceled && repeat == 0 && interested);
        if (d == null) return false;
        Key k = up ? d.up : d.down, other = up ? d.down : d.up;
        if (time < downTime || downTime < 0) return false;
        if (!downEvent || repeat > 0 || canceled) {
            if (k.supersededDown == downTime) {
                if (!downEvent || canceled) k.supersededDown = -1;
                return true;
            }
            if (k.down < 0) return false; // Service enabled halfway through a system-owned press.
            if (k.down != downTime) return false; // Delayed event from another press.
            if (canceled) {
                if (k.second) flushFirst(k, up); // First complete tap still belongs to the user.
                k.release();
                return true;
            }
        }
        if (downEvent && repeat == 0) {
            if (k.down == downTime) return true; // Duplicate initial DOWN must not arm a new timer.
            if (!interested) {
                // Let Android handle this key, but first honor a completed opposite
                // tap. Reversing the order changes the result at min/max volume.
                if (other.down < 0) flushFirst(other, !up);
                return false;
            }
            if (k.down > downTime) return false;
            // A missing UP must not make the next physical press look like a double.
            if (k.down >= 0) { k.supersededDown = k.down; if (k.second) flushFirst(k, up); k.release(); }
            expireFirst(k, up, time);
            if (other.down < 0) flushFirst(other, !up); // Alternating directions preserve audio order.
            k.down = downTime;
            k.used = false;
            k.second = k.firstUp >= 0 && enabled(dbl(up));
            if (enabled(CHORD) && other.down >= 0 && !other.used && !other.forwarding
                    && Math.abs(downTime - other.down) <= CHORD_MS) {
                // Completed earlier taps are not part of this two-key shortcut.
                flushFirst(k, up); flushFirst(other, !up);
                k.used = other.used = true;
                out.gesture(CHORD);
            }
        } else if (downEvent) {
            if (k.used || repeat <= k.repeat) return true;
            k.repeat = repeat;
            if (longDue(k, up, time)) fireLong(k, up);
            else if (!enabled(lng(up))) {
                if (!k.forwarding) {
                    flushFirst(k, up);
                    k.forwarding = true;
                    out.volume(up); // The originally suppressed initial DOWN.
                }
                out.volume(up); // One adjustment per delivered autorepeat, no catch-up bursts.
            }
        } else {
            if (!k.used && !k.forwarding) {
                if (longDue(k, up, time)) fireLong(k, up);
                else if (enabled(dbl(up)) && time - k.down < LONG_MS) {
                    if (k.second) { k.firstUp = -1; out.gesture(dbl(up)); }
                    else k.firstUp = time;
                } else { flushFirst(k, up); out.volume(up); }
            }
            k.release();
        }
        return true;
    }
    private void flushFirst(Key k, boolean up) {
        if (k.firstUp < 0) return;
        k.firstUp = -1;
        k.second = false;
        out.volume(up);
    }
    private void expireFirst(Key k, boolean up, long now) {
        if (!k.second && k.firstUp >= 0 && now - k.firstUp > DOUBLE_MS) flushFirst(k, up);
    }
    private boolean longDue(Key k, boolean up, long now) {
        return !k.used && !k.forwarding && k.down >= 0 && enabled(lng(up)) && now - k.down >= LONG_MS;
    }
    private void fireLong(Key k, boolean up) {
        flushFirst(k, up);
        k.used = true;
        out.gesture(lng(up));
    }
    void tick(long now) {
        for (Device d : devices) if (d != null) {
            if (d.up.drainUntil <= now) d.up.release();
            if (d.down.drainUntil <= now) d.down.release();
            expireFirst(d.up, true, now); expireFirst(d.down, false, now);
            if (longDue(d.up, true, now)) fireLong(d.up, true);
            if (longDue(d.down, false, now)) fireLong(d.down, false);
        }
    }
    long deadline() {
        long next = NEVER;
        for (Device d : devices) if (d != null) {
            next = Math.min(next, deadline(d.up, true));
            next = Math.min(next, deadline(d.down, false));
        }
        return next;
    }
    private long deadline(Key k, boolean up) {
        if (k.drainUntil != NEVER) return k.drainUntil;
        if (k.down >= 0 && !k.used && !k.forwarding && enabled(lng(up))) return k.down + LONG_MS;
        if (k.firstUp >= 0 && !k.second) return k.firstUp + DOUBLE_MS + 1;
        return NEVER;
    }
}
