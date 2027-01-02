package com.tassve.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists pages, mainPage, per-page app shortcuts, REAL movable/resizable widgets (#8),
 * dock shortcuts, hidden apps, and drawer sort mode in internal layout.json.
 */
final class LayoutStore {
    private static final String TAG = "TassveLayout";
    private static final String FILE_NAME = "layout.json";
    static final int COLS = 4;
    static final int ROWS = 4;
    static final int MAX_SLOTS = COLS * ROWS;
    static final int DOCK_SLOTS = 5;

    private final Context mContext;
    private final File mFile;
    int mainPage = 0;
    String sortMode = "az"; // "az" | "custom"
    final List<List<AppItem>> pages = new ArrayList<List<AppItem>>();
    final List<List<WidgetItem>> widgets = new ArrayList<List<WidgetItem>>();
    final List<AppItem> dock = new ArrayList<AppItem>();
    final Set<String> hiddenApps = new HashSet<String>();
    private int mWidgetSeq = 1;

    LayoutStore(Context context) {
        mContext = context.getApplicationContext();
        mFile = new File(mContext.getFilesDir(), FILE_NAME);
    }

    List<AppItem> queryLaunchableApps() {
        PackageManager pm = mContext.getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        List<AppItem> out = new ArrayList<AppItem>();
        HashSet<String> presentPkgs = new HashSet<String>();
        for (ResolveInfo ri : resolved) {
            if (ri.activityInfo != null) presentPkgs.add(ri.activityInfo.packageName);
        }
        String selfPkg = mContext.getPackageName();
        for (ResolveInfo ri : resolved) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (selfPkg.equals(pkg)) continue;
            // Hide legacy stock duplicates when TassVE M3 replacements are installed
            if ("com.android.settings".equals(pkg) && presentPkgs.contains("com.tassve.settings")) continue;
            if ("com.android.dialer".equals(pkg) && presentPkgs.contains("com.tassve.phone")) continue;
            if ("com.android.contacts".equals(pkg) && presentPkgs.contains("com.tassve.contacts")) continue;
            if ("com.android.mms".equals(pkg) && presentPkgs.contains("com.tassve.messages")) continue;
            if (("com.android.camera".equals(pkg) || "com.android.camera2".equals(pkg)) && presentPkgs.contains("com.tassve.camera")) continue;
            if ("com.android.providers.downloads.ui".equals(pkg)) continue;
            String cls = ri.activityInfo.name;
            CharSequence cs = ri.loadLabel(pm);
            String label = cs != null ? cs.toString().trim() : pkg;
            out.add(new AppItem(pkg, cls, label, -1));
        }
        Collections.sort(out, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    void load(List<AppItem> installed) {
        HashMap<String, AppItem> byPkg = new HashMap<String, AppItem>();
        HashMap<String, AppItem> byComp = new HashMap<String, AppItem>();
        for (AppItem it : installed) {
            if (!byPkg.containsKey(it.packageName)) byPkg.put(it.packageName, it);
            byComp.put(it.componentKey(), it);
        }

        if (mFile.exists() && loadFromFile(byComp, byPkg)) {
            if (pages.isEmpty()) addPage();
            while (widgets.size() < pages.size()) widgets.add(new ArrayList<WidgetItem>());
            if (mainPage < 0 || mainPage >= pages.size()) mainPage = 0;
            // Only reseed if this is a genuinely pre-widgets layout (never wipe user dock/page edits!)
            boolean anyWidget = false;
            for (List<WidgetItem> wl : widgets) {
                if (!wl.isEmpty()) { anyWidget = true; break; }
            }
            if (!anyWidget && !mFileContainsWidgetsKey()) {
                seedDefault(installed, byPkg);
                save();
            }
            return;
        }

        seedDefault(installed, byPkg);
        save();
    }

    private boolean mFileContainsWidgetsKey() {
        try {
            FileInputStream fis = new FileInputStream(mFile);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[512];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            fis.close();
            return new String(bos.toByteArray(), "UTF-8").contains("\"widgets\"");
        } catch (Exception e) {
            return false;
        }
    }

    private boolean loadFromFile(HashMap<String, AppItem> byComp, HashMap<String, AppItem> byPkg) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(mFile);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            mainPage = root.optInt("mainPage", 0);
            sortMode = root.optString("sortMode", "az");
            mWidgetSeq = root.optInt("widgetSeq", 1);

            hiddenApps.clear();
            JSONArray jHid = root.optJSONArray("hiddenApps");
            if (jHid != null) {
                for (int i = 0; i < jHid.length(); i++) {
                    String s = jHid.optString(i, "");
                    if (s.length() > 0) hiddenApps.add(s);
                }
            }

            pages.clear();
            JSONArray jPages = root.optJSONArray("pages");
            if (jPages != null) {
                for (int i = 0; i < jPages.length(); i++) {
                    JSONArray arr = jPages.optJSONArray(i);
                    List<AppItem> page = new ArrayList<AppItem>();
                    if (arr != null) {
                        for (int j = 0; j < arr.length(); j++) {
                            AppItem item = resolveJsonItem(arr.optJSONObject(j), byComp, byPkg);
                            if (item != null) page.add(item);
                        }
                    }
                    pages.add(page);
                }
            }

            widgets.clear();
            JSONArray jWidgets = root.optJSONArray("widgets");
            if (jWidgets != null) {
                for (int i = 0; i < jWidgets.length(); i++) {
                    JSONArray arr = jWidgets.optJSONArray(i);
                    List<WidgetItem> wl = new ArrayList<WidgetItem>();
                    if (arr != null) {
                        for (int j = 0; j < arr.length(); j++) {
                            JSONObject o = arr.optJSONObject(j);
                            if (o == null) continue;
                            String id = o.optString("id", "w" + (mWidgetSeq++));
                            String type = o.optString("type", WidgetItem.TYPE_STACKED_CLOCK);
                            int col = Math.max(0, Math.min(COLS - 1, o.optInt("col", 0)));
                            int row = Math.max(0, Math.min(ROWS - 1, o.optInt("row", 0)));
                            int sx = Math.max(1, Math.min(COLS - col, o.optInt("spanX", 4)));
                            int sy = Math.max(1, Math.min(ROWS - row, o.optInt("spanY", 2)));
                            wl.add(new WidgetItem(id, type, col, row, sx, sy));
                        }
                    }
                    widgets.add(wl);
                }
            }

            dock.clear();
            JSONArray jDock = root.optJSONArray("dock");
            if (jDock != null) {
                for (int j = 0; j < jDock.length() && dock.size() < DOCK_SLOTS; j++) {
                    AppItem item = resolveJsonItem(jDock.optJSONObject(j), byComp, byPkg);
                    if (item != null) dock.add(item);
                }
            }
            return !pages.isEmpty();
        } catch (Exception e) {
            Log.w(TAG, "loadFromFile failed, reseeding: " + e.getMessage());
            return false;
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static AppItem resolveJsonItem(JSONObject o, HashMap<String, AppItem> byComp,
                                           HashMap<String, AppItem> byPkg) {
        if (o == null) return null;
        String pkg = o.optString("pkg", "");
        String cls = o.optString("cls", "");
        int slot = o.optInt("slot", -1);
        if (pkg.length() == 0) return null;
        AppItem match = byComp.get(pkg + "/" + cls);
        if (match == null) match = byPkg.get(pkg);
        if (match == null && ("com.android.camera".equals(pkg) || "com.android.camera2".equals(pkg))) {
            match = byPkg.get("com.tassve.camera");
        }
        if (match == null) return null;
        return match.copyWithSlot(slot);
    }

    private void seedDefault(List<AppItem> installed, HashMap<String, AppItem> byPkg) {
        pages.clear();
        widgets.clear();
        dock.clear();
        mainPage = 0;

        // Floating 4-icon dock: Phone, Messages, Contacts, Camera
        AppItem[] dockPrefs = {
                byPkg.get("com.tassve.phone") != null ? byPkg.get("com.tassve.phone") : findByPkgOrClass(installed, "com.android.dialer", "dialtacts"),
                byPkg.get("com.tassve.messages") != null ? byPkg.get("com.tassve.messages") : byPkg.get("com.android.mms"),
                byPkg.get("com.tassve.contacts") != null ? byPkg.get("com.tassve.contacts") : byPkg.get("com.android.contacts"),
                byPkg.get("com.tassve.camera") != null ? byPkg.get("com.tassve.camera") : findByClass(installed, "camera")
        };
        int dSlot = 0;
        for (AppItem match : dockPrefs) {
            if (match != null && dSlot < DOCK_SLOTS && !containsComp(dock, match)) {
                dock.add(match.copyWithSlot(dSlot++));
            }
        }
        for (AppItem it : installed) {
            if (dock.size() >= DOCK_SLOTS) break;
            if (!containsComp(dock, it)) dock.add(it.copyWithSlot(dock.size()));
        }

        // Page 0: REAL movable/resizable Stacked Pixel Clock widget (rows 0-1) + 8 apps (rows 2-3)
        List<WidgetItem> w0 = new ArrayList<WidgetItem>();
        w0.add(new WidgetItem("w" + (mWidgetSeq++), WidgetItem.TYPE_STACKED_CLOCK, 0, 0, 4, 2));
        widgets.add(w0);

        AppItem[] page0Prefs = {
                byPkg.get("com.tassve.files"),
                byPkg.get("com.tassve.gallery") != null ? byPkg.get("com.tassve.gallery") : byPkg.get("com.android.gallery"),
                byPkg.get("com.tassve.clock"),
                byPkg.get("com.tassve.calculator"),
                byPkg.get("com.android.soundrecorder"),
                byPkg.get("com.tassve.style"),
                byPkg.get("com.tassve.settings") != null ? byPkg.get("com.tassve.settings") : byPkg.get("com.android.settings")
        };
        List<AppItem> p0 = new ArrayList<AppItem>();
        int slot = 8; // rows 2 & 3 (below the 4x2 clock widget!)
        for (AppItem match : page0Prefs) {
            if (match != null && slot < MAX_SLOTS && !containsComp(dock, match) && !containsComp(p0, match)) {
                p0.add(match.copyWithSlot(slot++));
            }
        }
        for (AppItem it : installed) {
            if (slot >= MAX_SLOTS) break;
            if (!containsComp(dock, it) && !containsComp(p0, it)) {
                p0.add(it.copyWithSlot(slot++));
            }
        }
        pages.add(p0);
    }

    private static AppItem findByClass(List<AppItem> list, String needle) {
        String low = needle.toLowerCase();
        for (AppItem it : list) {
            if (it.className.toLowerCase().contains(low)) return it;
        }
        return null;
    }

    private static AppItem findByPkgOrClass(List<AppItem> list, String pkg, String classNeedle) {
        String low = classNeedle.toLowerCase();
        for (AppItem it : list) {
            if (it.packageName.equals(pkg) && it.className.toLowerCase().contains(low)) return it;
        }
        for (AppItem it : list) {
            if (it.packageName.equals(pkg)) return it;
        }
        return null;
    }

    private static boolean containsComp(List<AppItem> list, AppItem target) {
        for (AppItem it : list) {
            if (it.packageName.equals(target.packageName) && it.className.equals(target.className)) return true;
        }
        return false;
    }

    void save() {
        FileOutputStream fos = null;
        try {
            JSONObject root = new JSONObject();
            root.put("mainPage", mainPage);
            root.put("sortMode", sortMode);
            root.put("widgetSeq", mWidgetSeq);

            JSONArray jHid = new JSONArray();
            for (String s : hiddenApps) jHid.put(s);
            root.put("hiddenApps", jHid);

            JSONArray jPages = new JSONArray();
            for (List<AppItem> page : pages) {
                JSONArray arr = new JSONArray();
                for (AppItem it : page) arr.put(toJson(it));
                jPages.put(arr);
            }
            root.put("pages", jPages);

            JSONArray jWidgets = new JSONArray();
            for (List<WidgetItem> wl : widgets) {
                JSONArray arr = new JSONArray();
                for (WidgetItem w : wl) {
                    JSONObject o = new JSONObject();
                    o.put("id", w.id);
                    o.put("type", w.type);
                    o.put("col", w.col);
                    o.put("row", w.row);
                    o.put("spanX", w.spanX);
                    o.put("spanY", w.spanY);
                    arr.put(o);
                }
                jWidgets.put(arr);
            }
            root.put("widgets", jWidgets);

            JSONArray jDock = new JSONArray();
            for (AppItem it : dock) jDock.put(toJson(it));
            root.put("dock", jDock);

            fos = new FileOutputStream(mFile);
            fos.write(root.toString().getBytes("UTF-8"));
            fos.flush();
        } catch (Exception e) {
            Log.w(TAG, "save failed: " + e.getMessage());
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static JSONObject toJson(AppItem it) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("pkg", it.packageName);
        o.put("cls", it.className);
        o.put("slot", it.slot);
        return o;
    }

    boolean isCellFree(int pageIdx, int col, int row, WidgetItem ignoreWidget, AppItem ignoreItem) {
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return false;
        if (pageIdx < 0 || pageIdx >= pages.size()) return false;
        if (pageIdx < widgets.size()) {
            for (WidgetItem w : widgets.get(pageIdx)) {
                if (w != ignoreWidget && w.occupies(col, row)) return false;
            }
        }
        int slot = row * COLS + col;
        for (AppItem it : pages.get(pageIdx)) {
            if (it != ignoreItem && it.slot == slot) return false;
        }
        return true;
    }

    boolean isRectFree(int pageIdx, int col, int row, int spanX, int spanY, WidgetItem ignoreWidget) {
        if (col < 0 || row < 0 || col + spanX > COLS || row + spanY > ROWS) return false;
        for (int r = row; r < row + spanY; r++) {
            for (int c = col; c < col + spanX; c++) {
                if (!isCellFree(pageIdx, c, r, ignoreWidget, null)) return false;
            }
        }
        return true;
    }

    int addWidget(int pageIdx, String type, int spanX, int spanY) {
        if (pageIdx < 0 || pageIdx >= pages.size()) pageIdx = 0;
        while (widgets.size() < pages.size()) widgets.add(new ArrayList<WidgetItem>());
        // Find free spot on current page first
        for (int r = 0; r <= ROWS - spanY; r++) {
            for (int c = 0; c <= COLS - spanX; c++) {
                if (isRectFree(pageIdx, c, r, spanX, spanY, null)) {
                    widgets.get(pageIdx).add(new WidgetItem("w" + (mWidgetSeq++), type, c, r, spanX, spanY));
                    save();
                    return pageIdx;
                }
            }
        }
        // Otherwise create a new page and drop it cleanly at top
        int np = addPage();
        widgets.get(np).add(new WidgetItem("w" + (mWidgetSeq++), type, 0, 0, spanX, spanY));
        save();
        return np;
    }

    int addPage() {
        pages.add(new ArrayList<AppItem>());
        widgets.add(new ArrayList<WidgetItem>());
        save();
        return pages.size() - 1;
    }

    boolean deleteEmptyPage(int index) {
        if (pages.size() <= 1 || index < 0 || index >= pages.size()) return false;
        boolean emptyApps = pages.get(index).isEmpty();
        boolean emptyWidgets = index >= widgets.size() || widgets.get(index).isEmpty();
        if (!emptyApps || !emptyWidgets) return false;
        pages.remove(index);
        if (index < widgets.size()) widgets.remove(index);
        if (mainPage == index) mainPage = 0;
        else if (mainPage > index) mainPage--;
        save();
        return true;
    }

    void movePage(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= pages.size() || to >= pages.size()) return;
        List<AppItem> moved = pages.remove(from);
        pages.add(to, moved);
        while (widgets.size() < pages.size()) widgets.add(new ArrayList<WidgetItem>());
        List<WidgetItem> mw = widgets.remove(from);
        widgets.add(to, mw);
        if (mainPage == from) mainPage = to;
        else if (from < mainPage && to >= mainPage) mainPage--;
        else if (from > mainPage && to <= mainPage) mainPage++;
        save();
    }

    void setMainPage(int index) {
        if (index >= 0 && index < pages.size()) {
            mainPage = index;
            save();
        }
    }

    int addItemToPage(AppItem item, int pageIndex, int maxSlots) {
        if (pageIndex < 0 || pageIndex >= pages.size()) pageIndex = 0;
        int free = firstFreeSlot(pageIndex);
        if (free < 0) {
            pageIndex = addPage();
            free = 0;
        }
        pages.get(pageIndex).add(item.copyWithSlot(free));
        save();
        return pageIndex;
    }

    int firstFreeSlot(int pageIndex) {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (isCellFree(pageIndex, c, r, null, null)) return r * COLS + c;
            }
        }
        return -1;
    }

    /** Reorder an item within the 4-slot dock. */
    void reorderDock(int fromIdx, int toIdx) {
        if (fromIdx < 0 || fromIdx >= dock.size() || toIdx < 0 || toIdx >= dock.size() || fromIdx == toIdx) {
            return;
        }
        AppItem moved = dock.remove(fromIdx);
        dock.add(toIdx, moved);
        for (int i = 0; i < dock.size(); i++) dock.get(i).slot = i;
        save();
    }

    /** Remove an item from the dock (leaving remaining items compacted & persistent). */
    void removeFromDock(int dockIdx) {
        if (dockIdx < 0 || dockIdx >= dock.size()) return;
        dock.remove(dockIdx);
        for (int i = 0; i < dock.size(); i++) dock.get(i).slot = i;
        save();
    }

    /** Drop a page icon onto a dock slot: inserts in between when dock < DOCK_SLOTS, swaps when full. */
    void dropPageItemToDock(int pageIdx, AppItem pageItem, int insertIdx) {
        if (pageIdx < 0 || pageIdx >= pages.size() || pageItem == null) return;
        List<AppItem> page = pages.get(pageIdx);
        int origSlot = pageItem.slot;
        int pos = Math.max(0, Math.min(dock.size(), insertIdx));

        if (dock.size() < DOCK_SLOTS) {
            page.remove(pageItem);
            dock.add(pos, pageItem.copyWithSlot(pos));
        } else {
            int swapIdx = Math.max(0, Math.min(DOCK_SLOTS - 1, insertIdx));
            AppItem displaced = dock.get(swapIdx);
            dock.set(swapIdx, pageItem.copyWithSlot(swapIdx));
            int idx = page.indexOf(pageItem);
            if (idx >= 0) {
                page.set(idx, displaced.copyWithSlot(origSlot));
            }
        }
        for (int i = 0; i < dock.size(); i++) dock.get(i).slot = i;
        save();
    }

    /** Drag a dock icon out onto a workspace page slot (swaps if occupied by icon, moves if free). */
    boolean moveDockItemToPage(int dockIdx, int pageIdx, int col, int row) {
        if (dockIdx < 0 || dockIdx >= dock.size() || pageIdx < 0 || pageIdx >= pages.size()) return false;
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return false;
        AppItem dockItem = dock.get(dockIdx);
        int targetSlot = row * COLS + col;
        List<AppItem> page = pages.get(pageIdx);

        // Reject drop directly onto a widget
        if (pageIdx < widgets.size()) {
            for (WidgetItem w : widgets.get(pageIdx)) {
                if (w.occupies(col, row)) return false;
            }
        }

        // Swap if another app icon occupies the target cell
        for (int i = 0; i < page.size(); i++) {
            AppItem occ = page.get(i);
            if (occ.slot == targetSlot) {
                page.set(i, dockItem.copyWithSlot(targetSlot));
                dock.set(dockIdx, occ.copyWithSlot(dockIdx));
                save();
                return true;
            }
        }

        // Free cell: move out of dock onto page
        dock.remove(dockIdx);
        for (int i = 0; i < dock.size(); i++) dock.get(i).slot = i;
        page.add(dockItem.copyWithSlot(targetSlot));
        save();
        return true;
    }

    /** Drop an app from the drawer directly into the dock: inserts in between when < DOCK_SLOTS, swaps when full. */
    void dropDrawerItemToDock(AppItem item, int insertIdx) {
        if (item == null) return;
        for (AppItem d : dock) {
            if (d.packageName.equals(item.packageName) && d.className.equals(item.className)) {
                return;
            }
        }
        if (dock.size() < DOCK_SLOTS) {
            int pos = Math.max(0, Math.min(dock.size(), insertIdx));
            dock.add(pos, item.copyWithSlot(pos));
        } else {
            int pos = Math.max(0, Math.min(DOCK_SLOTS - 1, insertIdx));
            dock.set(pos, item.copyWithSlot(pos));
        }
        for (int i = 0; i < dock.size(); i++) dock.get(i).slot = i;
        save();
    }

    /** Drop an app from the drawer directly onto a workspace cell (or nearest free slot). */
    int dropDrawerItemToPage(AppItem item, int pageIdx, int col, int row) {
        if (pageIdx < 0 || pageIdx >= pages.size()) pageIdx = 0;
        if (isCellFree(pageIdx, col, row, null, null)) {
            pages.get(pageIdx).add(item.copyWithSlot(row * COLS + col));
            save();
            return pageIdx;
        }
        return addItemToPage(item, pageIdx, MAX_SLOTS);
    }
}
