package com.pixelgesture;

import java.util.LinkedHashSet;
import java.util.Set;

/** Process-local actual connection signal, used only on Android's main thread. */
final class ServiceConnectionState {
    enum Status { DISABLED, CONNECTING, PAUSED, NO_BINDINGS, CONNECTED }
    static final ServiceConnectionState GLOBAL = new ServiceConnectionState();

    static final class Owner { private boolean superseded; }
    private Owner owner;
    private boolean connected, retiring, retirementFailed;
    private Runnable retire;
    private final Set<Runnable> listeners = new LinkedHashSet<>();

    boolean connecting(Owner token, Runnable retireRuntime) {
        if (token == null || retireRuntime == null) throw new IllegalArgumentException("No owner or retirement");
        if (token.superseded || retirementFailed || retiring) return false; // A later old framework callback cannot reclaim ownership.
        boolean changed = connected || owner != token;
        Runnable previous = owner != null && owner != token ? retire : null;
        // Revoke the old identity FIRST, then synchronously retire its runtime.
        // A reentrant old disconnect or callback cannot clear the replacement.
        if (owner != null && owner != token) owner.superseded = true;
        owner = token;
        connected = false;
        retire = retireRuntime;
        retiring = previous != null;
        try { if (previous != null) previous.run(); }
        catch (RuntimeException | Error failure) {
            // Unknown retirement failure must not open another set of resource owners.
            retirementFailed = true;
            if (owner == token) { owner = null; connected = false; retire = null; }
            throw failure;
        } finally { retiring = false; if (changed) notifyListeners(); }
        return owner == token;
    }

    void connected(Owner token) {
        if (!current(token) || connected) return;
        connected = true;
        notifyListeners();
    }

    void disconnected(Owner token) {
        if (owner != token || token == null) return;
        owner = null;
        connected = false;
        retire = null;
        notifyListeners();
    }

    /** Connecting owner may prepare resources but only a fully connected owner may capture input. */
    boolean current(Owner token) { return token != null && owner == token && !retiring && !retirementFailed; }
    boolean owns(Owner token) { return current(token) && connected; }
    boolean canCapture(Owner token, boolean exactActiveView, boolean masterEnabled) {
        return owns(token) && exactActiveView && masterEnabled;
    }

    Status status(boolean selectedByAndroid, boolean masterEnabled, boolean anyBinding) {
        if (!selectedByAndroid) return Status.DISABLED;
        if (!connected) return Status.CONNECTING;
        if (!masterEnabled) return Status.PAUSED;
        return anyBinding ? Status.CONNECTED : Status.NO_BINDINGS;
    }

    void addListener(Runnable listener) { listeners.add(listener); }
    void removeListener(Runnable listener) { listeners.remove(listener); }
    private void notifyListeners() {
        for (Runnable listener : listeners.toArray(new Runnable[0])) listener.run();
    }
}
