package com.pixelgesture;

/** Read-only practice recognition with an irreversible lease per selected zone. */
final class PracticeGesture implements TouchGesture.Output {
    private final TouchGesture.Output display;
    private final TouchGesture recognizer;
    private boolean live = true;

    PracticeGesture(int side, TouchGesture.Output display) {
        this.display = display;
        recognizer = new TouchGesture(side, this);
    }

    TouchGesture input() { return recognizer; }
    void holdTimeout() { if (live) recognizer.onHold(); }
    void multiTimeout() { if (live) recognizer.onDoubleTimeout(); }
    void retire() { live = false; recognizer.cancel(); }

    @Override public void fire(String key) { if (live) display.fire(key); }
    @Override public void scheduleHold(long at) { if (live) display.scheduleHold(at); }
    @Override public void cancelHold() { display.cancelHold(); }
    @Override public void scheduleDouble(long at) { if (live) display.scheduleDouble(at); }
    @Override public void cancelDouble() { display.cancelDouble(); }
}
