package com.brouken.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MediaProbeHelper {

    public static class MediaMeta {
        public final Bitmap thumb;
        public final String sizeText;
        public final String durationText;
        public final String badgeText;

        public MediaMeta(Bitmap thumb, String sizeText, String durationText, String badgeText) {
            this.thumb = thumb;
            this.sizeText = sizeText;
            this.durationText = durationText;
            this.badgeText = badgeText;
        }

        public String buildSubline() {
            StringBuilder sb = new StringBuilder();
            if (sizeText != null && !sizeText.isEmpty()) sb.append(sizeText);
            if (durationText != null && !durationText.isEmpty()) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append(durationText);
            }
            if (badgeText != null && !badgeText.isEmpty()) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append(badgeText);
            }
            return sb.toString();
        }
    }

    public interface Callback {
        void onResult(String key, MediaMeta meta);
    }

    private static final LruCache<String, MediaMeta> MEM_CACHE = new LruCache<>(120);
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static MediaMeta getCached(String url) {
        if (url == null) return null;
        return MEM_CACHE.get(url);
    }

    public static void loadAsync(Context ctx, String url, String rawTitle, long knownBytes, Callback cb) {
        if (url == null || url.isEmpty()) return;
        MediaMeta cached = MEM_CACHE.get(url);
        if (cached != null) {
            cb.onResult(url, cached);
            return;
        }
        if (!IN_FLIGHT.add(url)) return;

        final Context appCtx = ctx.getApplicationContext();
        POOL.execute(() -> {
            try {
                String badges = extractQuickBadges(rawTitle);
                String sizeStr = knownBytes > 0 ? formatBytes(knownBytes) : "";
                String durStr = "";
                Bitmap bmp = loadDiskThumb(appCtx, url);

                String lower = url.toLowerCase(Locale.US);
                boolean isHttpOrFile = lower.startsWith("http://") || lower.startsWith("https://")
                        || lower.startsWith("file://") || lower.startsWith("content://") || lower.startsWith("/");

                if (isHttpOrFile) {
                    if (sizeStr.isEmpty() && (lower.startsWith("http://") || lower.startsWith("https://"))) {
                        long remoteLen = fetchHttpContentLength(url);
                        if (remoteLen > 0) sizeStr = formatBytes(remoteLen);
                    }
                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                    try {
                        if (lower.startsWith("http://") || lower.startsWith("https://")) {
                            mmr.setDataSource(url, new HashMap<>());
                        } else if (lower.startsWith("content://")) {
                            mmr.setDataSource(appCtx, Uri.parse(url));
                        } else {
                            mmr.setDataSource(url.replace("file://", ""));
                        }
                        String durMsStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                        long durMs = durMsStr != null ? Long.parseLong(durMsStr) : 0L;
                        if (durMs > 0) durStr = formatDuration(durMs);

                        if (bmp == null) {
                            long seekUs = durMs > 20000 ? Math.min(durMs * 150L, 90_000_000L) : 2_000_000L;
                            Bitmap raw = mmr.getFrameAtTime(seekUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            if (raw != null && isMostlyBlack(raw) && durMs > 60000) {
                                raw.recycle();
                                raw = mmr.getFrameAtTime(Math.min(durMs * 350L, 240_000_000L),
                                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            }
                            if (raw != null && !isMostlyBlack(raw)) {
                                bmp = scaleThumb(raw, 320, 180);
                                if (bmp != raw) raw.recycle();
                                saveDiskThumb(appCtx, url, bmp);
                            } else if (raw != null) {
                                raw.recycle();
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        try { mmr.release(); } catch (Exception ignored) {}
                    }
                } else if (lower.startsWith("ftp://") || lower.startsWith("smb://") || lower.startsWith("smb1://")) {
                    // Fast header-only size check for FTP/SMB without stalling playback bandwidth
                    long streamBytes = probeLanStreamSize(url);
                    if (streamBytes > 0 && sizeStr.isEmpty()) {
                        sizeStr = formatBytes(streamBytes);
                    }
                }

                MediaMeta meta = new MediaMeta(bmp, sizeStr, durStr, badges);
                MEM_CACHE.put(url, meta);
                MAIN.post(() -> cb.onResult(url, meta));
            } finally {
                IN_FLIGHT.remove(url);
            }
        });
    }

    private static long fetchHttpContentLength(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            long len = conn.getContentLengthLong();
            return len > 0 ? len : -1L;
        } catch (Exception e) {
            return -1L;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static long probeLanStreamSize(String urlStr) {
        try {
            androidx.media3.datasource.DataSpec spec = new androidx.media3.datasource.DataSpec(Uri.parse(urlStr));
            if (urlStr.startsWith("ftp://")) {
                FtpDataSource ds = new FtpDataSource();
                long len = ds.open(spec);
                ds.close();
                return len;
            } else {
                SmbDataSource ds = new SmbDataSource();
                long len = ds.open(spec);
                ds.close();
                return len;
            }
        } catch (Exception e) {
            return -1L;
        }
    }

    private static String extractQuickBadges(String title) {
        if (title == null) return "";
        String u = title.toUpperCase(Locale.US);
        StringBuilder b = new StringBuilder();
        if (u.contains("2160P") || u.contains("4K")) b.append("4K");
        else if (u.contains("1080P")) b.append("1080p");
        else if (u.contains("720P")) b.append("720p");

        if (u.contains("HEVC") || u.contains("X265") || u.contains("H265") || u.contains("H.265")) {
            if (b.length() > 0) b.append(" • ");
            b.append("HEVC");
        } else if (u.contains("AV1")) {
            if (b.length() > 0) b.append(" • ");
            b.append("AV1");
        }
        if (u.contains("HDR10+")) {
            if (b.length() > 0) b.append(" • ");
            b.append("HDR10+");
        } else if (!u.contains("HDRIP") && java.util.regex.Pattern.compile("(?<![A-Z])(HDR10|HDR|DV|DOLBY[ ._-]?VISION)(?![A-Z])").matcher(u).find()) {
            if (b.length() > 0) b.append(" • ");
            b.append("HDR");
        }
        if (u.contains("5.1") || u.contains("DDP5") || u.contains("EAC3")) {
            if (b.length() > 0) b.append(" • ");
            b.append("5.1");
        }
        return b.toString();
    }

    private static boolean isMostlyBlack(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (w <= 0 || h <= 0) return true;
        int dark = 0, total = 0;
        for (int y = h / 4; y < (h * 3) / 4; y += Math.max(1, h / 10)) {
            for (int x = w / 4; x < (w * 3) / 4; x += Math.max(1, w / 10)) {
                int p = bmp.getPixel(x, y);
                int lum = (android.graphics.Color.red(p) + android.graphics.Color.green(p) + android.graphics.Color.blue(p)) / 3;
                if (lum < 20) dark++;
                total++;
            }
        }
        return total > 0 && (dark * 100 / total) >= 85;
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "";
        double kb = bytes / 1024.0;
        double mb = kb / 1024.0;
        double gb = mb / 1024.0;
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb);
        if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.0f KB", kb);
    }

    public static String formatDuration(long ms) {
        if (ms <= 0) return "";
        long totalSec = ms / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static Bitmap scaleThumb(Bitmap src, int targetW, int targetH) {
        return Bitmap.createScaledBitmap(src, targetW, targetH, true);
    }

    private static File thumbFile(Context ctx, String key) {
        File dir = new File(ctx.getCacheDir(), "thumbs");
        if (!dir.exists()) dir.mkdirs();
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] dig = md.digest(key.getBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : dig) hex.append(String.format("%02x", b));
            return new File(dir, hex + ".jpg");
        } catch (Exception e) {
            return new File(dir, Math.abs(key.hashCode()) + ".jpg");
        }
    }

    private static Bitmap loadDiskThumb(Context ctx, String key) {
        File f = thumbFile(ctx, key);
        if (!f.exists() || f.length() == 0) return null;
        return BitmapFactory.decodeFile(f.getAbsolutePath());
    }

    private static void saveDiskThumb(Context ctx, String key, Bitmap bmp) {
        File f = thumbFile(ctx, key);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
        } catch (Exception ignored) {
        }
    }
}
