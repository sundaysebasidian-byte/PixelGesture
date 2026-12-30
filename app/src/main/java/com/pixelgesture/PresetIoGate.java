package com.pixelgesture;

/** One explicitly chosen document I/O per process. Cancellation is not proof that a provider returned. */
final class PresetIoGate {
    static final PresetIoGate GLOBAL = new PresetIoGate();
    static final class Ticket { private volatile boolean cancelled; boolean cancelled(){return cancelled;} }
    private Ticket active;

    Ticket begin() {
        if (active != null) return null;
        return active = new Ticket();
    }
    boolean busy() {return active != null;}
    boolean cancel(Ticket ticket) {
        if (ticket == null || active != ticket || ticket.cancelled) return false;
        ticket.cancelled = true;
        return true;
    }
    /** The worker actually ended. A canceled/old result can never be shown or applied. */
    boolean finish(Ticket ticket) {
        if (ticket == null || active != ticket) return false;
        active = null;
        return !ticket.cancelled;
    }
}
