package com.pixelgesture;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Main-thread preset transaction boundary. Android SharedPreferences dispatches
 * listeners on the main thread; a main-thread apply notifies inline.
 * Suppression is scoped only to this transaction; any later callback is handled normally.
 */
final class PresetBatch {
    static final PresetBatch GLOBAL = new PresetBatch();
    private boolean active;
    private final Set<Runnable> listeners = new LinkedHashSet<>();

    boolean active() { return active; }
    void addListener(Runnable listener) { listeners.add(listener); }
    void removeListener(Runnable listener) { listeners.remove(listener); }

    void apply(Runnable write) {
        if (active) throw new IllegalStateException("Nested preset transaction");
        active = true;
        try { write.run(); }
        finally {
            active = false;
            // Refresh the actual final in-memory preferences even if the operation raised.
            for (Runnable listener : listeners.toArray(new Runnable[0])) listener.run();
        }
    }
}
