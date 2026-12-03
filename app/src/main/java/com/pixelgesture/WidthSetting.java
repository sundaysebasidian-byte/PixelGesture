package com.pixelgesture;

/** Drag updates preview immediately; releasing the slider writes the final change only. */
final class WidthSetting {
    static final int NO_CHANGE = -1;
    private int pending = NO_CHANGE;
    private boolean tracking;

    void begin() { tracking = true; }

    boolean change(int width) {
        pending = width;
        return !tracking; // Keyboard and TalkBack edits do not send a tracking-start callback.
    }

    int finish(int saved) {
        tracking = false;
        int result = pending == saved ? NO_CHANGE : pending;
        pending = NO_CHANGE;
        return result;
    }
}
