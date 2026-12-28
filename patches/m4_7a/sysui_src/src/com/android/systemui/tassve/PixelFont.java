package com.android.systemui.tassve;

import android.graphics.Typeface;
import android.widget.TextView;

import java.io.File;

/**
 * Loads Google Sans Flex static weights installed in /system/fonts/ (API 19 compatible).
 */
public final class PixelFont {
    private static Typeface sRegular;
    private static Typeface sMedium;
    private static Typeface sBold;

    public static Typeface regular() {
        if (sRegular == null) {
            sRegular = loadOrFallback("/system/fonts/Roboto-Regular.ttf", Typeface.NORMAL);
        }
        return sRegular;
    }

    public static Typeface medium() {
        if (sMedium == null) {
            sMedium = loadOrFallback("/system/fonts/Roboto-Medium.ttf", Typeface.NORMAL);
        }
        return sMedium;
    }

    public static Typeface bold() {
        if (sBold == null) {
            sBold = loadOrFallback("/system/fonts/Roboto-Bold.ttf", Typeface.BOLD);
        }
        return sBold;
    }

    private static Typeface loadOrFallback(String path, int style) {
        try {
            File f = new File(path);
            if (f.exists() && f.length() > 10000) {
                return Typeface.createFromFile(f);
            }
        } catch (Throwable ignored) {
        }
        return Typeface.create("sans-serif", style);
    }

    public static void applyMedium(TextView tv) {
        if (tv != null) {
            tv.setTypeface(medium());
            tv.setIncludeFontPadding(false);
        }
    }

    public static void applyRegular(TextView tv) {
        if (tv != null) {
            tv.setTypeface(regular());
            tv.setIncludeFontPadding(false);
        }
    }

    public static void applyBold(TextView tv) {
        if (tv != null) {
            tv.setTypeface(bold());
            tv.setIncludeFontPadding(false);
        }
    }
}
