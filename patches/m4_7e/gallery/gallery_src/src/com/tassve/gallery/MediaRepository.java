package com.tassve.gallery;

import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Queries MediaStore (+ lightweight fallback scan), builds Albums & date groups,
 * and performs Trash / Restore / Delete / Copy / Move / Share / Wallpaper ops.
 */
final class MediaRepository {
    static final String ALBUM_FAVORITES = "__favorites__";
    static final String ALBUM_TRASH = "__trash__";

    static final class Album {
        String id;
        String name;
        String path;
        int count;
        MediaItem cover;
        boolean virtual;
    }

    static List<MediaItem> loadAll(Context ctx, GalleryPrefs prefs) {
        Set<String> favs = prefs.favorites();
        Set<String> hidden = prefs.hiddenFolders();
        String trashRoot = GalleryPrefs.trashDir().getAbsolutePath();

        Map<String, MediaItem> byPath = new LinkedHashMap<String, MediaItem>();
        ContentResolver cr = ctx.getContentResolver();

        queryImages(cr, favs, hidden, trashRoot, byPath);
        queryVideos(cr, favs, hidden, trashRoot, byPath);

        // Lightweight fallback for unindexed files in standard media dirs
        File ext = Environment.getExternalStorageDirectory();
        String[] roots = {"DCIM", "Pictures", "Download", "Movies"};
        List<String> toScan = new ArrayList<String>();
        for (String r : roots) {
            scanDir(new File(ext, r), hidden, trashRoot, favs, byPath, toScan, 0);
        }
        if (!toScan.isEmpty()) {
            try {
                MediaScannerConnection.scanFile(ctx.getApplicationContext(),
                        toScan.toArray(new String[toScan.size()]), null, null);
            } catch (Throwable ignored) {}
        }

        List<MediaItem> out = new ArrayList<MediaItem>(byPath.values());
        sort(out, prefs.sortOrder());
        return out;
    }

