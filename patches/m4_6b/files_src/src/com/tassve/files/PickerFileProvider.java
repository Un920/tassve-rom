package com.tassve.files;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/**
 * Lean pure-API-19 ContentProvider for TassVE File Picker.
 * Serves content://com.tassve.files.provider/storage/<rel> with temporary
 * grantUriPermissions so Contacts, Wallpaper Picker, and 3rd-party apps can
 * open picked/created files without SecurityException.
 */
public final class PickerFileProvider extends ContentProvider {
    static final String AUTHORITY = "com.tassve.files.provider";
    private static final String SEGMENT_STORAGE = "storage";

    private static File primaryRoot() {
        File ext = Environment.getExternalStorageDirectory();
        if (ext == null || !ext.exists()) ext = new File("/sdcard");
        try {
            return ext.getCanonicalFile();
        } catch (IOException e) {
            return ext;
        }
    }

    static Uri uriForFile(File file) {
        if (file == null) return null;
        File root = primaryRoot();
        try {
            File canon = file.getCanonicalFile();
            String rootPath = root.getPath();
            String filePath = canon.getPath();
            if (filePath.equals(rootPath)) {
                return new Uri.Builder().scheme("content").authority(AUTHORITY)
                        .appendPath(SEGMENT_STORAGE).build();
            }
            if (filePath.startsWith(rootPath + "/")) {
                String rel = filePath.substring(rootPath.length() + 1);
                Uri.Builder b = new Uri.Builder().scheme("content").authority(AUTHORITY)
                        .appendPath(SEGMENT_STORAGE);
                for (String seg : rel.split("/")) {
                    if (seg.length() > 0) b.appendPath(seg);
                }
                return b.build();
            }
        } catch (IOException ignored) {}
        return Uri.fromFile(file);
    }

    static String mimeForName(String name) {
        if (name == null) return "application/octet-stream";
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toLowerCase(Locale.US);
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null) return m;
            if ("md".equals(ext)) return "text/markdown";
            if ("json".equals(ext)) return "application/json";
            if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        }
        return "application/octet-stream";
    }

    private File resolveFile(Uri uri) throws FileNotFoundException {
        if (uri == null || !AUTHORITY.equals(uri.getAuthority())) {
            throw new FileNotFoundException("Invalid authority");
        }
        String path = uri.getPath();
        if (path == null || !path.startsWith("/" + SEGMENT_STORAGE + "/")) {
            throw new FileNotFoundException("Unsupported path: " + path);
        }
        String rel = path.substring(SEGMENT_STORAGE.length() + 2);
        if (rel.contains("..")) {
            throw new FileNotFoundException("Traversal rejected");
        }
        File root = primaryRoot();
        File target = new File(root, rel);
        try {
            File canon = target.getCanonicalFile();
            if (!canon.getPath().startsWith(root.getPath() + "/") && !canon.getPath().equals(root.getPath())) {
                throw new FileNotFoundException("Outside root");
            }
            return canon;
        } catch (IOException e) {
            throw new FileNotFoundException("Canonicalize failed: " + e.getMessage());
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f;
        try {
            f = resolveFile(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        if (projection == null || projection.length == 0) {
            projection = new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, "_data" };
        }
        MatrixCursor mc = new MatrixCursor(projection, 1);
        Object[] row = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            if (OpenableColumns.DISPLAY_NAME.equals(col)) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(col)) row[i] = f.exists() ? Long.valueOf(f.length()) : Long.valueOf(0L);
            else if ("_data".equals(col)) row[i] = f.getAbsolutePath();
            else if ("mime_type".equals(col)) row[i] = mimeForName(f.getName());
            else row[i] = null;
        }
        mc.addRow(row);
        return mc;
    }

    @Override
    public String getType(Uri uri) {
        try {
            return mimeForName(resolveFile(uri).getName());
        } catch (FileNotFoundException e) {
            return "application/octet-stream";
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolveFile(uri);
        int pfdMode = parseMode(mode);
        if ((pfdMode & ParcelFileDescriptor.MODE_CREATE) != 0) {
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (!f.exists()) {
                try {
                    f.createNewFile();
                } catch (IOException e) {
                    throw new FileNotFoundException("Create failed: " + e.getMessage());
                }
            }
        }
        return ParcelFileDescriptor.open(f, pfdMode);
    }

    private static int parseMode(String mode) {
        if (mode == null || "r".equals(mode)) return ParcelFileDescriptor.MODE_READ_ONLY;
        if ("w".equals(mode) || "wt".equals(mode)) {
            return ParcelFileDescriptor.MODE_WRITE_ONLY
                    | ParcelFileDescriptor.MODE_CREATE
                    | ParcelFileDescriptor.MODE_TRUNCATE;
        }
        if ("wa".equals(mode)) {
            return ParcelFileDescriptor.MODE_WRITE_ONLY
                    | ParcelFileDescriptor.MODE_CREATE
                    | ParcelFileDescriptor.MODE_APPEND;
        }
        if ("rw".equals(mode)) {
            return ParcelFileDescriptor.MODE_READ_WRITE
                    | ParcelFileDescriptor.MODE_CREATE;
        }
        if ("rwt".equals(mode)) {
            return ParcelFileDescriptor.MODE_READ_WRITE
                    | ParcelFileDescriptor.MODE_CREATE
                    | ParcelFileDescriptor.MODE_TRUNCATE;
        }
        return ParcelFileDescriptor.MODE_READ_ONLY;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("insert not supported");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("delete not supported");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("update not supported");
    }
}
