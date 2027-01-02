package com.tassve.camera;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.hardware.Camera;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.CamcorderProfile;
import android.media.ExifInterface;
import android.media.MediaActionSound;
import android.media.MediaMetadataRetriever;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.SurfaceHolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hardware-safe API 19 Camera + MediaRecorder engine.
 * Probes EVERY capability before exposing or calling it so QEMU emulated cameras
 * and single-rear GT-S5570I hardware never throw RuntimeExceptions.
 */
@SuppressWarnings("deprecation")
final class CameraController {
    private static final String TAG = "TassVECamera";
    static final File DCIM_DIR = new File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera");

    static final class VideoQualityOpt {
        final int profile;
        final String label;
        final int width;
        final int height;
        VideoQualityOpt(int p, String l, int w, int h) {
            profile = p; label = l; width = w; height = h;
        }
    }

    static final class CameraCapabilities {
        int numCameras;
        boolean canFlip;
        int cameraId;
        int facing;
        int sensorOrientation;
        int displayOrientation = 90;
        boolean canDisableShutterSound;

        final List<String> flashModes = new ArrayList<String>();
        boolean hasFlash;
        final List<String> focusModes = new ArrayList<String>();
        boolean canAutoFocus;
        int maxFocusAreas;
        int maxMeteringAreas;

        boolean zoomSupported;
        int maxZoom;
        final List<Integer> zoomRatios = new ArrayList<Integer>();

        int minEv;
        int maxEv;
        float evStep;
        boolean hasEv;

        final List<String> whiteBalanceModes = new ArrayList<String>();
        final List<String> colorEffects = new ArrayList<String>();
        final List<Camera.Size> pictureSizes = new ArrayList<Camera.Size>();
        final List<int[]> photoOptions = new ArrayList<int[]>();
        final List<Camera.Size> previewSizes = new ArrayList<Camera.Size>();
        boolean hasWideAspect;

        final List<VideoQualityOpt> videoQualities = new ArrayList<VideoQualityOpt>();
        int activePreviewW = 640;
        int activePreviewH = 480;
        int activePictureW = 640;
        int activePictureH = 480;

        float zoomRatioForIndex(int idx) {
            if (!zoomSupported || zoomRatios.isEmpty()) return 1.0f;
            int clamped = Math.max(0, Math.min(zoomRatios.size() - 1, idx));
            return zoomRatios.get(clamped) / 100f;
        }
    }

    static final class LatestMedia {
        final File file;
        final boolean isVideo;
        final Bitmap thumb;
        LatestMedia(File f, boolean v, Bitmap t) { file = f; isVideo = v; thumb = t; }
    }

    interface Listener {
        void onCameraOpened(CameraCapabilities caps);
        void onCameraError(String msg);
        void onFocusResult(boolean success);
        void onPhotoSaved(File file, byte[] jpeg, Bitmap thumb);
        void onPhotoFailed(String msg);
        void onVideoStarted(File file);
        void onVideoStopped(File file, Bitmap thumb);
        void onVideoFailed(String msg);
        void onLocationStateChanged(boolean hasFix);
    }

    private final Context mCtx;
    private final CameraPrefs mPrefs;
    private final Listener mListener;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mIo = Executors.newSingleThreadExecutor();

    private Camera mCamera;
    private CameraCapabilities mCaps = new CameraCapabilities();
    private SurfaceHolder mHolder;
    private MediaRecorder mRecorder;
    private MediaActionSound mSound;
    private LocationManager mLocMgr;
    private Location mLastLocation;
    private boolean mLocActive;
    private File mVideoFile;
    private long mVideoStartMs;
    private boolean mRecording;
    private boolean mPreviewing;
    private boolean mCapturing;
    private int mZoomIdx;
    private int mEvIdx;

    private final LocationListener mLocListener = new LocationListener() {
        @Override public void onLocationChanged(Location location) {
            if (location == null) return;
            mLastLocation = location;
            mListener.onLocationStateChanged(true);
        }
        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onProviderDisabled(String provider) {}
    };

    CameraController(Context ctx, CameraPrefs prefs, Listener listener) {
        mCtx = ctx.getApplicationContext();
        mPrefs = prefs;
        mListener = listener;
        try {
            mLocMgr = (LocationManager) mCtx.getSystemService(Context.LOCATION_SERVICE);
        } catch (Throwable ignored) {
            mLocMgr = null;
        }
        try {
            mSound = new MediaActionSound();
            mSound.load(MediaActionSound.SHUTTER_CLICK);
        } catch (Throwable ignored) {
            mSound = null;
        }
    }

    CameraCapabilities caps() { return mCaps; }
    boolean isOpen() { return mCamera != null; }
    boolean isRecording() { return mRecording; }
    boolean isCapturing() { return mCapturing; }
    boolean hasLocationFix() { return mLastLocation != null; }
    int zoomIndex() { return mZoomIdx; }
    int evIndex() { return mEvIdx; }