    private static void queryImages(ContentResolver cr, Set<String> favs, Set<String> hidden,
                                    String trashRoot, Map<String, MediaItem> out) {
        Cursor c = null;
        try {
            String[] proj = {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DATA,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT
            };
            c = cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null, null);
            if (c == null) return;
            while (c.moveToNext()) {
                String path = c.getString(1);
                if (path == null || path.startsWith(trashRoot)) continue;
                File f = new File(path);
                if (!f.exists() || !f.isFile()) continue;
                String fp = f.getParent();
                if (fp != null && isHidden(fp, hidden)) continue;

                MediaItem it = new MediaItem();
                it.id = c.getLong(0);
                it.path = path;
                it.name = nonEmpty(c.getString(2), f.getName());
                it.folderPath = fp != null ? fp : "";
                it.folderName = f.getParentFile() != null ? f.getParentFile().getName() : "Media";
                it.mimeType = nonEmpty(c.getString(3), guessMime(path, false));
                long dt = c.getLong(4);
                long dm = c.getLong(5) * 1000L;
                it.dateTaken = dt > 0 ? dt : (dm > 0 ? dm : f.lastModified());
                long sz = c.getLong(6);
                it.size = sz > 0 ? sz : f.length();
                it.width = c.getInt(7);
                it.height = c.getInt(8);
                it.isVideo = false;
                it.isFavorite = favs.contains(path);
                out.put(path, it);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    private static void queryVideos(ContentResolver cr, Set<String> favs, Set<String> hidden,
                                    String trashRoot, Map<String, MediaItem> out) {
        Cursor c = null;
        try {
            String[] proj = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.DATE_TAKEN,
                    MediaStore.Video.Media.DATE_MODIFIED,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.RESOLUTION
            };
            c = cr.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, null);
            if (c == null) return;
            while (c.moveToNext()) {
                String path = c.getString(1);
                if (path == null || path.startsWith(trashRoot)) continue;
                File f = new File(path);
                if (!f.exists() || !f.isFile()) continue;
                String fp = f.getParent();
                if (fp != null && isHidden(fp, hidden)) continue;

                MediaItem it = new MediaItem();
                it.id = c.getLong(0);
                it.path = path;
                it.name = nonEmpty(c.getString(2), f.getName());
                it.folderPath = fp != null ? fp : "";
                it.folderName = f.getParentFile() != null ? f.getParentFile().getName() : "Videos";
                it.mimeType = nonEmpty(c.getString(3), guessMime(path, true));
                long dt = c.getLong(4);
                long dm = c.getLong(5) * 1000L;
                it.dateTaken = dt > 0 ? dt : (dm > 0 ? dm : f.lastModified());
                long sz = c.getLong(6);
                it.size = sz > 0 ? sz : f.length();
                it.durationMs = c.getLong(7);
                String res = c.getString(8);
                if (res != null && res.contains("x")) {
                    String[] parts = res.split("x");
                    try {
                        it.width = Integer.parseInt(parts[0].trim());
                        it.height = Integer.parseInt(parts[1].trim());
                    } catch (Throwable ignored) {}
                }
                it.isVideo = true;
                it.isFavorite = favs.contains(path);
                out.put(path, it);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    private static void scanDir(File dir, Set<String> hidden, String trashRoot,
                                Set<String> favs, Map<String, MediaItem> out,
                                List<String> toScan, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 2) return;
        String dp = dir.getAbsolutePath();
        if (dp.startsWith(trashRoot) || isHidden(dp, hidden)) return;
        if (new File(dir, ".nomedia").exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                scanDir(f, hidden, trashRoot, favs, out, toScan, depth + 1);
            } else {
                String p = f.getAbsolutePath();
                if (out.containsKey(p)) continue;
                int kind = classifyExt(f.getName());
                if (kind == 0) continue;
                boolean isVid = (kind == 2);
                MediaItem it = new MediaItem();
                it.path = p;
                it.name = f.getName();
                it.folderPath = dp;
                it.folderName = dir.getName();
                it.mimeType = guessMime(p, isVid);
                it.dateTaken = f.lastModified();
                it.size = f.length();
                it.isVideo = isVid;
                it.isFavorite = favs.contains(p);
                out.put(p, it);
                toScan.add(p);
            }
        }
    }

    private static int classifyExt(String name) {
        String l = name.toLowerCase(Locale.US);
        if (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp") || l.endsWith(".gif")) return 1;
        if (l.endsWith(".mp4") || l.endsWith(".3gp") || l.endsWith(".mkv") || l.endsWith(".webm")) return 2;
        return 0;
    }

    private static String guessMime(String path, boolean vid) {
        String l = path.toLowerCase(Locale.US);
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".webp")) return "image/webp";
        if (l.endsWith(".gif")) return "image/gif";
        if (l.endsWith(".3gp")) return "video/3gpp";
        if (l.endsWith(".mkv")) return "video/x-matroska";
        if (l.endsWith(".webm")) return "video/webm";
        return vid ? "video/mp4" : "image/jpeg";
    }

    private static String nonEmpty(String s, String def) {
        return (s != null && s.length() > 0) ? s : def;
    }

    private static boolean isHidden(String path, Set<String> hidden) {
        for (String h : hidden) {
            if (path.equals(h) || path.startsWith(h + "/")) return true;
        }
        return false;
    }

    static List<MediaItem> loadTrash(GalleryPrefs prefs) {
        List<MediaItem> out = new ArrayList<MediaItem>();
        for (GalleryPrefs.TrashEntry e : prefs.trashEntries()) {
            File tf = new File(e.trashPath);
            if (!tf.exists()) continue;
            File of = new File(e.origPath);
            MediaItem it = new MediaItem();
            it.path = e.trashPath;
            it.origPath = e.origPath;
            it.name = of.getName();
            it.folderName = "Trash";
            it.folderPath = tf.getParent();
            it.mimeType = guessMime(e.origPath, e.isVideo);
            it.dateTaken = e.dateTaken > 0 ? e.dateTaken : e.trashedAt;
            it.size = tf.length();
            it.durationMs = e.durationMs;
            it.width = e.width;
            it.height = e.height;
            it.isVideo = e.isVideo;
            it.isTrashed = true;
            out.add(it);
        }
        Collections.sort(out, new Comparator<MediaItem>() {
            @Override public int compare(MediaItem a, MediaItem b) {
                return Long.compare(b.dateTaken, a.dateTaken);
            }
        });
        return out;
    }

