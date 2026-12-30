package com.pixelgesture;

/** Explicit local touch-only profiles. Existing default and Android long-press delay remain exact. */
final class TouchProfile {
    static final String SHORTER = "shorter", STANDARD = "standard", LONGER = "longer";
    static final String SYSTEM = "system", RELAXED = "relaxed";
    static final String[] SENSITIVITY = {SHORTER, STANDARD, LONGER};
    static final String[] TIMING = {SYSTEM, RELAXED};

    private TouchProfile() {}

    static boolean validSensitivity(String value) { return AppConfig.contains(SENSITIVITY, value); }
    static boolean validTiming(String value) { return AppConfig.contains(TIMING, value); }

    static int sensitivityIndex(String value) {
        for (int i = 0; i < SENSITIVITY.length; i++) if (SENSITIVITY[i].equals(value)) return i;
        return 1;
    }

    static int timingIndex(String value) { return RELAXED.equals(value) ? 1 : 0; }

    static int swipeDp(String value) {
        if (SHORTER.equals(value)) return 42;
        if (LONGER.equals(value)) return 72;
        return 56;
    }

    static int betweenTaps(String value, int systemMillis) {
        // More time between taps never shortens the platform accessibility setting.
        return RELAXED.equals(value) && systemMillis <= Integer.MAX_VALUE - 150
                ? systemMillis + 150 : systemMillis;
    }
}