    void startLocationUpdates() {
        if (!mPrefs.saveLocation() || mLocMgr == null || mLocActive) return;
        try {
            Location best = null;
            for (String prov : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                try {
                    Location l = mLocMgr.getLastKnownLocation(prov);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Throwable ignored) {}
            }
            if (best != null) {
                mLastLocation = best;
                mListener.onLocationStateChanged(true);
            }
            boolean registered = false;
            for (String prov : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                try {
                    if (mLocMgr.getProvider(prov) != null) {
                        mLocMgr.requestLocationUpdates(prov, 4000L, 5f, mLocListener, Looper.getMainLooper());
                        registered = true;
                    }
                } catch (Throwable ignored) {}
            }
            mLocActive = registered;
        } catch (Throwable ignored) {
            mLocActive = false;
        }
    }

    void stopLocationUpdates() {
        if (!mLocActive || mLocMgr == null) return;
        try { mLocMgr.removeUpdates(mLocListener); } catch (Throwable ignored) {}
        mLocActive = false;
    }

    void setSurfaceHolder(SurfaceHolder holder) { mHolder = holder; }

    void open(int requestedId, int mode) {
        release();
        int count = 0;
        try {
            count = Camera.getNumberOfCameras();
        } catch (Throwable t) {
            Log.e(TAG, "getNumberOfCameras failed", t);
        }
        if (count <= 0) {
            mListener.onCameraError("No camera available");
            return;
        }
        int camId = Math.max(0, Math.min(count - 1, requestedId));
        mPrefs.setCameraId(camId);
        try {
            mCamera = Camera.open(camId);
        } catch (Throwable t) {
            Log.e(TAG, "Camera.open(" + camId + ") failed", t);
            mListener.onCameraError("Camera busy or unavailable");
            return;
        }
        if (mCamera == null) {
            mListener.onCameraError("Failed to open camera");
            return;
        }
        mZoomIdx = 0;
        mEvIdx = 0;
        probeCapabilities(camId, count);
        applyAllParameters(mode);
        startPreviewSafe();
        mListener.onCameraOpened(mCaps);
    }

    void startPreviewSafe() {
        if (mCamera == null || mHolder == null || mHolder.getSurface() == null) return;
        try {
            mCamera.setPreviewDisplay(mHolder);
            mCamera.setDisplayOrientation(mCaps.displayOrientation);
            mCamera.startPreview();
            mPreviewing = true;
        } catch (Throwable t) {
            Log.w(TAG, "startPreview failed: " + t.getMessage());
            mPreviewing = false;
        }
    }

    void stopPreviewSafe() {
        if (mCamera == null) return;
        try {
            mCamera.stopPreview();
        } catch (Throwable ignored) {}
        mPreviewing = false;
    }

    void release() {
        stopLocationUpdates();
        if (mRecording) {
            stopVideoRecording(false);
        }
        stopPreviewSafe();
        if (mCamera != null) {
            try { mCamera.release(); } catch (Throwable ignored) {}
            mCamera = null;
        }
        mCapturing = false;
    }

    void shutdown() {
        release();
        if (mSound != null) {
            try { mSound.release(); } catch (Throwable ignored) {}
            mSound = null;
        }
        mIo.shutdown();
    }

    private void probeCapabilities(int camId, int count) {
        CameraCapabilities c = new CameraCapabilities();
        c.numCameras = count;
        c.canFlip = count > 1;
        c.cameraId = camId;

        Camera.CameraInfo info = new Camera.CameraInfo();
        try {
            Camera.getCameraInfo(camId, info);
            c.facing = info.facing;
            c.sensorOrientation = info.orientation;
            c.canDisableShutterSound = info.canDisableShutterSound;
        } catch (Throwable ignored) {
            c.facing = Camera.CameraInfo.CAMERA_FACING_BACK;
            c.sensorOrientation = 90;
        }
        // Portrait-locked Activity (display rotation = 0)
        if (c.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
            int r = (c.sensorOrientation) % 360;
            c.displayOrientation = (360 - r) % 360;
        } else {
            c.displayOrientation = (c.sensorOrientation + 360) % 360;
        }

        Camera.Parameters p;
        try {
            p = mCamera.getParameters();
        } catch (Throwable t) {
            mCaps = c;
            return;
        }

        // Flash
        List<String> rawFlash = safeList(p.getSupportedFlashModes());
        for (String want : new String[]{"auto", "on", "off"}) {
            if (rawFlash.contains(want)) c.flashModes.add(want);
        }
        c.hasFlash = c.flashModes.size() > 1;

        // Focus
        c.focusModes.addAll(safeList(p.getSupportedFocusModes()));
        c.canAutoFocus = c.focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)
                || c.focusModes.contains(Camera.Parameters.FOCUS_MODE_MACRO);
        try { c.maxFocusAreas = Math.max(0, p.getMaxNumFocusAreas()); } catch (Throwable ignored) {}
        try { c.maxMeteringAreas = Math.max(0, p.getMaxNumMeteringAreas()); } catch (Throwable ignored) {}

        // Zoom
        try {
            c.zoomSupported = p.isZoomSupported();
            if (c.zoomSupported) {
                c.maxZoom = Math.max(0, p.getMaxZoom());
                List<Integer> zr = p.getZoomRatios();
                if (zr != null) c.zoomRatios.addAll(zr);
            }
        } catch (Throwable ignored) {
            c.zoomSupported = false;
        }

