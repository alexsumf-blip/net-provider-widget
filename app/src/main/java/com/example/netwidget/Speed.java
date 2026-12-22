package com.example.netwidget;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// Тест скорости одним соединением: Cloudflare или сервер LibreSpeed.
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

    private final String downloadUrl, uploadUrl;

    private Speed(String downloadUrl, String uploadUrl) {
        this.downloadUrl = downloadUrl;
        this.uploadUrl = uploadUrl;
    }

    static Speed cloudflare() {
        return new Speed("https://speed.cloudflare.com/__down?bytes=" + DOWN_LIMIT_MB * 1_000_000,
                "https://speed.cloudflare.com/__up");
    }

    // ckSize — сколько мегабайт отдать
    static Speed librespeed(String base, String download, String upload) {
        String query = (download.contains("?") ? "&" : "?") + "ckSize=" + DOWN_LIMIT_MB;
        return new Speed(base + download + query, base + upload);
    }

    // Мбит/с
    double download(Progress progress) throws IOException {
        HttpURLConnection h = open(downloadUrl);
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

    double upload(Progress progress) throws IOException {
        HttpURLConnection h = open(uploadUrl);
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

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(5000);
        h.setReadTimeout(5000);
        return h;
    }

    private static double mbps(long bytes, long nanos) {
        return bytes * 8000.0 / Math.max(nanos, 1);
    }
}
