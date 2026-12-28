package com.tassve.launcher;

/**
 * Real grid-based Pixel Home widget entry (#8): movable, resizable, removable.
 */
final class WidgetItem {
    static final String TYPE_AT_A_GLANCE = "at_a_glance";
    static final String TYPE_STACKED_CLOCK = "stacked_clock";
    static final String TYPE_SCALLOPED_CLOCK = "scalloped_clock";
    static final String TYPE_BATTERY_PILL = "battery_pill";

    final String id;
    final String type;
    int col;
    int row;
    int spanX;
    int spanY;

    WidgetItem(String id, String type, int col, int row, int spanX, int spanY) {
        this.id = id;
        this.type = type;
        this.col = col;
        this.row = row;
        this.spanX = spanX;
        this.spanY = spanY;
    }

    boolean occupies(int c, int r) {
        return c >= col && c < col + spanX && r >= row && r < row + spanY;
    }

    void toggleSize(int cols, int rows) {
        if (TYPE_STACKED_CLOCK.equals(type) || TYPE_SCALLOPED_CLOCK.equals(type)) {
            if (spanX == 4 && spanY == 2) {
                spanX = 2;
                spanY = 2;
            } else if (spanX == 2 && spanY == 2) {
                spanX = 4;
                spanY = 1;
            } else {
                spanX = 4;
                spanY = 2;
            }
        } else if (TYPE_AT_A_GLANCE.equals(type) || TYPE_BATTERY_PILL.equals(type)) {
            if (spanX == 4) {
                spanX = 2;
            } else {
                spanX = 4;
            }
            spanY = 1;
        }
        if (col + spanX > cols) col = Math.max(0, cols - spanX);
        if (row + spanY > rows) row = Math.max(0, rows - spanY);
    }

    static String labelFor(String type) {
        if (TYPE_AT_A_GLANCE.equals(type)) return "At a Glance";
        if (TYPE_STACKED_CLOCK.equals(type)) return "Stacked Pixel Clock";
        if (TYPE_SCALLOPED_CLOCK.equals(type)) return "Scalloped Analog Clock";
        return "Battery & RAM Pill";
    }
}