        // Exposure compensation
        try {
            c.minEv = p.getMinExposureCompensation();
            c.maxEv = p.getMaxExposureCompensation();
            c.evStep = p.getExposureCompensationStep();
            c.hasEv = (c.maxEv > c.minEv && c.evStep > 0f);
        } catch (Throwable ignored) {
            c.hasEv = false;
        }

        // White balance (filtered to user-friendly set)
        List<String> rawWb = safeList(p.getSupportedWhiteBalance());
        for (String want : new String[]{"auto", "daylight", "cloudy-daylight", "incandescent", "fluorescent"}) {
            if (rawWb.contains(want)) c.whiteBalanceModes.add(want);
        }

        // Color effects
        List<String> rawFx = safeList(p.getSupportedColorEffects());
        if (rawFx.contains("none")) c.colorEffects.add("none");
        for (String fx : rawFx) {
            if (!"none".equals(fx) && c.colorEffects.size() < 8) c.colorEffects.add(fx);
        }

        // Picture sizes (largest first, deduped, includes 320x240 0.1MP & GT-S5570I sizes)
        List<Camera.Size> rawPic = p.getSupportedPictureSizes();
        if (rawPic != null) {
            Set<String> seen = new HashSet<String>();
            boolean has43 = false, has169 = false;
            for (Camera.Size s : rawPic) {
                if (s == null || s.width < 160 || s.height < 120) continue;
                String k = s.width + "x" + s.height;
                if (seen.add(k)) {
                    c.pictureSizes.add(s);
                    float r = Math.max(s.width, s.height) / (float) Math.min(s.width, s.height);
                    if (Math.abs(r - 1.333f) < 0.12f) has43 = true;
                    if (Math.abs(r - 1.778f) < 0.15f) has169 = true;
                }
            }
            Collections.sort(c.pictureSizes, new Comparator<Camera.Size>() {
                @Override public int compare(Camera.Size a, Camera.Size b) {
                    return (b.width * b.height) - (a.width * a.height);
                }
            });
            c.hasWideAspect = has43 && has169;
        }

        // Preview sizes
        List<Camera.Size> rawPrev = p.getSupportedPreviewSizes();
        if (rawPrev != null) c.previewSizes.addAll(rawPrev);

        // Video qualities via CamcorderProfile + getSupportedVideoSizes()
        c.photoOptions.addAll(buildPhotoSizeOptions(c.pictureSizes));
        c.videoQualities.addAll(probeVideoQualities(camId, p));

