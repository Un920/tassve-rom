package com.tassve.gallery;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent settings, favorites, hidden folders, and Trash metadata.
 */
final class GalleryPrefs {
    private static final String PREF_NAME = "tassve_gallery_prefs";
    private static final String K_GRID_COLS = "grid_cols";
    private static final String K_SORT = "sort_order";
    private static final String K_VIEWER_BG = "viewer_bg";
    private static final String K_TRASH_ON = "trash_enabled";
    private static final String K_AUTOPLAY = "video_autoplay";
    private static final String K_MUTE_DEF = "video_mute_default";
    private static final String K_FAVS = "favorites_json";
    private static final String K_HIDDEN = "hidden_folders_json";
    private static final String K_TRASH = "trash_entries_json";

    static final int SORT_NEWEST = 0;
    static final int SORT_OLDEST = 1;
    static final int SORT_NAME = 2;
    static final int SORT_SIZE = 3;

    static final int BG_BLACK = 0;
    static final int BG_THEME = 1;

    private final SharedPreferences mSp;

    GalleryPrefs(Context ctx) {
        mSp = ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    int gridColumns() { return clampCols(mSp.getInt(K_GRID_COLS, 3)); }
    void setGridColumns(int cols) { mSp.edit().putInt(K_GRID_COLS, clampCols(cols)).apply(); }
    private static int clampCols(int c) { return c < 2 ? 2 : (c > 4 ? 4 : c); }

    int sortOrder() { return mSp.getInt(K_SORT, SORT_NEWEST); }
    void setSortOrder(int s) { mSp.edit().putInt(K_SORT, s).apply(); }

    int viewerBg() { return mSp.getInt(K_VIEWER_BG, BG_BLACK); }
    void setViewerBg(int b) { mSp.edit().putInt(K_VIEWER_BG, b).apply(); }

    boolean trashEnabled() { return mSp.getBoolean(K_TRASH_ON, true); }
    void setTrashEnabled(boolean v) { mSp.edit().putBoolean(K_TRASH_ON, v).apply(); }

    boolean videoAutoPlay() { return mSp.getBoolean(K_AUTOPLAY, true); }
    void setVideoAutoPlay(boolean v) { mSp.edit().putBoolean(K_AUTOPLAY, v).apply(); }

    boolean videoMuteDefault() { return mSp.getBoolean(K_MUTE_DEF, false); }
    void setVideoMuteDefault(boolean v) { mSp.edit().putBoolean(K_MUTE_DEF, v).apply(); }

    Set<String> favorites() { return readSet(K_FAVS); }
    boolean isFavorite(String path) { return favorites().contains(path); }
    boolean toggleFavorite(String path) {
        Set<String> s = favorites();
        boolean now;
        if (s.contains(path)) { s.remove(path); now = false; }
        else { s.add(path); now = true; }
        writeSet(K_FAVS, s);
        return now;
    }
    void setFavorite(String path, boolean fav) {
        Set<String> s = favorites();
        if (fav) s.add(path); else s.remove(path);
        writeSet(K_FAVS, s);
    }

    Set<String> hiddenFolders() { return readSet(K_HIDDEN); }
    void setHiddenFolders(Set<String> s) { writeSet(K_HIDDEN, s); }
    void hideFolder(String folderPath) {
        Set<String> s = hiddenFolders();
        s.add(folderPath);
        writeSet(K_HIDDEN, s);
    }
    void unhideFolder(String folderPath) {
        Set<String> s = hiddenFolders();
        s.remove(folderPath);
        writeSet(K_HIDDEN, s);
    }

    static File trashDir() {
        File dir = new File(Environment.getExternalStorageDirectory(), ".TassVEGalleryTrash");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File nm = new File(dir, ".nomedia");
        if (!nm.exists()) {
            try { nm.createNewFile(); } catch (Throwable ignored) {}
        }
        return dir;
    }

    static final class TrashEntry {
        String trashPath;
        String origPath;
        long trashedAt;
        boolean isVideo;
        long durationMs;
        int width;
        int height;
        long dateTaken;
    }

    List<TrashEntry> trashEntries() {
        List<TrashEntry> out = new ArrayList<TrashEntry>();
        try {
            String raw = mSp.getString(K_TRASH, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                TrashEntry e = new TrashEntry();
                e.trashPath = o.optString("trashPath");
                e.origPath = o.optString("origPath");
                e.trashedAt = o.optLong("trashedAt");
                e.isVideo = o.optBoolean("isVideo");
                e.durationMs = o.optLong("durationMs");
                e.width = o.optInt("width");
                e.height = o.optInt("height");
                e.dateTaken = o.optLong("dateTaken");
                if (e.trashPath.length() > 0 && new File(e.trashPath).exists()) {
                    out.add(e);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    void saveTrashEntries(List<TrashEntry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (TrashEntry e : list) {
                JSONObject o = new JSONObject();
                o.put("trashPath", e.trashPath);
                o.put("origPath", e.origPath);
                o.put("trashedAt", e.trashedAt);
                o.put("isVideo", e.isVideo);
                o.put("durationMs", e.durationMs);
                o.put("width", e.width);
                o.put("height", e.height);
                o.put("dateTaken", e.dateTaken);
                arr.put(o);
            }
            mSp.edit().putString(K_TRASH, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private Set<String> readSet(String key) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        try {
            JSONArray arr = new JSONArray(mSp.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i);
                if (v != null && v.length() > 0) out.add(v);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void writeSet(String key, Set<String> set) {
        JSONArray arr = new JSONArray();
        for (String v : set) arr.put(v);
        mSp.edit().putString(key, arr.toString()).apply();
    }
}
