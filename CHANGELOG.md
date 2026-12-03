# Changelog

All notable changes are documented here. The project follows semantic versioning from 0.6.0 onward.

## [Unreleased]

### Planned

- Physical-device validation on Android 17
- Gesture sensitivity and timing profiles
- Import and export of gesture configuration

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
