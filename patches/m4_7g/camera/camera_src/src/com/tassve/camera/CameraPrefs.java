package com.tassve.camera;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persisted preferences for TassVECamera.
 */
final class CameraPrefs {
    static final int MODE_PHOTO = 0;
    static final int MODE_VIDEO = 1;

    static final int GRID_OFF = 0;
    static final int GRID_3X3 = 1;
    static final int GRID_4X4 = 2;
    static final int GRID_GOLDEN = 3;

    static final int VOL_SHUTTER = 0;
    static final int VOL_ZOOM = 1;
    static final int VOL_SYSTEM = 2;

    static final int JPEG_HIGH = 95;
    static final int JPEG_MED = 85;
    static final int JPEG_LOW = 72;

    private static final String NAME = "tassve_camera";
    private final SharedPreferences mSp;

    CameraPrefs(Context ctx) {
        mSp = ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    int mode() { return mSp.getInt("mode", MODE_PHOTO); }
    void setMode(int v) { mSp.edit().putInt("mode", v).apply(); }

    int cameraId() { return mSp.getInt("camera_id", 0); }
    void setCameraId(int id) { mSp.edit().putInt("camera_id", id).apply(); }

    int timerSec() { return mSp.getInt("timer_sec", 0); }
    void setTimerSec(int s) { mSp.edit().putInt("timer_sec", s).apply(); }

    String flashMode() { return mSp.getString("flash_mode", "auto"); }
    void setFlashMode(String m) { mSp.edit().putString("flash_mode", m).apply(); }

    int gridMode() { return mSp.getInt("grid_mode", GRID_OFF); }
    void setGridMode(int g) { mSp.edit().putInt("grid_mode", g).apply(); }

    String aspectPref() { return mSp.getString("aspect_pref", "4:3"); }
    void setAspectPref(String a) { mSp.edit().putString("aspect_pref", a).apply(); }

    String pictureSize(int camId) { return mSp.getString("pic_size_" + camId, ""); }
    void setPictureSize(int camId, String wxh) { mSp.edit().putString("pic_size_" + camId, wxh).apply(); }

    int jpegQuality() { return mSp.getInt("jpeg_quality", JPEG_HIGH); }
    void setJpegQuality(int q) { mSp.edit().putInt("jpeg_quality", q).apply(); }

    int videoQuality(int camId) { return mSp.getInt("video_quality_" + camId, -1); }
    void setVideoQuality(int camId, int q) { mSp.edit().putInt("video_quality_" + camId, q).apply(); }

    String videoSize(int camId) { return mSp.getString("video_size_" + camId, ""); }
    void setVideoSize(int camId, String wxh) { mSp.edit().putString("video_size_" + camId, wxh).apply(); }

    boolean saveLocation() { return mSp.getBoolean("save_location", false); }
    void setSaveLocation(boolean on) { mSp.edit().putBoolean("save_location", on).apply(); }

    String whiteBalance() { return mSp.getString("white_balance", "auto"); }
    void setWhiteBalance(String wb) { mSp.edit().putString("white_balance", wb).apply(); }

    String colorEffect() { return mSp.getString("color_effect", "none"); }
    void setColorEffect(String fx) { mSp.edit().putString("color_effect", fx).apply(); }

    boolean shutterSound() { return mSp.getBoolean("shutter_sound", true); }
    void setShutterSound(boolean on) { mSp.edit().putBoolean("shutter_sound", on).apply(); }

    int volumeAction() { return mSp.getInt("volume_action", VOL_SHUTTER); }
    void setVolumeAction(int a) { mSp.edit().putInt("volume_action", a).apply(); }

    boolean keepBright() { return mSp.getBoolean("keep_bright", false); }
    void setKeepBright(boolean on) { mSp.edit().putBoolean("keep_bright", on).apply(); }

    void resetDefaults() {
        mSp.edit().clear().apply();
    }
}