    static List<Album> buildAlbums(List<MediaItem> all, List<MediaItem> trash) {
        List<Album> out = new ArrayList<Album>();
        // Virtual: Favorites
        List<MediaItem> favList = new ArrayList<MediaItem>();
        for (MediaItem it : all) if (it.isFavorite) favList.add(it);
        Album fav = new Album();
        fav.id = ALBUM_FAVORITES;
        fav.name = "Favorites";
        fav.count = favList.size();
        fav.cover = favList.isEmpty() ? null : favList.get(0);
        fav.virtual = true;
        out.add(fav);

        // Real folder buckets
        Map<String, Album> buckets = new LinkedHashMap<String, Album>();
        for (MediaItem it : all) {
            Album a = buckets.get(it.folderPath);
            if (a == null) {
                a = new Album();
                a.id = it.folderPath;
                a.path = it.folderPath;
                a.name = it.folderName;
                a.cover = it;
                buckets.put(it.folderPath, a);
            }
            a.count++;
        }
        // Prioritize Camera, Screenshots, Download
        String[] prio = {"Camera", "Screenshots", "Download", "Downloads", "Pictures"};
        Set<String> added = new HashSet<String>();
        for (String p : prio) {
            for (Album a : buckets.values()) {
                if (!added.contains(a.id) && p.equalsIgnoreCase(a.name)) {
                    out.add(a);
                    added.add(a.id);
                }
            }
        }
        for (Album a : buckets.values()) {
            if (!added.contains(a.id)) out.add(a);
        }

        // Virtual: Trash
        Album tr = new Album();
        tr.id = ALBUM_TRASH;
        tr.name = "Trash";
        tr.count = trash.size();
        tr.cover = trash.isEmpty() ? null : trash.get(0);
        tr.virtual = true;
        out.add(tr);
        return out;
    }

    static void sort(List<MediaItem> list, final int order) {
        Collections.sort(list, new Comparator<MediaItem>() {
            @Override public int compare(MediaItem a, MediaItem b) {
                if (order == GalleryPrefs.SORT_OLDEST) return Long.compare(a.dateTaken, b.dateTaken);
                if (order == GalleryPrefs.SORT_NAME) return a.name.compareToIgnoreCase(b.name);
                if (order == GalleryPrefs.SORT_SIZE) return Long.compare(b.size, a.size);
                return Long.compare(b.dateTaken, a.dateTaken);
            }
        });
    }

    static String dateHeader(long millis) {
        Calendar now = Calendar.getInstance();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(millis);
        if (sameDay(now, cal)) return "Today";
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(now, cal)) return "Yesterday";
        Calendar cur = Calendar.getInstance();
        String fmt = (cur.get(Calendar.YEAR) == cal.get(Calendar.YEAR)) ? "EEE, MMM d" : "MMM d, yyyy";
        return new SimpleDateFormat(fmt, Locale.US).format(cal.getTime());
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    static List<String> availableFolders(List<MediaItem> all) {
        Set<String> seen = new HashSet<String>();
        List<String> out = new ArrayList<String>();
        File ext = Environment.getExternalStorageDirectory();
        String[] std = {"DCIM/Camera", "Pictures", "Pictures/Screenshots", "Download"};
        for (String s : std) {
            File f = new File(ext, s);
            String p = f.getAbsolutePath();
            if (seen.add(p)) out.add(p);
        }
        for (MediaItem it : all) {
            if (it.folderPath != null && it.folderPath.length() > 0 && seen.add(it.folderPath)) {
                out.add(it.folderPath);
            }
        }
        Collections.sort(out);
        return out;
    }

    static GalleryPrefs.TrashEntry moveToTrash(Context ctx, GalleryPrefs prefs, MediaItem item) {
        File src = new File(item.path);
        if (!src.exists()) return null;
        File dst = new File(GalleryPrefs.trashDir(), System.currentTimeMillis() + "_" + src.getName());
        if (!moveFile(src, dst)) return null;
        deleteFromMediaStore(ctx, item);
        GalleryPrefs.TrashEntry e = new GalleryPrefs.TrashEntry();
        e.trashPath = dst.getAbsolutePath();
        e.origPath = item.path;
        e.trashedAt = System.currentTimeMillis();
        e.isVideo = item.isVideo;
        e.durationMs = item.durationMs;
        e.width = item.width;
        e.height = item.height;
        e.dateTaken = item.dateTaken;
        List<GalleryPrefs.TrashEntry> list = prefs.trashEntries();
        list.add(e);
        prefs.saveTrashEntries(list);
        return e;
    }

