package com.pixelgesture.update;

import java.net.URL;
import java.util.Locale;
import java.util.Properties;

/** Closed manifest schema; the APK URL is derived, never executed from an arbitrary URL. */
final class UpdateRelease {
    static final long MAX_APK = 32L * 1024 * 1024;
    static final String OWNER_REPO = "sundaysebasidian-byte/PixelGesture";
    final String version, sha256;
    final long versionCode, size;

    private UpdateRelease(String version, long versionCode, long size, String sha256) {
        this.version = version;
        this.versionCode = versionCode;
        this.size = size;
        this.sha256 = sha256;
    }

    static UpdateRelease parse(Properties p, String expectedPackage) {
        String version = p.getProperty("version", "");
        String code = p.getProperty("versionCode", "");
        String size = p.getProperty("size", "");
        String digest = p.getProperty("sha256", "");
        if (!"1".equals(p.getProperty("schema"))
                || !expectedPackage.equals(p.getProperty("package"))
                || !version.matches("(0|[1-9][0-9]{0,5})(\\.(0|[1-9][0-9]{0,5})){2}")
                || !code.matches("[1-9][0-9]{0,9}") || !size.matches("[1-9][0-9]{0,8}")
                || !digest.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("Invalid update manifest");
        }
        long parsedCode = Long.parseLong(code);
        long parsedSize = Long.parseLong(size);
        if (parsedCode > 2_100_000_000 || parsedSize > MAX_APK) {
            throw new IllegalArgumentException("Update exceeds limits");
        }
        return new UpdateRelease(version, parsedCode, parsedSize, digest.toLowerCase(Locale.ROOT));
    }

    boolean newerThan(long installed) {
        return versionCode > installed;
    }

    String fileName() {
        return versionCode + "-" + sha256 + ".apk";
    }

    String downloadUrl() {
        return "https://github.com/" + OWNER_REPO + "/releases/download/v" + version
                + "/Pixel-Gesture-" + version + ".apk";
    }

    static boolean allowedOrigin(URL url) {
        String host = url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && ("github.com".equalsIgnoreCase(host)
                    || "release-assets.githubusercontent.com".equalsIgnoreCase(host)
                    || "sundaysebasidian-byte.github.io".equalsIgnoreCase(host));
    }
}
