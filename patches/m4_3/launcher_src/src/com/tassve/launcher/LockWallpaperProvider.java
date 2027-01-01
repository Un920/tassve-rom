package com.tassve.launcher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Read-only ContentProvider exposing the saved custom lock screen wallpaper
 * (files/lock_wp.jpg) to Keyguard.apk and TassVESettings.apk.
 */
public final class LockWallpaperProvider extends ContentProvider {
    static final String AUTHORITY = "com.tassve.launcher.lockwp";
    static final String FILE_NAME = "lock_wp.jpg";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = new File(getContext().getFilesDir(), FILE_NAME);
        if (!f.exists()) {
            throw new FileNotFoundException("lock_wp.jpg not found");
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Cursor query(Uri uri, String[] proj, String sel, String[] selArgs, String sort) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String sel, String[] selArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String sel, String[] selArgs) {
        return 0;
    }
}
