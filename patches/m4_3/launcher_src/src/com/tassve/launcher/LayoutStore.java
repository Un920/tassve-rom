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
import java.util.List;

/**
 * Persists custom pages, main home page index, per-page app shortcuts, and dock
 * shortcuts in internal layout.json using org.json (zero external dependencies).
 */
final class LayoutStore {
    private static final String TAG = "TassveLayout";
    private static final String FILE_NAME = "layout.json";
    static final int COLS = 4;
    static final int DOCK_SLOTS = 4;

    private final Context mContext;
    private final File mFile;
    int mainPage = 0;
    final List<List<AppItem>> pages = new ArrayList<List<AppItem>>();
    final List<AppItem> dock = new ArrayList<AppItem>();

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
        String selfPkg = mContext.getPackageName();
        for (ResolveInfo ri : resolved) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (selfPkg.equals(pkg)) continue;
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
            if (pages.isEmpty()) pages.add(new ArrayList<AppItem>());
            if (mainPage < 0 || mainPage >= pages.size()) mainPage = 0;
            return;
        }

        seedDefault(installed, byPkg);
        save();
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
        if (match == null) return null;
        return match.copyWithSlot(slot);
    }

    private void seedDefault(List<AppItem> installed, HashMap<String, AppItem> byPkg) {
        pages.clear();
        dock.clear();
        mainPage = 0;

        // Floating 4-icon dock: Phone, Messaging, Browser, Camera
        int dSlot = 0;
        AppItem dockPhone = findByPkgOrClass(installed, "com.android.dialer", "dialtacts");
        AppItem dockMsg = byPkg.get("com.android.mms");
        AppItem dockBrowser = byPkg.get("com.android.browser");
        AppItem dockCamera = findByClass(installed, "camera");
        AppItem[] dockPrefs = {dockPhone, dockMsg, dockBrowser, dockCamera};
        for (AppItem match : dockPrefs) {
            if (match != null && dSlot < DOCK_SLOTS && !containsComp(dock, match)) {
                dock.add(match.copyWithSlot(dSlot++));
            }
        }
        // Fill remaining dock slots if any preference wasn't installed
        for (AppItem it : installed) {
            if (dock.size() >= DOCK_SLOTS) break;
            if (!containsComp(dock, it)) {
                dock.add(it.copyWithSlot(dock.size()));
            }
        }

        // Balanced Pixel Page 0 (8 slots for 4x2; extra apps fit on Page 0 in minimal 4x3 or Page 1)
        AppItem[] page0Prefs = {
                byPkg.get("com.android.contacts"),
                findByPkgOrClass(installed, "com.android.gallery3d", "galleryactivity"),
                byPkg.get("com.android.deskclock"),
                byPkg.get("com.android.calculator2"),
                byPkg.get("com.android.calendar"),
                byPkg.get("com.android.providers.downloads.ui"),
                byPkg.get("com.android.email"),
                byPkg.get("com.android.settings")
        };
        List<AppItem> p0 = new ArrayList<AppItem>();
        int slot = 0;
        for (AppItem match : page0Prefs) {
            if (match != null && !containsComp(dock, match) && !containsComp(p0, match)) {
                p0.add(match.copyWithSlot(slot++));
            }
        }
        for (AppItem it : installed) {
            if (p0.size() >= 8) break;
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
            JSONArray jPages = new JSONArray();
            for (List<AppItem> page : pages) {
                JSONArray arr = new JSONArray();
                for (AppItem it : page) arr.put(toJson(it));
                jPages.put(arr);
            }
            root.put("pages", jPages);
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

    int addPage() {
        pages.add(new ArrayList<AppItem>());
        save();
        return pages.size() - 1;
    }

    boolean deleteEmptyPage(int index) {
        if (pages.size() <= 1 || index < 0 || index >= pages.size()) return false;
        if (!pages.get(index).isEmpty()) return false;
        pages.remove(index);
        if (mainPage == index) mainPage = 0;
        else if (mainPage > index) mainPage--;
        save();
        return true;
    }

    void movePage(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= pages.size() || to >= pages.size()) return;
        List<AppItem> moved = pages.remove(from);
        pages.add(to, moved);
        if (mainPage == from) {
            mainPage = to;
        } else if (from < mainPage && to >= mainPage) {
            mainPage--;
        } else if (from > mainPage && to <= mainPage) {
            mainPage++;
        }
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
        int free = firstFreeSlot(pages.get(pageIndex), maxSlots);
        if (free < 0) {
            pageIndex = addPage();
            free = 0;
        }
        pages.get(pageIndex).add(item.copyWithSlot(free));
        save();
        return pageIndex;
    }

    private static int firstFreeSlot(List<AppItem> page, int maxSlots) {
        boolean[] used = new boolean[maxSlots];
        for (AppItem it : page) {
            if (it.slot >= 0 && it.slot < maxSlots) used[it.slot] = true;
        }
        for (int i = 0; i < maxSlots; i++) {
            if (!used[i]) return i;
        }
        return -1;
    }
}
