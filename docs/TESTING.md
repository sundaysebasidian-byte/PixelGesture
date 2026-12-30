# Testing

## Automated checks

Run the complete local verification suite:

```bash
./gradlew verifyTranslations testDebugUnitTest lintDebug assembleDebug assembleRelease
```

`verifyTranslations` requires identical resource keys in English and Simplified Chinese and rejects hard-coded Chinese text in Java. Unit tests verify catalog uniqueness, action coverage, safe defaults, and preference-key mapping. CI runs the same checks for pushes and pull requests.

## Physical-device matrix

Gesture and accessibility behavior cannot be fully validated by JVM tests. For any release, test at minimum:

- Service enable, actual connection versus configured-but-disconnected status, disable, superseded stale service callbacks and exact window retirement, unbind/reconnect, process restart, and master pause
- Gesture navigation and three-button navigation where available
- Portrait, landscape, lock/unlock, and configuration changes
- All enabled edge families, top corners, double/triple conflict, long press, all three swipe-distance profiles and relaxed tap timing (system long press unchanged)
- Volume double press, long press, chord, and interruption cleanup
- Shake registration, trigger cooldown, and disabled-state battery behavior
- App picker loading, duplicate labels, app launch, and uninstalled-app fallback
- English default, switching both directions, process restart, and all expanded sections
- Export to and import from a chosen disposable document; cancel, malformed file, rotation during provider I/O and preview, canceled/late provider results and retry after actual return, all active shortcut/target details, exact restoration of 36 bindings/tuning, unchanged master/language/service/update permissions
- Real in-app practice with accessibility enabled: inward strokes in left/right virtual zones, unconfigured bottom zone does not report a gesture, exact preferences and system service state remain unchanged; close normally. Check paused/retired practice callbacks, reduced-motion and actual screenshots.
- Update rotation/single-flight, foreground return with opt-in, offline failure and auto-check backoff, truthful checking/download/verification state, exact stale permission/candidate rejection, verified cached cancel/re-open/install and original-certificate check
- Upgrade over the previous signed release without losing bindings

Record device model, Android build, navigation mode, test result, and battery observations in release notes. Android 17 must be validated on a physical Pixel 8 before claiming full compatibility.
