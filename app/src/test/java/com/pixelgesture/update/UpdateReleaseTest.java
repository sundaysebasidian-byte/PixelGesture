package com.pixelgesture.update;

import java.net.URL;
import java.util.Properties;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateReleaseTest {
    private Properties fixture() {
        Properties p = new Properties();
        p.setProperty("schema", "1");
        p.setProperty("package", "com.pixelgesture.next");
        p.setProperty("version", "0.6.0");
        p.setProperty("versionCode", "7");
        p.setProperty("size", "57979");
        p.setProperty("sha256", "b52cbaa3be9a4f7529dbfa897646bdaaeb4ea0a321b358a04da41ac1ea99885c");
        return p;
    }

    @Test public void parsesOnlyAForwardStableVersion() {
        UpdateRelease release = UpdateRelease.parse(fixture(), "com.pixelgesture.next");
        assertTrue(release.newerThan(6));
        assertFalse(release.newerThan(7));
        assertFalse(release.newerThan(8));
        assertEquals(57979L, release.size);
        assertEquals("https://github.com/sundaysebasidian-byte/PixelGesture/releases/download/"
                + "v0.6.0/Pixel-Gesture-0.6.0.apk", release.downloadUrl());
    }

    private void rejects(String key, String value) {
        Properties p = fixture();
        p.setProperty(key, value);
        assertThrows(IllegalArgumentException.class, () -> UpdateRelease.parse(p, "com.pixelgesture.next"));
    }

    @Test public void rejectsUnknownManifestOrWrongApplication() {
        rejects("schema", "2");
        rejects("package", "com.other");
        rejects("package", "com.pixelgesture");
    }

    @Test public void rejectsWrongBoundsOrBadDigest() {
        rejects("size", "33554433");
        rejects("size", "0");
        rejects("versionCode", "2147483647");
        rejects("versionCode", "-1");
        rejects("sha256", "not-a-digest");
    }

    @Test public void refusesNonStableOrNonCanonicalVersions() {
        rejects("version", "0.7.0-rc1");
        rejects("version", "0.7");
        rejects("version", "00.7.0");
    }

    @Test public void restrictsHttpsOrigins() throws Exception {
        assertTrue(UpdateRelease.allowedOrigin(new URL("https://github.com/")));
        assertTrue(UpdateRelease.allowedOrigin(new URL("https://release-assets.githubusercontent.com/")));
        assertTrue(UpdateRelease.allowedOrigin(new URL("https://sundaysebasidian-byte.github.io/")));
        assertFalse(UpdateRelease.allowedOrigin(new URL("http://github.com/")));
        assertFalse(UpdateRelease.allowedOrigin(new URL("https://github.com:8443/")));
        assertFalse(UpdateRelease.allowedOrigin(new URL("https://example.com/")));
    }
}
