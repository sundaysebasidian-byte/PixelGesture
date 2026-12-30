package com.pixelgesture.update;

import java.util.LinkedHashSet;
import java.util.Set;

/** Process-local single flight, shared across Activity recreation. All calls on the Android main thread. */
final class UpdateWork {
    private static final long DAY = 24L * 60 * 60 * 1000, FAILURE_COOLDOWN = 15L * 60 * 1000;
    enum Operation { NONE, CHECK, DOWNLOAD, VERIFY }
    private long next, active;
    private Operation operation = Operation.NONE;
    private final Set<Runnable> listeners = new LinkedHashSet<>();

    long begin() { return begin(Operation.CHECK); }

    long begin(Operation kind) {
        if (kind == null || kind == Operation.NONE) throw new IllegalArgumentException("Operation required");
        if (active != 0) return 0;
        operation = kind;
        active = ++next;
        if (active == 0) active = ++next;
        notifyListeners();
        return active;
    }

    boolean finish(long ticket) {
        if (ticket == 0 || active != ticket) return false;
        active = 0;
        operation = Operation.NONE;
        notifyListeners();
        return true;
    }

    boolean busy() { return active != 0; }
    Operation operation() { return operation; }
    void addListener(Runnable listener) { listeners.add(listener); }
    void removeListener(Runnable listener) { listeners.remove(listener); }
    private void notifyListeners() {
        for (Runnable listener : listeners.toArray(new Runnable[0])) listener.run();
    }

    static boolean autoEligible(boolean foreground, boolean optedIn, long now, long lastSuccess, long lastAttempt) {
        return foreground && optedIn && autoDue(now, lastSuccess, lastAttempt);
    }

    static boolean autoDue(long now, long lastSuccess, long lastAttempt) {
        // Clock rollback is recoverable; once a new attempt is recorded, cooldown prevents remount churn.
        return (lastSuccess <= 0 || lastSuccess > now || now - lastSuccess >= DAY)
                && (lastAttempt <= 0 || lastAttempt > now || now - lastAttempt >= FAILURE_COOLDOWN);
    }
}
