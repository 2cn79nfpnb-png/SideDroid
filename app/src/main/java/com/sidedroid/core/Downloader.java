package com.sidedroid.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Plain HTTP download into cache/store, with a percent callback for the row UI. */
public final class Downloader {

    public interface Progress {
        /** {@code percent} is 0..100; {@code total} may be -1 when the server hides length. */
        void onProgress(int percent, long done, long total);
    }

    private Downloader() {}

    public static File target(String fileName, int number) {
        File dir = Core.storeDir("store");
        String safe = fileName == null || fileName.isEmpty() ? "app.ipa" : fileName;
        return new File(dir, String.format("%02d-%s", number, safe));
    }

    /** Blocking; call from the worker thread. Returns the finished file. */
    public static File download(String url, File target, Progress progress, long expectedSize) throws Exception {
        if (target.exists() && target.length() > 0) {
            if (expectedSize <= 0 || target.length() == expectedSize) {
                if (progress != null) progress.onProgress(100, target.length(), expectedSize > 0 ? expectedSize : target.length());
                return target;
            }
        }
        File part = new File(target.getAbsolutePath() + ".part");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "SideDroid/0.0.0");
        try {
            int code = conn.getResponseCode();
            if (code / 100 != 2) throw new java.io.IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            File parent = part.getParentFile();
            if (parent != null) {
                parent.mkdirs();
                if (!parent.isDirectory()) {
                    throw new java.io.IOException("无法创建目录：" + parent.getAbsolutePath());
                }
            }
            long done = 0L;
            int lastPercent = -1;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[128 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (progress != null) {
                        int percent = total > 0 ? (int) (done * 100 / total) : -1;
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            progress.onProgress(percent, done, total);
                        }
                    }
                }
            }
            if (total > 0 && done != total) {
                part.delete();
                throw new java.io.IOException("incomplete");
            }
            if (!part.renameTo(target)) throw new java.io.IOException("落盘失败");
            return target;
        } catch (Exception e) {
            part.delete();
            throw e;
        } finally {
            conn.disconnect();
        }
    }
}
