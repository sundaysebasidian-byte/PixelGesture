# Changelog

All notable changes are documented here. The project follows semantic versioning from 0.6.0 onward.

## [Unreleased]

### Improvements

- Added safe on-device gesture practice with live recognition, real configured bindings,
  bounded visual feedback and no global actions.
- Added foreground-return opt-in update checks, truthful download/verification status,
  last successful check, and exact-release revalidation after permission or download.

- Added selectable shorter, standard, or longer touch swipes and optional relaxed
  multi-tap timing; retained the previous standard and Android's long-press setting.
- Added local gesture-preset export and confirmed import, excluding the master
  switch, language, accessibility permissions and updater state.
- The status panel now distinguishes Android's enabled setting from the actual
  connected service, pause state and a configuration with no active bindings.

### Fixes

- Bindings with missing or invalid actions no longer capture an otherwise idle edge;
  backwards or malformed input cannot complete a pending action. Shake samples
  from an earlier binding cannot trigger the new binding.
- Reconnecting, superseding or unbinding the service synchronously retires the
  previous windows, sensor and key ownership. Stale services cannot create or
  consume overlays. Update operations share a bounded transfer deadline and
  one flight across Activity recreation.
- A preset is applied atomically and coalesced to one service refresh. A canceled
  or late document read cannot apply settings, and an unresolved provider cannot
  queue duplicate requests.

### Still pending validation

- Full Android on-device behavior, settings visuals, the original-signed
  covering upgrade, and physical Android 17 compatibility.

## [0.7.0] - 2026-12-04

Pixel Gesture Next uses a new Android app ID and publisher key. It installs
alongside 0.6.x rather than replacing it. Disable the old accessibility service
in Android settings before enabling Next; the previous app and its data stay intact.

### Fixes

- Prevented false double taps across distant targets, accidental multi-finger
  holds, and gestures that fired after cancellation or a binding change.
- Preserved ordinary volume-key behavior around custom shortcuts and reduced
  accidental shake triggers.
- Kept the current action until a valid new app target is selected and made
  app-picker failures retryable.

### Improvements

- Updated the settings layout, compact gesture groups and accessible light/dark UI.
- Added optional GitHub update checks with APK integrity and identity validation
  before opening Android's normal installer.
- Reduced work per touch event and redundant preference processing.

## [0.6.0] - 2026-08-20

### Changed

- Prepared a clean, reproducible GitHub repository under GPL-3.0-only
- Added English-first and Simplified Chinese project documentation
- Added CI for builds, Android Lint, unit tests, and translation parity
- Enabled R8 code shrinking and resource shrinking for release builds
- Moved installed-app discovery off the main thread
- Switched gesture timing to a monotonic clock
- Reduced shake detection from game-rate to UI-rate sensor sampling
- Added Gradle distribution checksum verification

### Preserved

- All 36 gesture triggers and 12 actions
- English-default, complete English/Simplified Chinese switching
- Safe default bindings and upgrade-compatible application ID
- No network permission and no accessibility window-content retrieval

## [0.5.0] - 2026-08-20

- Added complete manual English/Simplified Chinese switching with English default
- Added a master gesture-engine switch and safe reset
- Added lazy settings groups, app-list caching, differential overlay updates, and sensor lifecycle cleanup

## [0.4.0]

- Expanded the trigger catalog to 36 gestures

## [0.3.0]

- Added long-press, diagonal, and bottom horizontal gestures

## [0.2.0]

- Added app launching to every gesture

## [0.1.0]

- Initial prototype
