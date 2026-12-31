package com.android.systemui.statusbar;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** Compile-time stub matching SystemUI's ExpandableNotificationRow (API 19). */
public class ExpandableNotificationRow extends FrameLayout {
    public ExpandableNotificationRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public boolean isExpandable() { return false; }
    public boolean isUserExpanded() { return false; }
    public void setUserExpanded(boolean userExpanded) {}
    public void setExpanded(boolean expand) {}
    public void setUserLocked(boolean userLocked) {}
}
