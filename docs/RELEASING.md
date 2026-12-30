# Release process

Release signing is intentionally separate from source control and CI pull-request builds.

1. Confirm `versionCode`, `versionName`, and `CHANGELOG.md`.
2. Run the complete verification suite from a clean checkout.
3. Build the release APK.
4. Sign locally with the protected production keystore, or use a protected GitHub environment whose secrets are unavailable to pull requests.
5. Verify APK alignment, signature, package name, version, permissions, and launchable activity.
6. For the first Next release, verify that it installs alongside 0.6.x without changing legacy settings. For later Next releases, install over the previous Next production release and confirm preferences remain intact.
7. Compute SHA-256 for the final signed APK.
8. Create an annotated tag such as `v0.6.0` from the exact release commit.
9. Create a GitHub Release and attach the signed APK plus checksum. Do not commit APKs to the repository.

The production keystore must be backed up securely outside the repository. Losing it prevents compatible direct updates; exposing it allows unauthorized builds to impersonate official releases.


## Update feed and release history

- Version 0.7.0 is the first Pixel Gesture Next release (`com.pixelgesture.next`).
  It intentionally coexists with 0.6.x (`com.pixelgesture`) because the legacy
  signer is unavailable. Nothing should remove or overwrite the legacy package.
  Use the dedicated Next production APK key for every later Next release, not a
  Mac Developer ID or debug key.
- Once the signed APK and checksum are public and verified, publish the matching
  stable version to `docs/site/update.properties` and add the shipped changes to
  `docs/site/index.html`. Do not include drafts, prereleases or unshipped PRs.
- The manifest records package, version, Android version code, exact byte size
  and SHA-256. The app independently checks the APK package, version and installed
  signing identity before giving the APK to Android's normal package installer.
- Automatic checking is opt-in, checks only when the settings app opens or returns to the foreground, and
  never installs in the background. Leave installation under Android's user confirmation.
- Verify public GitHub release asset, manifest and Pages URLs separately after
  deployment. A Pages update alone must never signal an unavailable or unsigned APK.
