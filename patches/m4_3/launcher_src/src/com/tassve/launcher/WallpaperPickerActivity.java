package com.tassve.launcher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.InputStream;

/**
 * Exported M3 Wallpaper Picker Activity handling android.intent.action.SET_WALLPAPER
 * and direct launches from Settings / Wallpaper & style.
 */
public final class WallpaperPickerActivity extends Activity {
    private static final int REQ_PICK_FILES = 2048;

    private ThemeManager mTheme;
    private WallpaperBlurHelper mBlur;
    private WallpaperPickerOverlay mPicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);

        mTheme = new ThemeManager(this, null);
        mBlur = new WallpaperBlurHelper(this);

        mPicker = new WallpaperPickerOverlay(this, mTheme, new WallpaperPickerOverlay.Callbacks() {
            @Override
            public void onApplyBundled(String drawableName) {
                if (mBlur.applyBundledWallpaper(drawableName)) {
                    SharedPreferences prefs = getSharedPreferences(BootWallpaperReceiver.PREFS, MODE_PRIVATE);
                    prefs.edit()
                            .putString(BootWallpaperReceiver.KEY_WP_NAME, drawableName)
                            .putBoolean(BootWallpaperReceiver.KEY_WP_CUSTOM, false)
                            .putBoolean("default_wp_seeded", true)
                            .apply();
                    Toast.makeText(WallpaperPickerActivity.this, "Wallpaper applied", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                }
            }

            @Override
            public void onChooseFromGallery() {
                try {
                    Intent pick = new Intent(Intent.ACTION_PICK,
                            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                    pick.setType("image/*");
                    startActivityForResult(pick, REQ_PICK_FILES);
                } catch (Exception e) {
                    try {
                        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_PICK_FILES);
                    } catch (Exception ignored) {
                        Toast.makeText(WallpaperPickerActivity.this, "Gallery not available", Toast.LENGTH_SHORT).show();
                    }
                }
            }

            @Override
            public void onChooseFromFiles() {
                try {
                    Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                    pick.setType("image/*");
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setComponent(new ComponentName("com.tassve.files", "com.tassve.files.FilePickerActivity"));
                    startActivityForResult(pick, REQ_PICK_FILES);
                } catch (Exception e) {
                    try {
                        Intent fb = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
                        fb.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(fb, REQ_PICK_FILES);
                    } catch (Exception ignored) {
                        Toast.makeText(WallpaperPickerActivity.this, "TassVE Files not available", Toast.LENGTH_SHORT).show();
                    }
                }
            }

            @Override
            public void onDismiss() {
                finish();
            }
        });

        setContentView(mPicker);
        SharedPreferences prefs = getSharedPreferences(BootWallpaperReceiver.PREFS, MODE_PRIVATE);
        String active = prefs.getString(BootWallpaperReceiver.KEY_WP_NAME, BootWallpaperReceiver.DEFAULT_WP);
        mPicker.open(active);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILES && resultCode == RESULT_OK && data != null && data.getData() != null) {
            InputStream is = null;
            try {
                is = getContentResolver().openInputStream(data.getData());
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
                if (bmp != null) {
                    WallpaperManager.getInstance(this).setBitmap(bmp);
                    bmp.recycle();
                    getSharedPreferences(BootWallpaperReceiver.PREFS, MODE_PRIVATE)
                            .edit().putBoolean(BootWallpaperReceiver.KEY_WP_CUSTOM, true).apply();
                    Toast.makeText(this, "Wallpaper applied", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Could not apply image", Toast.LENGTH_SHORT).show();
            } finally {
                if (is != null) try { is.close(); } catch (Exception ignored) {}
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (mBlur != null) mBlur.release();
        super.onDestroy();
    }
}
