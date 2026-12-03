package com.pixelgesture;

/** One in-flight launcher query can serve successive taps; only the last visible row owns feedback. */
final class PickerRequests {
    private String waiting, retry;

    void choose(String key) { waiting = key; retry = null; }
    void fail() { retry = waiting; waiting = null; }
    String take() { String key = waiting; waiting = null; retry = null; return key; }
    void reset() { waiting = retry = null; }
    boolean isPending(String key) { return key.equals(waiting); }
    boolean needsRetry(String key) { return key.equals(retry); }
    boolean hasPending() { return waiting != null; }

    void remove(String key) {
        if (isPending(key)) waiting = null;
        if (needsRetry(key)) retry = null;
    }
}
