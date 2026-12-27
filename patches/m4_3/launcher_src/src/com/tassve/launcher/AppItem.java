package com.tassve.launcher;

/**
 * Lightweight shortcut model for workspace pages, dock, and app drawer.
 */
final class AppItem {
    final String packageName;
    final String className;
    final String label;
    int slot;

    AppItem(String packageName, String className, String label, int slot) {
        this.packageName = packageName;
        this.className = className;
        this.label = label;
        this.slot = slot;
    }

    String componentKey() {
        return packageName + "/" + className;
    }

    AppItem copyWithSlot(int newSlot) {
        return new AppItem(packageName, className, label, newSlot);
    }
}
