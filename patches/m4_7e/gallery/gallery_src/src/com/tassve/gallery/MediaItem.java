package com.tassve.gallery;

import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.util.Locale;

/**
 * Lightweight immutable-ish record representing one photo or video item.
 */
final class MediaItem {
    long id;
    String path;
    String origPath; // non-null when inside Trash
    String name;
    String folderName;
    String folderPath;
    String mimeType;
    long dateTaken; // millis
    long size;
    long durationMs;
    int width;
    int height;
    boolean isVideo;
    boolean isTrashed;
    boolean isFavorite;

    Uri contentUri() {
        if (id > 0 && !isTrashed) {
            return Uri.withAppendedPath(
                    isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    String.valueOf(id));
        }
        return Uri.fromFile(new File(path));
    }

    String thumbKey(int px) {
        return path + "@" + px + "@" + (size & 0xFFFFF);
    }

    static String formatDuration(long ms) {
        if (ms <= 0) return "0:00";
        long sec = Math.round(ms / 1000.0);
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
