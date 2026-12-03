package com.pixelgesture.update;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Properties;

final class UpdateClient {
    private static final int MANIFEST_LIMIT = 4096;
    private static final int MAX_REDIRECTS = 4;
    private static final String MANIFEST =
            "https://sundaysebasidian-byte.github.io/PixelGesture/update.properties";

    static UpdateRelease check(Context context) throws IOException {
        ByteArrayOutputStream manifest = new ByteArrayOutputStream();
        copyFrom(MANIFEST, manifest, MANIFEST_LIMIT, null);
        Properties p = new Properties();
        p.load(new ByteArrayInputStream(manifest.toByteArray()));
        return UpdateRelease.parse(p, context.getPackageName());
    }

    static File download(Context context, UpdateRelease release, long installed)
            throws IOException {
        if (!release.newerThan(installed)) throw new IOException("Not an upgrade");
        File directory = cachedApk(context, release).getParentFile();
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("No update cache");
        File temporary = File.createTempFile("candidate-", ".apk", directory);
        try {
            MessageDigest digest = sha256();
            long actualSize;
            try (OutputStream out = new FileOutputStream(temporary)) {
                actualSize = copyFrom(release.downloadUrl(), out, release.size, digest);
            }
            if (actualSize != release.size || !hex(digest.digest()).equals(release.sha256)) {
                throw new IOException("APK checksum mismatch");
            }
            verifyApk(context, temporary, release.versionCode);
            File published = cachedApk(context, release);
            if (!temporary.renameTo(published)) throw new IOException("Cannot keep verified APK");
            return published;
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    static File cachedApk(Context context, UpdateRelease release) {
        return new File(context.getCacheDir(), "verified-updates/" + release.fileName());
    }

    static void verifyCachedApk(Context context, UpdateRelease release) throws IOException {
        File file = cachedApk(context, release);
        if (!file.isFile() || file.length() != release.size) {
            throw new IOException("Verified APK is missing");
        }
        MessageDigest digest = sha256();
        long total = 0;
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1;) {
                total += n;
                if (total > release.size) throw new IOException("APK grew");
                digest.update(buffer, 0, n);
            }
        }
        if (total != release.size || !hex(digest.digest()).equals(release.sha256)) {
            throw new IOException("APK checksum mismatch");
        }
        verifyApk(context, file, release.versionCode);
    }

    static void verifyApk(Context context, File file, long expectedCode) throws IOException {
        PackageManager manager = context.getPackageManager();
        try {
            int flags = PackageManager.GET_SIGNING_CERTIFICATES;
            PackageInfo installed = manager.getPackageInfo(context.getPackageName(), flags);
            PackageInfo pending = manager.getPackageArchiveInfo(file.getAbsolutePath(), flags);
            if (pending == null || pending.signingInfo == null || installed.signingInfo == null
                    || !context.getPackageName().equals(pending.packageName)
                    || pending.getLongVersionCode() != expectedCode
                    || expectedCode <= installed.getLongVersionCode()
                    || !sameSigners(installed.signingInfo.getApkContentsSigners(),
                                    pending.signingInfo.getApkContentsSigners())) {
                throw new IOException("Invalid package, release version or signing identity");
            }
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException("Cannot identify installed build", e);
        }
    }

    private static boolean sameSigners(Signature[] a, Signature[] b) {
        return a != null && b != null && a.length > 0 && a.length == b.length
                && Arrays.asList(a).containsAll(Arrays.asList(b))
                && Arrays.asList(b).containsAll(Arrays.asList(a));
    }

    private static long copyFrom(String initial, OutputStream out, long limit, MessageDigest digest)
            throws IOException {
        URL url = new URL(initial);
        for (int hops = 0; hops <= MAX_REDIRECTS; hops++) {
            if (!UpdateRelease.allowedOrigin(url)) throw new IOException("Invalid update origin");
            HttpURLConnection request = (HttpURLConnection) url.openConnection();
            request.setInstanceFollowRedirects(false);
            request.setConnectTimeout(6000);
            request.setReadTimeout(8000);
            request.setRequestProperty("Accept-Encoding", "identity");
            try {
                int status = request.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = request.getHeaderField("Location");
                    if (location == null || location.isEmpty()) throw new IOException("Missing redirect");
                    url = new URL(url, location);
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK || request.getContentLengthLong() > limit) {
                    throw new IOException("Update response rejected");
                }
                long count = 0;
                byte[] buffer = new byte[8192];
                try (InputStream body = request.getInputStream()) {
                    for (int n; (n = body.read(buffer)) != -1;) {
                        if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                        count += n;
                        if (count > limit) throw new IOException("Update response too large");
                        out.write(buffer, 0, n);
                        if (digest != null) digest.update(buffer, 0, n);
                    }
                }
                return count;
            } finally {
                request.disconnect();
            }
        }
        throw new IOException("Too many update redirects");
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            out[2 * i] = digits[(bytes[i] & 0xff) >>> 4];
            out[2 * i + 1] = digits[bytes[i] & 15];
        }
        return new String(out);
    }
}
