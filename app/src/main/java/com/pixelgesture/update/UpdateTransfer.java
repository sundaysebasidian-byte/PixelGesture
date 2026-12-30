package com.pixelgesture.update;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.function.LongSupplier;

/** Bounded network transfer. One monotonic acceptance deadline includes every redirect and body read. */
final class UpdateTransfer {
    static final long MANIFEST_MILLIS = 25_000L, APK_MILLIS = 90_000L;
    private static final int MAX_REDIRECTS = 4;
    interface ConnectionFactory { HttpURLConnection open(URL url) throws IOException; }
    private final ConnectionFactory factory;
    private final LongSupplier clock;

    UpdateTransfer() {
        this(url -> (HttpURLConnection) url.openConnection(), System::nanoTime);
    }

    UpdateTransfer(ConnectionFactory factory, LongSupplier clock) { this.factory = factory; this.clock = clock; }

    long copy(String initial, OutputStream out, long limit, MessageDigest digest, long millis) throws IOException {
        if (millis <= 0 || millis > APK_MILLIS || limit <= 0 || limit > UpdateRelease.MAX_APK)
            throw new IOException("Invalid update budget");
        final long start = clock.getAsLong(), budget = millis * 1_000_000L;
        URL url = new URL(initial);
        for (int hops = 0; hops <= MAX_REDIRECTS; hops++) {
            remaining(start, budget, 6000);
            if (!UpdateRelease.allowedOrigin(url)) throw new IOException("Invalid update origin");
            HttpURLConnection request = factory.open(url);
            long completed = -1;
            try {
                request.setInstanceFollowRedirects(false);
                request.setConnectTimeout(remaining(start, budget, 6000));
                request.setReadTimeout(remaining(start, budget, 8000));
                request.setRequestProperty("Accept-Encoding", "identity");
                int status = request.getResponseCode();
                remaining(start, budget, 8000);
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = request.getHeaderField("Location");
                    if (location == null || location.isEmpty()) throw new IOException("Missing redirect");
                    url = new URL(url, location);
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK || request.getContentLengthLong() > limit)
                    throw new IOException("Update response rejected");
                long count = 0;
                byte[] buffer = new byte[8192];
                try (InputStream body = request.getInputStream()) {
                    for (;;) {
                        remaining(start, budget, 8000);
                        int n = body.read(buffer);
                        // A slow stream cannot repeatedly renew a complete operation's deadline.
                        remaining(start, budget, 8000);
                        if (n == -1) break;
                        if (n <= 0 || count > limit - n) throw new IOException("Update response too large or stalled");
                        count += n;
                        out.write(buffer, 0, n);
                        if (digest != null) digest.update(buffer, 0, n);
                    }
                }
                remaining(start, budget, 8000);
                completed = count;
            } finally {
                request.disconnect();
            }
            remaining(start, budget, 8000);
            if (completed >= 0) return completed;
        }
        throw new IOException("Too many update redirects");
    }

    private int remaining(long start, long budget, int capMillis) throws IOException {
        long elapsed = clock.getAsLong() - start;
        if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
        if (elapsed < 0 || elapsed >= budget) throw new IOException("Update time budget exceeded");
        // Clamp the platform socket's per-operation timeout before connecting.
        // A currently blocked platform IO can return later; no result is accepted after the budget.
        return (int) Math.min(capMillis, (budget - elapsed + 999_999L) / 1_000_000L);
    }
}
