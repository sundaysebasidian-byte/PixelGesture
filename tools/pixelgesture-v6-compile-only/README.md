# PixelGesture V6 source-only verification

One ordinary official GitHub Ubuntu job checks the frozen V6 matcher and instrumentation source on JDK 17 with exact Android SDK 37 / D8. The instrumentation remains explicitly **unbound**. The job creates no APK or signing key, never obtains Google/OIDC permissions, never reads the private draft, never creates a device or matrix, and never publishes a release. Synthetic matcher assertions are not device evidence. The existing signed 0.7.0 and undelivered 0.7.1 draft remain untouched.