    static boolean restoreFromTrash(Context ctx, GalleryPrefs prefs, String trashPath) {
        List<GalleryPrefs.TrashEntry> list = prefs.trashEntries();
        GalleryPrefs.TrashEntry target = null;
        for (GalleryPrefs.TrashEntry e : list) {
            if (e.trashPath.equals(trashPath)) { target = e; break; }
        }
        if (target == null) return false;
        File src = new File(target.trashPath);
        File dst = uniqueFile(new File(target.origPath));
        if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
        if (!moveFile(src, dst)) return false;
        list.remove(target);
        prefs.saveTrashEntries(list);
        MediaScannerConnection.scanFile(ctx.getApplicationContext(),
                new String[]{dst.getAbsolutePath()}, null, null);
        return true;
    }

    static boolean deletePermanently(Context ctx, GalleryPrefs prefs, MediaItem item) {
        File f = new File(item.path);
        boolean ok = !f.exists() || f.delete();
        if (item.isTrashed) {
            List<GalleryPrefs.TrashEntry> list = prefs.trashEntries();
            for (int i = list.size() - 1; i >= 0; i--) {
                if (list.get(i).trashPath.equals(item.path)) list.remove(i);
            }
            prefs.saveTrashEntries(list);
        } else {
            deleteFromMediaStore(ctx, item);
        }
        return ok;
    }

    static int emptyTrash(GalleryPrefs prefs) {
        List<GalleryPrefs.TrashEntry> list = prefs.trashEntries();
        int n = 0;
        for (GalleryPrefs.TrashEntry e : list) {
            File f = new File(e.trashPath);
            if (!f.exists() || f.delete()) n++;
        }
        prefs.saveTrashEntries(new ArrayList<GalleryPrefs.TrashEntry>());
        return n;
    }

    static boolean copyOrMove(Context ctx, MediaItem item, File destDir, boolean move) {
        if (!destDir.exists()) destDir.mkdirs();
        File src = new File(item.path);
        File dst = uniqueFile(new File(destDir, src.getName()));
        if (src.getAbsolutePath().equals(dst.getAbsolutePath())) return true;
        boolean ok = move ? moveFile(src, dst) : copyFile(src, dst);
        if (ok) {
            if (move) deleteFromMediaStore(ctx, item);
            MediaScannerConnection.scanFile(ctx.getApplicationContext(),
                    new String[]{dst.getAbsolutePath()}, null, null);
        }
        return ok;
    }

    private static void deleteFromMediaStore(Context ctx, MediaItem item) {
        try {
            Uri uri = item.isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            ctx.getContentResolver().delete(uri, MediaStore.MediaColumns.DATA + "=?",
                    new String[]{item.path});
        } catch (Throwable ignored) {}
    }

    private static boolean moveFile(File src, File dst) {
        if (src.renameTo(dst)) return true;
        if (copyFile(src, dst)) {
            src.delete();
            return true;
        }
        return false;
    }

    private static boolean copyFile(File src, File dst) {
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.flush();
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
            if (out != null) try { out.close(); } catch (Throwable ignored) {}
        }
    }

    static File uniqueFile(File target) {
        if (!target.exists()) return target;
        String name = target.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 999; i++) {
            File cand = new File(target.getParentFile(), base + "_" + i + ext);
            if (!cand.exists()) return cand;
        }
        return new File(target.getParentFile(), base + "_" + System.currentTimeMillis() + ext);
    }

    static void shareItems(Context ctx, List<MediaItem> items) {
        if (items.isEmpty()) return;
        try {
            Intent i;
            if (items.size() == 1) {
                MediaItem it = items.get(0);
                i = new Intent(Intent.ACTION_SEND);
                i.setType(it.mimeType != null ? it.mimeType : "image/*");
                i.putExtra(Intent.EXTRA_STREAM, it.contentUri());
            } else {
                ArrayList<Uri> uris = new ArrayList<Uri>();
                for (MediaItem it : items) uris.add(it.contentUri());
                i = new Intent(Intent.ACTION_SEND_MULTIPLE);
                i.setType("*/*");
                i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(Intent.createChooser(i, "Share"));
        } catch (Throwable ignored) {}
    }

    static boolean setWallpaper(Context ctx, MediaItem item) {
        try {
            Bitmap b = ThumbCache.decodeSampled(item.path, 480, 640, true);
            if (b == null) return false;
            WallpaperManager wm = WallpaperManager.getInstance(ctx);
            wm.setBitmap(b);
            b.recycle();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
