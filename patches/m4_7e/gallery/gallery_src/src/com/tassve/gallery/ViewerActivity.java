package com.tassve.gallery;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.util.Collections;

/**
 * External ACTION_VIEW image/* and video/* entry point wrapping MediaViewerView.
 */
public final class ViewerActivity extends Activity {
    private static final int REQ_EDIT = 401;

    private GalleryTheme mTheme;
    private GalleryPrefs mPrefs;
    private MediaViewerView mViewer;
    private MediaItem mItem;
    private boolean mReg = false;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            if (mViewer != null) mViewer.syncTheme();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new GalleryTheme(this);
        mPrefs = new GalleryPrefs(this);
        mItem = resolveUri(getIntent());
        if (mItem == null) {
            Toast.makeText(this, "Cannot open media", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        mViewer = new MediaViewerView(this, mTheme, mPrefs, new MediaViewerView.Callbacks() {
            @Override public void onClosed() { finish(); }
            @Override public void onDataChanged() {}
            @Override public void onEditRequested(MediaItem item) {
                Intent i = new Intent(ViewerActivity.this, PhotoEditorActivity.class);
                i.putExtra("path", item.path);
                startActivityForResult(i, REQ_EDIT);
            }
            @Override public void onDeleteRequested(final MediaItem item) {
                mTheme.showConfirm(ViewerActivity.this,
                        mPrefs.trashEnabled() ? "Move to Trash?" : "Delete permanently?",
                        item.name, mPrefs.trashEnabled() ? "Move" : "Delete", true, new Runnable() {
                            @Override public void run() {
                                if (mPrefs.trashEnabled()) MediaRepository.moveToTrash(ViewerActivity.this, mPrefs, item);
                                else MediaRepository.deletePermanently(ViewerActivity.this, mPrefs, item);
                                finish();
                            }
                        });
            }
            @Override public void onRestoreRequested(MediaItem item) { finish(); }
        });
        setContentView(mViewer);
        mViewer.open(Collections.singletonList(mItem), 0, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mThemeRx, new IntentFilter(GalleryTheme.ACTION_THEME));
            mReg = true;
        }
        mTheme.refresh(this, null);
        if (mViewer != null) mViewer.syncTheme();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mReg = false;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_EDIT && res == RESULT_OK && data != null) {
            String out = data.getStringExtra("saved_path");
            if (out != null && new File(out).exists()) {
                mItem.path = out;
                mItem.name = new File(out).getName();
                mItem.size = new File(out).length();
                mViewer.refreshCurrent();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (mViewer != null && mViewer.isSheetOpen()) mViewer.hideInfoSheet();
        else finish();
    }

    private MediaItem resolveUri(Intent intent) {
        if (intent == null || intent.getData() == null) return null;
        Uri uri = intent.getData();
        String path = null;
        if ("file".equals(uri.getScheme())) {
            path = uri.getPath();
        } else if ("content".equals(uri.getScheme())) {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri,
                        new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
                if (c != null && c.moveToFirst()) path = c.getString(0);
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Throwable ignored) {}
            }
        }
        if (path == null) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        String mime = intent.getType();
        boolean isVid = (mime != null && mime.startsWith("video/"))
                || path.toLowerCase().endsWith(".mp4") || path.toLowerCase().endsWith(".3gp");
        MediaItem it = new MediaItem();
        it.path = path;
        it.name = f.getName();
        it.mimeType = mime != null ? mime : (isVid ? "video/mp4" : "image/jpeg");
        it.size = f.length();
        it.dateTaken = f.lastModified();
        it.isVideo = isVid;
        it.isFavorite = mPrefs.isFavorite(path);
        return it;
    }
}
