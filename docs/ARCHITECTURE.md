# Architecture

The gesture engine runs locally. Only the optional updater connects to GitHub. There are no third-party runtime dependencies.

## Components

- `MainActivity`: localized, programmatic settings UI; advanced sections are created only when expanded; installed-app discovery runs on a single background executor and is cached in memory.
- `GestureAccessibilityService`: owns accessibility overlays, hardware-key handling, shake registration, and action execution.
- `AppConfig`: defines stable preference keys, the 36-trigger catalog, the 12-action catalog, safe defaults, and preference migration.
- `TouchProfile` and `GesturePreset`: backward-compatible touch-only tuning, exact bounded portable settings schema, and a single confirmed preset transaction. The chosen document is opened with a cancellable descriptor; a 25 s acceptance deadline and process-wide I/O lease reject stale/rotated results without queuing more requests behind an unresolved provider.
- `ServiceConnectionState`: process-local actual service ownership (not a persisted enabled flag); a stale service cannot clear or reclaim the new connection. New ownership synchronously retires the old windows before setup, and only the connected exact view may accept a touch.
- `TouchInput`, `PracticeBinding` and `PracticeGesture`: one real MotionEvent projection and configured threshold path for the overlay and local practice, immutable per-zone binding snapshots, local display-only recognition and canceled deadlines on retirement.
- `UpdateTransfer` and `UpdateWork`: absolute monotonic network acceptance budget across redirects and reads, one process-local update flight regardless of settings remount; optional foreground-return auto-check backoff, exact pending candidate identity across Android permission and final installer launch.
- `LanguageManager`: applies English or Simplified Chinese independently of the system default and synchronizes Android 13+ per-app locale state.
- Android resources: all user-visible text lives in default English and `zh-rCN` resource sets.

## Runtime principles

1. Only gesture families with at least one active binding receive an overlay.
2. Preference changes update only the affected overlay or sensor.
3. The accelerometer is registered only when shake detection is enabled.
4. Elapsed gesture time uses a monotonic clock.
5. New gestures are disabled by default.
6. The service never retrieves accessibility window content.
7. A gesture without a recognized action or required app target cannot own an overlay. Preset replacement cancels in-flight gesture ownership and coalesces the same-main-thread preference callbacks into one refresh.
8. Touch swipe thresholds are 42, 56 (existing default), or 72 dp; the optional relaxed tap interval adds 150 ms, while system long press and hardware timings remain unchanged.
9. The updater accepts no network result after its 25 s manifest / 90 s APK monotonic transfer budget. A currently blocked platform I/O may return later; per-operation socket timeouts remain bounded, and old results never become accepted merely because reads trickle.

## Future refactoring boundary

Gesture classification, volume-key state, action dispatch, and preference storage should move into separate testable classes as their behavior grows. Keep Android framework adapters thin and avoid adding business logic directly to the Activity.