        mCaps = c;
    }

    /** Exact GT-S5570I supported photo resolutions (largest first). */
    static final int[][] GT_S5570I_PHOTO_SIZES = {
            {2048, 1536},
            {1600, 1200},
            {1280, 960},
            {320, 240}
    };

    /** Builds UI photo resolution list: native driver sizes if >= 2048x1536, else GT-S5570I set. */
    static List<int[]> buildPhotoSizeOptions(List<Camera.Size> hwSizes) {
        List<int[]> out = new ArrayList<int[]>();
        boolean hasFullSensor = false;
        if (hwSizes != null) {
            for (Camera.Size s : hwSizes) {
                if (s != null && s.width * s.height >= 2048 * 1536) {
                    hasFullSensor = true;
                    break;
                }
            }
        }
        if (hasFullSensor) {
            Set<String> seen = new HashSet<String>();
            for (Camera.Size s : hwSizes) {
                if (s == null || s.width < 160 || s.height < 120) continue;
                if (seen.add(s.width + "x" + s.height)) {
                    out.add(new int[]{s.width, s.height});
                }
            }
            Collections.sort(out, new Comparator<int[]>() {
                @Override public int compare(int[] a, int[] b) {
                    return (b[0] * b[1]) - (a[0] * a[1]);
                }
            });
        } else {
            for (int[] sz : GT_S5570I_PHOTO_SIZES) {
                out.add(new int[]{sz[0], sz[1]});
            }
        }
        return out;
    }

    /** Probes all supported video profiles & sizes, always including 320x240 and 176x144. */
    static List<VideoQualityOpt> probeVideoQualities(int camId, Camera.Parameters p) {
        List<VideoQualityOpt> out = new ArrayList<VideoQualityOpt>();
        Set<String> seen = new HashSet<String>();
        int[] qOrder = {
                CamcorderProfile.QUALITY_1080P,
                CamcorderProfile.QUALITY_720P,
                CamcorderProfile.QUALITY_480P,
                CamcorderProfile.QUALITY_CIF,
                CamcorderProfile.QUALITY_QVGA,
                CamcorderProfile.QUALITY_QCIF,
                CamcorderProfile.QUALITY_HIGH,
                CamcorderProfile.QUALITY_LOW
        };
        for (int q : qOrder) {
            try {
                if (CamcorderProfile.hasProfile(camId, q)) {
                    CamcorderProfile cp = CamcorderProfile.get(camId, q);
                    if (cp != null && cp.videoFrameWidth > 0 && cp.videoFrameHeight > 0) {
                        String key = cp.videoFrameWidth + "x" + cp.videoFrameHeight;
                        if (seen.add(key)) {
                            out.add(new VideoQualityOpt(q, key, cp.videoFrameWidth, cp.videoFrameHeight));
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (p != null) {
            try {
                List<Camera.Size> vs = p.getSupportedVideoSizes();
                if (vs != null) {
                    for (Camera.Size s : vs) {
                        if (s != null && s.width >= 176 && s.height >= 144
                                && s.width <= 1280 && s.height <= 720) {
                            String key = s.width + "x" + s.height;
                            if (seen.add(key)) {
                                out.add(new VideoQualityOpt(-1, key, s.width, s.height));
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        // Always expose GT-S5570I video resolutions (320x240 and 176x144)
        for (int[] sz : new int[][]{{320, 240}, {176, 144}}) {
            String key = sz[0] + "x" + sz[1];
            if (seen.add(key)) {
                out.add(new VideoQualityOpt(-1, key, sz[0], sz[1]));
            }
        }
        Collections.sort(out, new Comparator<VideoQualityOpt>() {
            @Override public int compare(VideoQualityOpt a, VideoQualityOpt b) {
                return (b.width * b.height) - (a.width * a.height);
            }
        });
        return out;
    }

    /** Returns displayed (width, height) after applying sensor displayOrientation. */
    int[] displayedPreviewSize() {
        int w = mCaps.activePreviewW > 0 ? mCaps.activePreviewW : 640;
        int h = mCaps.activePreviewH > 0 ? mCaps.activePreviewH : 480;
        if (mCaps.displayOrientation == 90 || mCaps.displayOrientation == 270) {
            return new int[]{h, w};
        }
        return new int[]{w, h};
    }

    void applyAllParameters(int mode) {
        if (mCamera == null || mRecording) return;
        try {
            Camera.Parameters p = mCamera.getParameters();

            // Picture size
            Camera.Size picSize = choosePictureSize();
            if (picSize != null) {
                try {
                    p.setPictureSize(picSize.width, picSize.height);
                    mCaps.activePictureW = picSize.width;
                    mCaps.activePictureH = picSize.height;
                } catch (Throwable ignored) {}
            }

            // Target preview aspect matches picture size (or video profile in Video mode)
            float targetRatio = mCaps.activePictureW / (float) Math.max(1, mCaps.activePictureH);
            if (mode == CameraPrefs.MODE_VIDEO) {
                VideoQualityOpt vq = selectedVideoQuality();
                if (vq != null && vq.height > 0) {
                    targetRatio = vq.width / (float) vq.height;
                }
            }
            Camera.Size prevSize = choosePreviewSize(targetRatio);
            if (prevSize != null) {
                try {
                    p.setPreviewSize(prevSize.width, prevSize.height);
                    mCaps.activePreviewW = prevSize.width;
                    mCaps.activePreviewH = prevSize.height;
                } catch (Throwable ignored) {}
            }

            // Focus mode
            if (mode == CameraPrefs.MODE_VIDEO && mCaps.focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                safeSetFocus(p, Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            } else if (mode == CameraPrefs.MODE_PHOTO && mCaps.focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                safeSetFocus(p, Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            } else if (mCaps.focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                safeSetFocus(p, Camera.Parameters.FOCUS_MODE_AUTO);
            }

            // Flash
            if (mCaps.hasFlash) {
                String f = mPrefs.flashMode();
                if (!mCaps.flashModes.contains(f)) f = mCaps.flashModes.get(0);
                try { p.setFlashMode(f); } catch (Throwable ignored) {}
            }

            // White balance
            if (!mCaps.whiteBalanceModes.isEmpty()) {
                String wb = mPrefs.whiteBalance();
                if (!mCaps.whiteBalanceModes.contains(wb)) wb = mCaps.whiteBalanceModes.get(0);
                try { p.setWhiteBalance(wb); } catch (Throwable ignored) {}
            }

            // Color effect
            if (!mCaps.colorEffects.isEmpty()) {
                String fx = mPrefs.colorEffect();
                if (!mCaps.colorEffects.contains(fx)) fx = mCaps.colorEffects.get(0);
                try { p.setColorEffect(fx); } catch (Throwable ignored) {}
            }

            // Zoom
            if (mCaps.zoomSupported) {
                mZoomIdx = Math.max(0, Math.min(mCaps.maxZoom, mZoomIdx));
                try { p.setZoom(mZoomIdx); } catch (Throwable ignored) {}
            }

            // Exposure
            if (mCaps.hasEv) {
                mEvIdx = Math.max(mCaps.minEv, Math.min(mCaps.maxEv, mEvIdx));
                try { p.setExposureCompensation(mEvIdx); } catch (Throwable ignored) {}
            }

            // JPEG quality
            try { p.setJpegQuality(mPrefs.jpegQuality()); } catch (Throwable ignored) {}

            // Shutter sound (best effort)
            if (mCaps.canDisableShutterSound) {
                try { mCamera.enableShutterSound(mPrefs.shutterSound()); } catch (Throwable ignored) {}
            }

            mCamera.setParameters(p);
        } catch (Throwable t) {
            Log.w(TAG, "applyAllParameters partial error: " + t.getMessage());
        }
    }

    private void safeSetFocus(Camera.Parameters p, String mode) {
        try { p.setFocusMode(mode); } catch (Throwable ignored) {}
    }

    private Camera.Size choosePictureSize() {
        if (mCaps.pictureSizes.isEmpty()) return null;
        String saved = mPrefs.pictureSize(mCaps.cameraId);
        if (saved != null && saved.length() > 0) {
            for (Camera.Size s : mCaps.pictureSizes) {
                if ((s.width + "x" + s.height).equals(saved)) return s;
            }
        }
        float wantRatio = "16:9".equals(mPrefs.aspectPref()) ? (16f / 9f) : (4f / 3f);
        Camera.Size best = mCaps.pictureSizes.get(0);
        float bestDiff = Float.MAX_VALUE;
        for (Camera.Size s : mCaps.pictureSizes) {
            float r = s.width / (float) Math.max(1, s.height);
            float d = Math.abs(r - wantRatio);
            if (d < bestDiff - 0.01f) {
                bestDiff = d;
                best = s;
            }
        }
        return best;
    }

    private Camera.Size choosePreviewSize(float targetRatio) {
        if (mCaps.previewSizes.isEmpty()) return null;
        Camera.Size best = mCaps.previewSizes.get(0);
        float bestScore = Float.MAX_VALUE;
        for (Camera.Size s : mCaps.previewSizes) {
            if (s == null || s.width <= 0 || s.height <= 0) continue;
            float r = s.width / (float) s.height;
            float ratioDiff = Math.abs(r - targetRatio);
            // Strongly match aspect ratio; prefer lean <= 640x480 for 270 MB LDPI speed
            float sizePenalty = (s.width > 640 || s.height > 480) ? 0.25f : 0f;
            if (s.width < 240) sizePenalty += 0.3f;
            float score = ratioDiff * 4f + sizePenalty;
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    VideoQualityOpt selectedVideoQuality() {
        if (mCaps.videoQualities.isEmpty()) return null;
        String wantSize = mPrefs.videoSize(mCaps.cameraId);
        if (wantSize != null && wantSize.length() > 0) {
            for (VideoQualityOpt o : mCaps.videoQualities) {
                if ((o.width + "x" + o.height).equals(wantSize)) return o;
            }
        }
        int want = mPrefs.videoQuality(mCaps.cameraId);
        for (VideoQualityOpt o : mCaps.videoQualities) {
            if (o.profile >= 0 && o.profile == want) return o;
        }
        for (VideoQualityOpt o : mCaps.videoQualities) {
            if (o.profile == CamcorderProfile.QUALITY_480P) return o;
        }
        for (VideoQualityOpt o : mCaps.videoQualities) {
            if (o.width == 320 && o.height == 240) return o;
        }
        return mCaps.videoQualities.get(0);
    }

    void setZoomIndex(int idx) {
        if (mCamera == null || !mCaps.zoomSupported) return;
        int clamped = Math.max(0, Math.min(mCaps.maxZoom, idx));
        if (clamped == mZoomIdx) return;
        mZoomIdx = clamped;
        try {
            Camera.Parameters p = mCamera.getParameters();
            p.setZoom(mZoomIdx);
            mCamera.setParameters(p);
        } catch (Throwable ignored) {}
    }

    void setEvIndex(int idx) {
        if (mCamera == null || !mCaps.hasEv) return;
        int clamped = Math.max(mCaps.minEv, Math.min(mCaps.maxEv, idx));
        if (clamped == mEvIdx) return;
        mEvIdx = clamped;
        try {
            Camera.Parameters p = mCamera.getParameters();
            p.setExposureCompensation(mEvIdx);
            mCamera.setParameters(p);
        } catch (Throwable ignored) {}
    }

    void focusAt(float nx, float ny) {
        if (mCamera == null || mRecording || !mPreviewing) return;
        nx = Math.max(0f, Math.min(1f, nx));
        ny = Math.max(0f, Math.min(1f, ny));
        try {
            Camera.Parameters p = mCamera.getParameters();
            Rect area = viewToDriverRect(nx, ny, mCaps.displayOrientation,
                    mCaps.facing == Camera.CameraInfo.CAMERA_FACING_FRONT);
            if (mCaps.maxFocusAreas > 0) {
                List<Camera.Area> list = new ArrayList<Camera.Area>(1);
                list.add(new Camera.Area(area, 1000));
                p.setFocusAreas(list);
            }
            if (mCaps.maxMeteringAreas > 0) {
                List<Camera.Area> list = new ArrayList<Camera.Area>(1);
                list.add(new Camera.Area(area, 1000));
                p.setMeteringAreas(list);
            }
            if (mCaps.canAutoFocus) {
                try { mCamera.cancelAutoFocus(); } catch (Throwable ignored) {}
                try { p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO); } catch (Throwable ignored) {}
            }
            mCamera.setParameters(p);
            if (mCaps.canAutoFocus) {
                mCamera.autoFocus(new Camera.AutoFocusCallback() {
                    @Override public void onAutoFocus(boolean success, Camera camera) {
                        mListener.onFocusResult(success);
                    }
                });
            } else {
                mListener.onFocusResult(true);
            }
        } catch (Throwable t) {
            mListener.onFocusResult(true);
        }
    }

    private static Rect viewToDriverRect(float nx, float ny, int dispOrient, boolean mirrorX) {
        float vx = mirrorX ? (1f - nx) : nx;
        float vy = ny;
        float dx, dy;
        if (dispOrient == 90) {
            dx = vy;
            dy = 1f - vx;
        } else if (dispOrient == 270) {
            dx = 1f - vy;
            dy = vx;
        } else if (dispOrient == 180) {
            dx = 1f - vx;
            dy = 1f - vy;
        } else {
            dx = vx;
            dy = vy;
        }
        int cx = Math.round(dx * 2000f - 1000f);
        int cy = Math.round(dy * 2000f - 1000f);
        int half = 120;
        int l = Math.max(-1000, cx - half);
        int t = Math.max(-1000, cy - half);
        int r = Math.min(1000, l + half * 2);
        int b = Math.min(1000, t + half * 2);
        return new Rect(l, t, r, b);
    }

    private int computeJpegRotation() {
        if (mCaps.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
            return (mCaps.sensorOrientation) % 360;
        }
        return (mCaps.sensorOrientation + 360) % 360;
    }

    void capturePhoto(final boolean resumePreviewAfter, final Uri extraOutputUri) {
        if (mCamera == null || mCapturing || mRecording) return;
        mCapturing = true;
        final int jpegRot = computeJpegRotation();
        final Location loc = mPrefs.saveLocation() ? mLastLocation : null;
        try {
            Camera.Parameters p = mCamera.getParameters();
            try { p.setRotation(jpegRot); } catch (Throwable ignored) {}
            try { p.setJpegQuality(mPrefs.jpegQuality()); } catch (Throwable ignored) {}
            try {
                if (loc != null) {
                    p.setGpsLatitude(loc.getLatitude());
                    p.setGpsLongitude(loc.getLongitude());
                    if (loc.hasAltitude()) p.setGpsAltitude(loc.getAltitude());
                    p.setGpsTimestamp(loc.getTime() / 1000L);
                    String prov = loc.getProvider();
                    if (prov != null) p.setGpsProcessingMethod(prov.toUpperCase(Locale.US));
                } else {
                    p.removeGpsData();
                }
            } catch (Throwable ignored) {}
            mCamera.setParameters(p);
        } catch (Throwable ignored) {}

        Camera.ShutterCallback shutterCb = new Camera.ShutterCallback() {
            @Override public void onShutter() {
                if (mPrefs.shutterSound() && !mCaps.canDisableShutterSound && mSound != null) {
                    try { mSound.play(MediaActionSound.SHUTTER_CLICK); } catch (Throwable ignored) {}
                }
            }
        };

        try {
            mCamera.takePicture(shutterCb, null, new Camera.PictureCallback() {
                @Override public void onPictureTaken(final byte[] data, Camera camera) {
                    mCapturing = false;
                    mPreviewing = false;
                    if (resumePreviewAfter) {
                        startPreviewSafe();
                    }
                    if (data == null || data.length == 0) {
                        mListener.onPhotoFailed("Capture returned empty image");
                        return;
                    }
                    mIo.execute(new Runnable() {
                        @Override public void run() {
                            savePhotoWork(data, extraOutputUri, loc);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            mCapturing = false;
            Log.e(TAG, "takePicture failed", t);
            mListener.onPhotoFailed("Capture failed");
            startPreviewSafe();
        }
    }

    private void savePhotoWork(final byte[] data, Uri extraOutputUri, Location loc) {
        File saved = null;
        try {
            if (extraOutputUri != null) {
                OutputStream os = mCtx.getContentResolver().openOutputStream(extraOutputUri);
                if (os != null) {
                    try {
                        os.write(data);
                        os.flush();
                    } finally {
                        os.close();
                    }
                }
                if ("file".equals(extraOutputUri.getScheme()) && extraOutputUri.getPath() != null) {
                    saved = new File(extraOutputUri.getPath());
                }
            } else {
                if (!DCIM_DIR.exists()) DCIM_DIR.mkdirs();
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                File out = new File(DCIM_DIR, "IMG_" + stamp + ".jpg");
                int seq = 1;
                while (out.exists()) {
                    out = new File(DCIM_DIR, "IMG_" + stamp + "_" + (seq++) + ".jpg");
                }
                FileOutputStream fos = new FileOutputStream(out);
                try {
                    fos.write(data);
                    fos.flush();
                } finally {
                    fos.close();
                }
                writeExif(out, loc);
                scanMediaFile(mCtx, out);
                saved = out;
            }
            final Bitmap thumb = decodeThumbBytes(data, 76);
            final File finalSaved = saved;
            mMain.post(new Runnable() {
                @Override public void run() {
                    mListener.onPhotoSaved(finalSaved, data, thumb);
                }
            });
        } catch (final Throwable t) {
            Log.e(TAG, "savePhotoWork failed", t);
            mMain.post(new Runnable() {
                @Override public void run() {
                    mListener.onPhotoFailed("Failed to save photo");
                }
            });
        }
    }

    private static void writeExif(File f, Location loc) {
        try {
            ExifInterface exif = new ExifInterface(f.getAbsolutePath());
            if (exif.getAttribute(ExifInterface.TAG_MAKE) == null) {
                exif.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER);
            }
            if (exif.getAttribute(ExifInterface.TAG_MODEL) == null) {
                exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL);
            }
            if (exif.getAttribute(ExifInterface.TAG_DATETIME) == null) {
                exif.setAttribute(ExifInterface.TAG_DATETIME,
                        new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(new Date()));
            }
            if (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1) <= 0) {
                exif.setAttribute(ExifInterface.TAG_ORIENTATION,
                        String.valueOf(ExifInterface.ORIENTATION_NORMAL));
            }
            if (loc != null) {
                double lat = loc.getLatitude();
                double lon = loc.getLongitude();
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, toExifDms(Math.abs(lat)));
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, lat >= 0 ? "N" : "S");
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, toExifDms(Math.abs(lon)));
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, lon >= 0 ? "E" : "W");
                Date dt = new Date(loc.getTime() > 0 ? loc.getTime() : System.currentTimeMillis());
                SimpleDateFormat tf = new SimpleDateFormat("HH:mm:ss", Locale.US);
                tf.setTimeZone(TimeZone.getTimeZone("UTC"));
                SimpleDateFormat df = new SimpleDateFormat("yyyy:MM:dd", Locale.US);
                df.setTimeZone(TimeZone.getTimeZone("UTC"));
                exif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, tf.format(dt));
                exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, df.format(dt));
            }
            exif.saveAttributes();
        } catch (Throwable ignored) {}
    }

    private static String toExifDms(double coord) {
        int deg = (int) coord;
        double rem = (coord - deg) * 60.0;
        int min = (int) rem;
        int sec = (int) Math.round((rem - min) * 60000.0);
        return deg + "/1," + min + "/1," + sec + "/1000";
    }

    void startVideoRecording(Uri extraOutputUri) {
        if (mCamera == null || mRecording || mHolder == null) return;
        if (!DCIM_DIR.exists()) DCIM_DIR.mkdirs();
        File outFile;
        if (extraOutputUri != null && "file".equals(extraOutputUri.getScheme()) && extraOutputUri.getPath() != null) {
            outFile = new File(extraOutputUri.getPath());
        } else {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            outFile = new File(DCIM_DIR, "VID_" + stamp + ".mp4");
        }
        mVideoFile = outFile;

        if (!tryStartRecorder(outFile, true) && !tryStartRecorder(outFile, false)) {
            mRecording = false;
            try { if (outFile.exists()) outFile.delete(); } catch (Throwable ignored) {}
            try { mCamera.lock(); } catch (Throwable ignored) {}
            startPreviewSafe();
            mListener.onVideoFailed("Video recording unavailable");
            return;
        }
        mRecording = true;
        mVideoStartMs = System.currentTimeMillis();
        mListener.onVideoStarted(mVideoFile);
    }

    private boolean tryStartRecorder(File outFile, boolean withAudio) {
        MediaRecorder mr = null;
        try {
            mCamera.unlock();
            mr = new MediaRecorder();
            mr.setCamera(mCamera);
            if (withAudio) {
                mr.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            }
            mr.setVideoSource(MediaRecorder.VideoSource.CAMERA);

            VideoQualityOpt vq = selectedVideoQuality();
            if (withAudio && vq != null && vq.profile >= 0 && CamcorderProfile.hasProfile(mCaps.cameraId, vq.profile)) {
                mr.setProfile(CamcorderProfile.get(mCaps.cameraId, vq.profile));
            } else if (withAudio && vq != null && (CamcorderProfile.hasProfile(mCaps.cameraId, CamcorderProfile.QUALITY_HIGH)
                    || CamcorderProfile.hasProfile(mCaps.cameraId, CamcorderProfile.QUALITY_LOW))) {
                int baseQ = CamcorderProfile.hasProfile(mCaps.cameraId, CamcorderProfile.QUALITY_LOW)
                        ? CamcorderProfile.QUALITY_LOW : CamcorderProfile.QUALITY_HIGH;
                CamcorderProfile cp = CamcorderProfile.get(mCaps.cameraId, baseQ);
                cp.videoFrameWidth = vq.width;
                cp.videoFrameHeight = vq.height;
                if (vq.width <= 176 && vq.height <= 144) cp.videoBitRate = 256000;
                else if (vq.width <= 320 && vq.height <= 240) cp.videoBitRate = 512000;
                mr.setProfile(cp);
            } else {
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                mr.setVideoEncoder(MediaRecorder.VideoEncoder.MPEG_4_SP);
                int vw = vq != null ? vq.width : mCaps.activePreviewW;
                int vh = vq != null ? vq.height : mCaps.activePreviewH;
                if (vw > 640 || vh > 480) { vw = 320; vh = 240; }
                mr.setVideoSize(vw, vh);
                mr.setVideoFrameRate(15);
                mr.setVideoEncodingBitRate(vw <= 176 ? 256000 : (vw <= 320 ? 512000 : 800000));
                if (withAudio) {
                    mr.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
                }
            }
            if (mPrefs.saveLocation() && mLastLocation != null) {
                try {
                    mr.setLocation((float) mLastLocation.getLatitude(), (float) mLastLocation.getLongitude());
                } catch (Throwable ignored) {}
            }
            mr.setOutputFile(outFile.getAbsolutePath());
            mr.setOrientationHint(computeJpegRotation());
            mr.setPreviewDisplay(mHolder.getSurface());
            mr.prepare();
            mr.start();
            mRecorder = mr;
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "tryStartRecorder(audio=" + withAudio + ") failed: " + t.getMessage());
            if (mr != null) {
                try { mr.reset(); } catch (Throwable ignored) {}
                try { mr.release(); } catch (Throwable ignored) {}
            }
            try { mCamera.lock(); } catch (Throwable ignored) {}
            return false;
        }
    }

    void stopVideoRecording(boolean notify) {
        if (!mRecording) return;
        mRecording = false;
        long dur = System.currentTimeMillis() - mVideoStartMs;
        boolean ok = false;
        if (mRecorder != null) {
            try {
                mRecorder.stop();
                ok = dur >= 500;
            } catch (Throwable t) {
                Log.w(TAG, "recorder.stop failed: " + t.getMessage());
                ok = false;
            } finally {
                try { mRecorder.reset(); } catch (Throwable ignored) {}
                try { mRecorder.release(); } catch (Throwable ignored) {}
                mRecorder = null;
            }
        }
        try { if (mCamera != null) mCamera.lock(); } catch (Throwable ignored) {}
        final File out = mVideoFile;
        mVideoFile = null;
        if (mCamera != null) startPreviewSafe();
        if (!ok || out == null || !out.exists() || out.length() == 0) {
            try { if (out != null && out.exists()) out.delete(); } catch (Throwable ignored) {}
            if (notify) mListener.onVideoFailed("Recording too short");
            return;
        }
        scanMediaFile(mCtx, out);
        if (notify) {
            mIo.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap thumb = loadVideoThumb(out);
                    mMain.post(new Runnable() {
                        @Override public void run() {
                            mListener.onVideoStopped(out, thumb);
                        }
                    });
                }
            });
        }
    }

    static void scanMediaFile(Context ctx, File f) {
        if (ctx == null || f == null) return;
        try {
            MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, null, null);
        } catch (Throwable ignored) {}
        try {
            ctx.sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)));
        } catch (Throwable ignored) {}
    }

    static LatestMedia findLatestDcimMedia(Context ctx) {
        File newest = null;
        long bestTs = -1;
        if (DCIM_DIR.exists() && DCIM_DIR.isDirectory()) {
            File[] files = DCIM_DIR.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile() || f.length() == 0) continue;
                    String n = f.getName().toLowerCase(Locale.US);
                    if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".mp4") || n.endsWith(".3gp")) {
                        if (f.lastModified() > bestTs) {
                            bestTs = f.lastModified();
                            newest = f;
                        }
                    }
                }
            }
        }
        if (newest == null) {
            // Fallback to MediaStore latest image
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DATE_ADDED},
                        null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c != null && c.moveToFirst()) {
                    File f = new File(c.getString(0));
                    if (f.exists()) newest = f;
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Throwable ignored) {}
            }
        }
        if (newest == null) return null;
        String nl = newest.getName().toLowerCase(Locale.US);
        boolean isVid = nl.endsWith(".mp4") || nl.endsWith(".3gp");
        Bitmap thumb = isVid ? loadVideoThumb(newest) : decodeThumbFile(newest, 76);
        return new LatestMedia(newest, isVid, thumb);
    }

    static int countDcimFiles() {
        if (!DCIM_DIR.exists() || !DCIM_DIR.isDirectory()) return 0;
        File[] files = DCIM_DIR.listFiles();
        if (files == null) return 0;
        int n = 0;
        for (File f : files) {
            if (f.isFile() && f.length() > 0) n++;
        }
        return n;
    }

    static Bitmap decodeThumbBytes(byte[] data, int targetPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            o.inSampleSize = calcSampleSize(o.outWidth, o.outHeight, targetPx);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            return centerCropSquare(bmp, targetPx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap decodeThumbFile(File f, int targetPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            o.inSampleSize = calcSampleSize(o.outWidth, o.outHeight, targetPx);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (bmp == null) return null;
            int rot = 0;
            try {
                ExifInterface ex = new ExifInterface(f.getAbsolutePath());
                int ori = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Throwable ignored) {}
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (r != bmp) bmp.recycle();
                bmp = r;
            }
            return centerCropSquare(bmp, targetPx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap loadVideoThumb(File f) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            Bitmap b = mmr.getFrameAtTime(0);
            return centerCropSquare(b, 76);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    static Bitmap makeIntentThumb(byte[] data, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            o.inSampleSize = calcSampleSize(o.outWidth, o.outHeight, maxPx);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap centerCropSquare(Bitmap src, int size) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        int min = Math.min(w, h);
        if (min <= 0) return src;
        int x = (w - min) / 2, y = (h - min) / 2;
        Bitmap sq = Bitmap.createBitmap(src, x, y, min, min);
        if (sq != src) src.recycle();
        if (min == size) return sq;
        Bitmap scaled = Bitmap.createScaledBitmap(sq, size, size, true);
        if (scaled != sq) sq.recycle();
        return scaled;
    }

    private static int calcSampleSize(int w, int h, int target) {
        int s = 1;
        while ((w / (s * 2)) >= target && (h / (s * 2)) >= target) s *= 2;
        return s;
    }

    private static List<String> safeList(List<String> in) {
        return in != null ? in : new ArrayList<String>();
    }
}
