package com.pixelgesture.update;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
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

    private static final Set<String> FIELDS = new HashSet<>(Arrays.asList(
            "schema", "package", "version", "versionCode", "size", "sha256"));

    static UpdateRelease parseManifest(byte[] bytes, String expectedPackage) throws IOException {
        if (bytes.length == 0 || bytes.length > 4096) throw new IOException("Invalid manifest size");
        Properties p = new Properties() {
            @Override public synchronized Object put(Object key, Object value) {
                if (containsKey(key)) throw new IllegalArgumentException("Duplicate manifest field");
                return super.put(key, value);
            }
        };
        p.load(new ByteArrayInputStream(bytes));
        return parse(p, expectedPackage);
    }

    static UpdateRelease parse(Properties p, String expectedPackage) {
        if (!p.keySet().equals(FIELDS)) throw new IllegalArgumentException("Unknown or missing manifest field");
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

    boolean sameIdentity(UpdateRelease other) {
        return other != null && versionCode == other.versionCode && size == other.size
                && version.equals(other.version) && sha256.equals(other.sha256);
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
