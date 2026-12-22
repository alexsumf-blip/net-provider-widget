package com.example.netwidget;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// Тест скорости по серверам speed.cloudflare.com, одним соединением.
// Каждая половина длится до 8 секунд и ограничена по объёму.
class Speed {
    static final int DOWN_LIMIT_MB = 25, UP_LIMIT_MB = 10;
    private static final long TIME_LIMIT = 8_000_000_000L;

    // Доля пройденной половины теста, от 0 до 1
    interface Progress {
        void done(double part);
    }

    private static double part(long bytes, int limitMb, long nanos) {
        return Math.min(1, Math.max(bytes / (limitMb * 1e6), (double) nanos / TIME_LIMIT));
    }

    // Мбит/с
    static double download(Progress progress) throws IOException {
        HttpURLConnection h = open("__down?bytes=" + DOWN_LIMIT_MB * 1_000_000);
        try (InputStream in = h.getInputStream()) {
            byte[] buffer = new byte[32768];
            long total = 0, start = System.nanoTime();
            int read;
            while (System.nanoTime() - start < TIME_LIMIT && (read = in.read(buffer)) >= 0) {
                total += read;
                progress.done(part(total, DOWN_LIMIT_MB, System.nanoTime() - start));
            }
            return mbps(total, System.nanoTime() - start);
        } finally {
            h.disconnect();
        }
    }

    static double upload(Progress progress) throws IOException {
        HttpURLConnection h = open("__up");
        try {
            h.setDoOutput(true);
            h.setChunkedStreamingMode(32768);
            h.setRequestProperty("Content-Type", "application/octet-stream");
            byte[] buffer = new byte[32768];
            long total = 0, start = System.nanoTime();
            try (OutputStream out = h.getOutputStream()) {
                while (total < UP_LIMIT_MB * 1_000_000L && System.nanoTime() - start < TIME_LIMIT) {
                    out.write(buffer);
                    total += buffer.length;
                    progress.done(part(total, UP_LIMIT_MB, System.nanoTime() - start));
                }
            }
            // Ответ приходит, когда сервер получил всё
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            return mbps(total, System.nanoTime() - start);
        } finally {
            h.disconnect();
        }
    }

    private static HttpURLConnection open(String path) throws IOException {
        HttpURLConnection h = (HttpURLConnection)
                new URL("https://speed.cloudflare.com/" + path).openConnection();
        h.setConnectTimeout(5000);
        h.setReadTimeout(5000);
        return h;
    }

    private static double mbps(long bytes, long nanos) {
        return bytes * 8000.0 / Math.max(nanos, 1);
    }
}
