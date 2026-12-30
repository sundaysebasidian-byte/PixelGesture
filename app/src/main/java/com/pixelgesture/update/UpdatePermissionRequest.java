package com.pixelgesture.update;

/** Exact transient owner of one explicitly requested Android installation permission round trip. */
final class UpdatePermissionRequest {
    private UpdateRelease requested, returned;
    void begin(UpdateRelease release) { requested = release; returned = null; }
    void cancel() { requested = returned = null; }
    void result(boolean granted) {
        UpdateRelease candidate = requested;
        requested = null;
        returned = granted ? candidate : null;
    }
    UpdateRelease take(boolean foreground, UpdateRelease current) {
        if (!foreground || returned == null) return null;
        UpdateRelease candidate = returned;
        returned = null;
        return candidate.sameIdentity(current) ? candidate : null;
    }
}
