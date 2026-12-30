package com.pixelgesture;

/** One edge's single-pointer recognizer. Deadlines and incoming samples use Android uptime. */
final class TouchGesture {
    static final int LEFT = 0, RIGHT = 1, BOTTOM = 2, TOP_LEFT = 3, TOP_RIGHT = 4;
    static final String[][] KEYS = {AppConfig.LEFT_GESTURES, AppConfig.RIGHT_GESTURES,
            AppConfig.BOTTOM_GESTURES, AppConfig.TOP_LEFT_GESTURES, AppConfig.TOP_RIGHT_GESTURES};

    interface Output {
        void fire(String gesture);
        void scheduleHold(long uptime);
        void cancelHold();
        void scheduleDouble(long uptime);
        void cancelDouble();
    }

    private final int side;
    private final Output out;
    private final String doubleKey, tripleKey, holdKey;
    private int mask;
    private int slop, clusterSlop, minSwipe, holdMs, betweenMs;
    private int count;
    private long downAt, lastUp;
    private float downX, downY, firstX, firstY;
    private boolean active, moved, held, holdArmed, doubleArmed;

    TouchGesture(int side, Output out) {
        this.side = side;
        this.out = out;
        doubleKey = KEYS[side][side <= RIGHT ? 3 : side == BOTTOM ? 6 : 1];
        tripleKey = side <= RIGHT ? KEYS[side][4] : side == BOTTOM ? AppConfig.BOTTOM_TRIPLE : null;
        holdKey = KEYS[side][side <= RIGHT || side == BOTTOM ? 5 : 2];
    }

    void configure(int slop, int clusterSlop, int minSwipe, int holdMs, int betweenMs, int mask) {
        if (this.slop != slop || this.clusterSlop != clusterSlop || this.minSwipe != minSwipe
                || this.holdMs != holdMs || this.betweenMs != betweenMs || this.mask != mask) cancel();
        this.slop = slop;
        this.clusterSlop = clusterSlop;
        this.minSwipe = minSwipe;
        this.holdMs = holdMs;
        this.betweenMs = betweenMs;
        this.mask = mask;
    }

    void down(float x, float y, long at) {
        if (at < 0 || !finite(x, y) || (active && at < downAt) || (count != 0 && at < lastUp)) {
            cancel(); // Stale/malformed delivery never completes a pending action.
            return;
        }
        if (active) cancel(); // A replacement DOWN without UP never completes the old gesture.
        if (count != 0 && (at - lastUp > betweenMs
                || outside(x-firstX, y-firstY, clusterSlop))) {
            finishDouble();
        } else if (doubleArmed) {
            disarmDouble(); // Give an on-time third DOWN a chance to finish.
        }
        active = true;
        held = moved = false;
        downX = x;
        downY = y;
        downAt = at;
        if (enabled(holdKey)) {
            holdArmed = true;
            out.scheduleHold(at + holdMs);
        }
    }

    void sample(float x, float y) {
        if (!active) return;
        if (!finite(x, y)) { cancel(); return; }
        if (moved || held) return;
        if (outside(x-downX, y-downY, slop)) {
            moved = true; // Never turn an out-and-back drag into a tap or hold.
            disarmHold();
            clearTaps();
        }
    }

    void up(float x, float y, long at) {
        if (!active) return;
        if (at < downAt || !finite(x, y)) { cancel(); return; }
        sample(x, y);
        if (!active) return;
        if (!moved && !held && at - downAt >= holdMs) onHold();
        disarmHold();
        active = false;
        if (held) return;
        if (!moved && at - downAt < Math.min(450, holdMs)) {
            if (!enabled(doubleKey) && !enabled(tripleKey)) return;
            if (count == 0) { firstX = downX; firstY = downY; }
            count++;
            lastUp = at;
            if (count == 3) {
                clearTaps();
                emit(tripleKey);
            } else if (count == 2) {
                if (!enabled(tripleKey)) finishDouble();
                else if (enabled(doubleKey)) {
                    doubleArmed = true;
                    out.scheduleDouble(at + betweenMs);
                }
            }
            return;
        }
        clearTaps();
        if (moved) swipe(x - downX, y - downY);
    }

    void onHold() {
        if (!holdArmed || !active || moved || held) return;
        disarmHold();
        clearTaps();
        held = true;
        emit(holdKey);
    }

    void onDoubleTimeout() {
        if (doubleArmed) finishDouble();
    }

    void cancel() {
        disarmHold();
        clearTaps();
        active = moved = held = false;
    }

    private void swipe(float dx, float dy) {
        float ax = Math.abs(dx), ay = Math.abs(dy);
        boolean horizontal = ax >= ay;
        // Avoid a long near-horizontal/vertical stroke stealing a configured diagonal;
        // both components must reach threshold and the smaller must be at least half the larger.
        boolean diagonal = ax >= minSwipe && ay >= minSwipe && Math.min(ax, ay) * 2 >= Math.max(ax, ay);
        if (side <= RIGHT) {
            float inward = side == LEFT ? dx : -dx;
            if (diagonal && inward > 0 && emit(KEYS[side][dy < 0 ? 6 : 7])) return;
            if (horizontal && inward >= minSwipe && emit(KEYS[side][0])) return;
            if (ay >= minSwipe && ay >= ax) emit(KEYS[side][dy < 0 ? 1 : 2]);
        } else if (side == BOTTOM) {
            if (diagonal && dy < 0 && emit(KEYS[side][dx < 0 ? 3 : 4])) return;
            if (horizontal && ax >= minSwipe) {
                if (!emit(KEYS[side][dx < 0 ? 1 : 2]) && ax == ay && -dy >= minSwipe) emit(AppConfig.BOTTOM_UP);
            } else if (-dy >= minSwipe) emit(AppConfig.BOTTOM_UP);
        } else if (dy >= minSwipe && ay >= ax) emit(KEYS[side][0]);
    }

    private static boolean finite(float x, float y) {
        return Float.isFinite(x) && Float.isFinite(y);
    }

    private static boolean outside(float x, float y, int radius) {
        return x*x + y*y > (float) radius * radius;
    }

    private void finishDouble() {
        boolean fire = count == 2;
        clearTaps();
        if (fire) emit(doubleKey);
    }

    private void clearTaps() {
        disarmDouble();
        count = 0;
    }

    private void disarmDouble() {
        if (doubleArmed) { doubleArmed = false; out.cancelDouble(); }
    }

    private void disarmHold() {
        if (holdArmed) { holdArmed = false; out.cancelHold(); }
    }

    private boolean emit(String key) {
        if (!enabled(key)) return false;
        out.fire(key);
        return true;
    }

    private boolean enabled(String key) {
        if (key == null) return false;
        String[] keys = KEYS[side];
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return (mask & (1 << i)) != 0;
        return false;
    }
}
