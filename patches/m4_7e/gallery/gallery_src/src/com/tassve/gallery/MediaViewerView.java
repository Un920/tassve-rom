package com.tassve.gallery;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Full-screen Material 3 Media Viewer overlay:
 *  - Shared-element zoom-in from thumbnail Rect & drag-down-to-dismiss
 *  - Horizontal swipe prev/next
 *  - Pinch/double-tap ZoomImageView
 *  - Lean VideoView player (QEMU -gpu off compatible!) w/ M3 thick-pill scrubber
 *  - Slide-up M3 EXIF / Details sheet
 */
final class MediaViewerView extends FrameLayout {
    interface Callbacks {
        void onClosed();
        void onDataChanged();
        void onEditRequested(MediaItem item);
        void onDeleteRequested(MediaItem item);
        void onRestoreRequested(MediaItem item);
    }

    private final Activity mAct;
    private final GalleryTheme mTheme;
    private final GalleryPrefs mPrefs;
    private final Callbacks mCb;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private List<MediaItem> mItems;
    private int mIndex = 0;
    private boolean mChromeVisible = true;
    private boolean mSheetOpen = false;
    private boolean mMuted = false;
    private MediaPlayer mMediaPlayer;
    private int mVideoDurMs = 0;
    private float mSwipeStartX = 0f, mSwipeStartY = 0f;
    private boolean mSwiping = false;
    private Rect mOriginRect;

    private final View mBackdrop;
    private final FrameLayout mStage;
    private final ZoomImageView mImageView;
    private final FrameLayout mVideoWrap;
    private final VideoView mVideoView;
    private final ImageView mVideoPoster;
    private final LinearLayout mVideoCtrl;
    private final ImageView mPlayBtn;
    private final ImageView mMuteBtn;
    private final TextView mTimeCur;
    private final TextView mTimeDur;
    private final GalleryTheme.M3PillSlider mVideoScrub;
    private final LinearLayout mTopBar;
    private final TextView mTopTitle;
    private final TextView mTopSub;
    private final LinearLayout mBotBar;
    private final ImageView mFavIcon;
    private final View mEditBtn;
    private final View mDelBtn;
    private final ImageView mDelIcon;
    private final TextView mDelLbl;
    private final FrameLayout mSheetScrim;
    private final LinearLayout mInfoSheet;
    private final LinearLayout mInfoBody;

    private Bitmap mCurrentBmp;

    private final Runnable mVideoTick = new Runnable() {
        @Override public void run() {
            if (mVideoView.getVisibility() == VISIBLE && mVideoDurMs > 0) {
                int pos = mVideoView.getCurrentPosition();
                mVideoScrub.setValue(pos);
                mTimeCur.setText(MediaItem.formatDuration(pos));
                if (mVideoView.isPlaying()) {
                    mHandler.postDelayed(this, 250);
                }
            }
        }
    };

    MediaViewerView(Activity act, GalleryTheme theme, GalleryPrefs prefs, Callbacks cb) {
        super(act);
        mAct = act;
        mTheme = theme;
        mPrefs = prefs;
        mCb = cb;

        mBackdrop = new View(act);
        mBackdrop.setBackgroundColor(prefs.viewerBg() == GalleryPrefs.BG_THEME
                ? GalleryTheme.WINDOW : GalleryTheme.VIEWER_BLACK);
        addView(mBackdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mStage = new FrameLayout(act);
        addView(mStage, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mImageView = new ZoomImageView(act);
        mImageView.setAnimScale(theme.animScale);
        mImageView.setListener(new ZoomImageView.Listener() {
            @Override public void onSingleTap() { toggleChrome(); }
            @Override public void onDragDismissProgress(float p, float dy) {
                mBackdrop.setAlpha(1f - p * 0.85f);
                mTopBar.setAlpha(mChromeVisible ? Math.max(0f, 1f - p * 2.5f) : 0f);
                mBotBar.setAlpha(mChromeVisible ? Math.max(0f, 1f - p * 2.5f) : 0f);
            }
            @Override public void onDragDismissFinish(boolean dismiss) {
                if (dismiss) {
                    close();
                } else {
                    mBackdrop.setAlpha(1f);
                    mTopBar.setAlpha(mChromeVisible ? 1f : 0f);
                    mBotBar.setAlpha(mChromeVisible ? 1f : 0f);
                }
            }
        });
        mStage.addView(mImageView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Video player container (VideoView works reliably on -gpu off software rendering)
        mVideoWrap = new FrameLayout(act);
        mVideoWrap.setVisibility(GONE);
        mVideoView = new VideoView(act);
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER);
        mVideoWrap.addView(mVideoView, vlp);

        mVideoPoster = new ImageView(act);
        mVideoPoster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mVideoWrap.addView(mVideoPoster, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mVideoWrap.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { toggleChrome(); }
        });

        mVideoCtrl = new LinearLayout(act);
        mVideoCtrl.setOrientation(LinearLayout.VERTICAL);
        mVideoCtrl.setPadding(12, 8, 12, 8);
        mVideoCtrl.setBackground(GalleryTheme.roundRect(0xCC1D1B24, 14f));
        LinearLayout vcRow = new LinearLayout(act);
        vcRow.setGravity(Gravity.CENTER_VERTICAL);
        mPlayBtn = theme.icon(act, R.drawable.ic_pause, GalleryTheme.INK);
        mPlayBtn.setPadding(4, 4, 4, 4);
        mPlayBtn.setBackground(GalleryTheme.pressable(theme.accent, GalleryTheme.blend(theme.accent, 0, 0.2f), 14f));
        mPlayBtn.setColorFilter(theme.accentOn, PorterDuff.Mode.SRC_IN);
        mPlayBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        vcRow.addView(mPlayBtn, new LinearLayout.LayoutParams(24, 24));

        mTimeCur = theme.label(act, "0:00", 9f, GalleryTheme.INK2, false);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tclp.leftMargin = 6;
        tclp.rightMargin = 5;
        vcRow.addView(mTimeCur, tclp);

        mVideoScrub = new GalleryTheme.M3PillSlider(act, 0, 1000, 0, false,
                new GalleryTheme.M3PillSlider.OnChange() {
                    @Override public void onValue(int val, boolean done) {
                        mTimeCur.setText(MediaItem.formatDuration(val));
                        if (done && mVideoDurMs > 0) {
                            mVideoView.seekTo(val);
                        }
                    }
                });
        mVideoScrub.setColors(theme.accent, theme.accentOn, GalleryTheme.PILL);
        vcRow.addView(mVideoScrub, new LinearLayout.LayoutParams(0, 16, 1f));

        mTimeDur = theme.label(act, "0:00", 9f, GalleryTheme.INK2, false);
        LinearLayout.LayoutParams tdlp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tdlp.leftMargin = 5;
        tdlp.rightMargin = 4;
        vcRow.addView(mTimeDur, tdlp);

        mMuteBtn = theme.icon(act, R.drawable.ic_volume_on, GalleryTheme.INK);
        mMuteBtn.setPadding(3, 3, 3, 3);
        mMuteBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        });
        vcRow.addView(mMuteBtn, new LinearLayout.LayoutParams(22, 22));
        mVideoCtrl.addView(vcRow);

        FrameLayout.LayoutParams vclp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        vclp.setMargins(8, 0, 8, 52);
        mVideoWrap.addView(mVideoCtrl, vclp);
        mStage.addView(mVideoWrap, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top translucent bar
        mTopBar = new LinearLayout(act);
        mTopBar.setOrientation(LinearLayout.HORIZONTAL);
        mTopBar.setGravity(Gravity.CENTER_VERTICAL);
        mTopBar.setPadding(4, GalleryTheme.STATUS_PAD + 2, 4, 6);
        mTopBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE6000000, 0x00000000}));

        ImageView back = theme.icon(act, R.drawable.ic_back, GalleryTheme.INK);
        back.setPadding(5, 5, 5, 5);
        back.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        mTopBar.addView(back, new LinearLayout.LayoutParams(28, 28));

        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        mTopTitle = theme.label(act, "", 10.5f, GalleryTheme.INK, true);
        mTopTitle.setSingleLine(true);
        mTopSub = theme.label(act, "", 8.8f, GalleryTheme.INK2, false);
        mTopSub.setSingleLine(true);
        titleCol.addView(mTopTitle);
        titleCol.addView(mTopSub);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = 4;
        mTopBar.addView(titleCol, tlp);

        ImageView wpBtn = theme.icon(act, R.drawable.ic_wallpaper, GalleryTheme.INK);
        wpBtn.setPadding(5, 5, 5, 5);
        wpBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                MediaItem it = current();
                if (it == null || it.isVideo) {
                    Toast.makeText(mAct, "Select a photo", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = MediaRepository.setWallpaper(mAct, it);
                Toast.makeText(mAct, ok ? "Wallpaper updated" : "Failed", Toast.LENGTH_SHORT).show();
            }
        });
        mTopBar.addView(wpBtn, new LinearLayout.LayoutParams(28, 28));

        addView(mTopBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Bottom M3 action bar: Share, Edit, Favorite, Info, Delete/Restore
        mBotBar = new LinearLayout(act);
        mBotBar.setOrientation(LinearLayout.HORIZONTAL);
        mBotBar.setGravity(Gravity.CENTER);
        mBotBar.setPadding(4, 6, 4, 8);
        mBotBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xDD000000, 0x00000000}));

        mBotBar.addView(actionBtn(R.drawable.ic_share, "Share", new OnClickListener() {
            @Override public void onClick(View v) {
                MediaItem it = current();
                if (it != null) MediaRepository.shareItems(mAct, Collections.singletonList(it));
            }
        }), new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        mEditBtn = actionBtn(R.drawable.ic_edit, "Edit", new OnClickListener() {
            @Override public void onClick(View v) {
                MediaItem it = current();
                if (it != null && !it.isVideo && !it.isTrashed) mCb.onEditRequested(it);
            }
        });
        mBotBar.addView(mEditBtn, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout favWrap = new LinearLayout(act);
        favWrap.setOrientation(LinearLayout.VERTICAL);
        favWrap.setGravity(Gravity.CENTER);
        favWrap.setPadding(2, 3, 2, 3);
        mFavIcon = theme.icon(act, R.drawable.ic_fav_outline, GalleryTheme.INK);
        favWrap.addView(mFavIcon, new LinearLayout.LayoutParams(17, 17));
        favWrap.addView(theme.label(act, "Fav", 8f, GalleryTheme.INK2, false));
        favWrap.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { toggleFavorite(); }
        });
        mBotBar.addView(favWrap, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        mBotBar.addView(actionBtn(R.drawable.ic_info, "Info", new OnClickListener() {
            @Override public void onClick(View v) { showInfoSheet(); }
        }), new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout delWrap = new LinearLayout(act);
        delWrap.setOrientation(LinearLayout.VERTICAL);
        delWrap.setGravity(Gravity.CENTER);
        delWrap.setPadding(2, 3, 2, 3);
        mDelIcon = theme.icon(act, R.drawable.ic_delete, GalleryTheme.INK);
        mDelLbl = theme.label(act, "Trash", 8f, GalleryTheme.INK2, false);
        delWrap.addView(mDelIcon, new LinearLayout.LayoutParams(17, 17));
        delWrap.addView(mDelLbl);
        delWrap.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                MediaItem it = current();
                if (it == null) return;
                if (it.isTrashed) mCb.onRestoreRequested(it);
                else mCb.onDeleteRequested(it);
            }
        });
        mDelBtn = delWrap;
        mBotBar.addView(mDelBtn, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        addView(mBotBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        // Slide-up EXIF / Details sheet
        mSheetScrim = new FrameLayout(act);
        mSheetScrim.setBackgroundColor(0x99000000);
        mSheetScrim.setVisibility(GONE);
        mSheetScrim.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { hideInfoSheet(); }
        });

        mInfoSheet = new LinearLayout(act);
        mInfoSheet.setOrientation(LinearLayout.VERTICAL);
        mInfoSheet.setPadding(12, 8, 12, 12);
        mInfoSheet.setBackground(GalleryTheme.roundRectStroke(GalleryTheme.DIALOG_BG, 18f, GalleryTheme.OUTLINE, 1));
        mInfoSheet.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {} });

        View handle = new View(act);
        handle.setBackground(GalleryTheme.roundRect(GalleryTheme.HINT, 2f));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(28, 3);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = 8;
        mInfoSheet.addView(handle, hlp);

        TextView shTitle = theme.label(act, "Details", 12f, GalleryTheme.INK, true);
        shTitle.setPadding(0, 0, 0, 6);
        mInfoSheet.addView(shTitle);

        ScrollView sv = new ScrollView(act);
        mInfoBody = new LinearLayout(act);
        mInfoBody.setOrientation(LinearLayout.VERTICAL);
        sv.addView(mInfoBody);
        mInfoSheet.addView(sv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 155));

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        slp.setMargins(6, 0, 6, 6);
        mSheetScrim.addView(mInfoSheet, slp);
        addView(mSheetScrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        setVisibility(GONE);
    }

    private LinearLayout actionBtn(int iconRes, String lbl, OnClickListener clk) {
        LinearLayout ll = new LinearLayout(mAct);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(2, 3, 2, 3);
        ll.addView(mTheme.icon(mAct, iconRes, GalleryTheme.INK), new LinearLayout.LayoutParams(17, 17));
        ll.addView(mTheme.label(mAct, lbl, 8f, GalleryTheme.INK2, false));
        ll.setOnClickListener(clk);
        return ll;
    }

    void syncTheme() {
        mImageView.setAnimScale(mTheme.animScale);
        mBackdrop.setBackgroundColor(mPrefs.viewerBg() == GalleryPrefs.BG_THEME
                ? GalleryTheme.WINDOW : GalleryTheme.VIEWER_BLACK);
        mVideoScrub.setColors(mTheme.accent, mTheme.accentOn, GalleryTheme.PILL);
        mPlayBtn.setBackground(GalleryTheme.pressable(mTheme.accent, GalleryTheme.blend(mTheme.accent, 0, 0.2f), 14f));
        mPlayBtn.setColorFilter(mTheme.accentOn, PorterDuff.Mode.SRC_IN);
        updateFavIcon();
    }

    boolean isOpen() { return getVisibility() == VISIBLE; }
    boolean isSheetOpen() { return mSheetOpen; }

    void open(List<MediaItem> items, int index, Rect originRect) {
        mItems = items;
        mIndex = Math.max(0, Math.min(items.size() - 1, index));
        mOriginRect = originRect;
        mChromeVisible = true;
        mSheetOpen = false;
        mSheetScrim.setVisibility(GONE);
        mTopBar.setAlpha(1f);
        mBotBar.setAlpha(1f);
        mBackdrop.setAlpha(1f);
        setVisibility(VISIBLE);
        showCurrent();

        long dur = mTheme.ms(220);
        if (dur > 0 && originRect != null && !originRect.isEmpty()) {
            mStage.setPivotX(originRect.centerX());
            mStage.setPivotY(originRect.centerY());
            mStage.setScaleX(0.32f);
            mStage.setScaleY(0.32f);
            mBackdrop.setAlpha(0f);
            mStage.animate().scaleX(1f).scaleY(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
            mBackdrop.animate().alpha(1f).setDuration(dur).start();
        } else {
            mStage.setScaleX(1f);
            mStage.setScaleY(1f);
        }
    }

    void updateList(List<MediaItem> items, int nextIndex) {
        mItems = items;
        if (mItems == null || mItems.isEmpty()) {
            close();
            return;
        }
        mIndex = Math.max(0, Math.min(mItems.size() - 1, nextIndex));
        showCurrent();
    }

    void refreshCurrent() {
        if (isOpen()) showCurrent();
    }

    void close() {
        stopVideo();
        hideInfoSheet();
        long dur = mTheme.ms(180);
        if (dur > 0 && mOriginRect != null && !mOriginRect.isEmpty()) {
            mStage.animate().scaleX(0.35f).scaleY(0.35f).alpha(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2f))
                    .setListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator a) {
                            mStage.animate().setListener(null);
                            finishClose();
                        }
                    }).start();
            mBackdrop.animate().alpha(0f).setDuration(dur).start();
        } else {
            finishClose();
        }
    }

    private void finishClose() {
        setVisibility(GONE);
        mStage.setAlpha(1f);
        mStage.setScaleX(1f);
        mStage.setScaleY(1f);
        mImageView.setBitmap(null);
        if (mCurrentBmp != null && !mCurrentBmp.isRecycled()) {
            mCurrentBmp.recycle();
            mCurrentBmp = null;
        }
        mCb.onClosed();
    }

    private MediaItem current() {
        if (mItems == null || mItems.isEmpty() || mIndex < 0 || mIndex >= mItems.size()) return null;
        return mItems.get(mIndex);
    }

    private void showCurrent() {
        stopVideo();
        final MediaItem it = current();
        if (it == null) return;

        mTopTitle.setText(new SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date(it.dateTaken)));
        mTopSub.setText(new SimpleDateFormat("h:mm a", Locale.US).format(new Date(it.dateTaken))
                + (mItems.size() > 1 ? (" · " + (mIndex + 1) + "/" + mItems.size()) : ""));
        mEditBtn.setVisibility((it.isVideo || it.isTrashed) ? GONE : VISIBLE);
        if (it.isTrashed) {
            mDelIcon.setImageResource(R.drawable.ic_restore);
            mDelLbl.setText("Restore");
        } else {
            mDelIcon.setImageResource(R.drawable.ic_delete);
            mDelLbl.setText(mPrefs.trashEnabled() ? "Trash" : "Delete");
        }
        updateFavIcon();

        if (it.isVideo) {
            mImageView.setVisibility(GONE);
            mVideoWrap.setVisibility(VISIBLE);
            mVideoPoster.setVisibility(VISIBLE);
            Bitmap poster = ThumbCache.get(mAct).peek(it, 120);
            if (poster != null) mVideoPoster.setImageBitmap(poster);
            else mVideoPoster.setImageDrawable(null);
            mMuted = mPrefs.videoMuteDefault();
            mMuteBtn.setImageResource(mMuted ? R.drawable.ic_volume_off : R.drawable.ic_volume_on);
            mVideoCtrl.setVisibility(mChromeVisible ? VISIBLE : GONE);
            mVideoView.setVideoURI(Uri.fromFile(new File(it.path)));
            mVideoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    mMediaPlayer = mp;
                    mVideoDurMs = Math.max(1, mp.getDuration());
                    mVideoScrub.setRange(0, mVideoDurMs, 0);
                    mTimeDur.setText(MediaItem.formatDuration(mVideoDurMs));
                    mTimeCur.setText("0:00");
                    mp.setLooping(true);
                    float vol = mMuted ? 0f : 1f;
                    mp.setVolume(vol, vol);
                    mVideoPoster.setVisibility(GONE);
                    if (mPrefs.videoAutoPlay()) {
                        mVideoView.start();
                        mPlayBtn.setImageResource(R.drawable.ic_pause);
                        mHandler.post(mVideoTick);
                    } else {
                        mVideoView.seekTo(100);
                        mPlayBtn.setImageResource(R.drawable.ic_play);
                    }
                }
            });
            mVideoView.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    Toast.makeText(mAct, "Cannot play video", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        } else {
            mVideoWrap.setVisibility(GONE);
            mImageView.setVisibility(VISIBLE);
            mImageView.resetZoom();
            Bitmap prev = mCurrentBmp;
            mCurrentBmp = ThumbCache.decodeSampled(it.path, 480, 640, true);
            mImageView.setBitmap(mCurrentBmp);
            if (prev != null && prev != mCurrentBmp && !prev.isRecycled()) prev.recycle();
        }
    }

    private void stopVideo() {
        mHandler.removeCallbacks(mVideoTick);
        mMediaPlayer = null;
        mVideoDurMs = 0;
        try {
            if (mVideoView.isPlaying()) mVideoView.stopPlayback();
        } catch (Throwable ignored) {}
    }

    private void togglePlay() {
        if (mVideoView.isPlaying()) {
            mVideoView.pause();
            mPlayBtn.setImageResource(R.drawable.ic_play);
            mHandler.removeCallbacks(mVideoTick);
        } else {
            mVideoView.start();
            mPlayBtn.setImageResource(R.drawable.ic_pause);
            mHandler.post(mVideoTick);
        }
    }

    private void toggleMute() {
        mMuted = !mMuted;
        mMuteBtn.setImageResource(mMuted ? R.drawable.ic_volume_off : R.drawable.ic_volume_on);
        if (mMediaPlayer != null) {
            float v = mMuted ? 0f : 1f;
            try { mMediaPlayer.setVolume(v, v); } catch (Throwable ignored) {}
        }
    }

    private void toggleFavorite() {
        MediaItem it = current();
        if (it == null || it.isTrashed) return;
        it.isFavorite = mPrefs.toggleFavorite(it.path);
        updateFavIcon();
        long d = mTheme.ms(180);
        if (d > 0) {
            mFavIcon.setScaleX(0.65f);
            mFavIcon.setScaleY(0.65f);
            mFavIcon.animate().scaleX(1f).scaleY(1f).setDuration(d)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        }
        mCb.onDataChanged();
    }

    private void updateFavIcon() {
        MediaItem it = current();
        boolean fav = it != null && it.isFavorite;
        mFavIcon.setImageResource(fav ? R.drawable.ic_fav_filled : R.drawable.ic_fav_outline);
        mFavIcon.setColorFilter(fav ? mTheme.accent : GalleryTheme.INK, PorterDuff.Mode.SRC_IN);
    }

    private void toggleChrome() {
        mChromeVisible = !mChromeVisible;
        float a = mChromeVisible ? 1f : 0f;
        long d = mTheme.ms(150);
        mTopBar.animate().alpha(a).setDuration(d).start();
        mBotBar.animate().alpha(a).setDuration(d).start();
        mTopBar.setVisibility(mChromeVisible ? VISIBLE : GONE);
        mBotBar.setVisibility(mChromeVisible ? VISIBLE : GONE);
        if (mVideoWrap.getVisibility() == VISIBLE) {
            mVideoCtrl.setVisibility(mChromeVisible ? VISIBLE : GONE);
        }
    }

    void showInfoSheet() {
        MediaItem it = current();
        if (it == null) return;
        mInfoBody.removeAllViews();
        addDetailRow("Name", it.name);
        addDetailRow("Date", new SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.US)
                .format(new Date(it.dateTaken)));
        String res = (it.width > 0 && it.height > 0) ? (it.width + " × " + it.height) : "Unknown";
        addDetailRow("Resolution", res);
        addDetailRow("Size", MediaItem.formatSize(it.size));
        if (it.isVideo && it.durationMs > 0) {
            addDetailRow("Duration", MediaItem.formatDuration(it.durationMs));
        }
        addDetailRow("Type", it.mimeType != null ? it.mimeType : "unknown");
        addDetailRow("Path", it.origPath != null ? it.origPath : it.path);

        if (!it.isVideo) {
            try {
                ExifInterface ex = new ExifInterface(it.path);
                String make = ex.getAttribute(ExifInterface.TAG_MAKE);
                String model = ex.getAttribute(ExifInterface.TAG_MODEL);
                String cam = ((make != null ? make + " " : "") + (model != null ? model : "")).trim();
                if (cam.length() > 0) addDetailRow("Camera", cam);
                String ap = ex.getAttribute(ExifInterface.TAG_APERTURE);
                String exp = ex.getAttribute(ExifInterface.TAG_EXPOSURE_TIME);
                String iso = ex.getAttribute(ExifInterface.TAG_ISO);
                String fl = ex.getAttribute(ExifInterface.TAG_FOCAL_LENGTH);
                StringBuilder sb = new StringBuilder();
                if (ap != null && ap.length() > 0) sb.append("ƒ/").append(ap);
                if (exp != null && exp.length() > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(exp).append("s");
                }
                if (iso != null && iso.length() > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append("ISO ").append(iso);
                }
                if (fl != null && fl.length() > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(fl);
                }
                if (sb.length() > 0) addDetailRow("Exposure", sb.toString());
            } catch (Throwable ignored) {}
        }

        mSheetOpen = true;
        mSheetScrim.setVisibility(VISIBLE);
        long d = mTheme.ms(200);
        if (d > 0) {
            mInfoSheet.setTranslationY(180f);
            mInfoSheet.animate().translationY(0f).setDuration(d)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        } else {
            mInfoSheet.setTranslationY(0f);
        }
    }

    private void addDetailRow(String k, String v) {
        LinearLayout r = new LinearLayout(mAct);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, 4, 0, 5);
        r.addView(mTheme.label(mAct, k, 8.8f, GalleryTheme.HINT, true));
        TextView tv = mTheme.label(mAct, v, 10f, GalleryTheme.INK, false);
        tv.setPadding(0, 1, 0, 0);
        r.addView(tv);
        mInfoBody.addView(r);
    }

    void hideInfoSheet() {
        mSheetOpen = false;
        mSheetScrim.setVisibility(GONE);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (mSheetOpen || mItems == null || mItems.size() <= 1) return false;
        if (mImageView.getVisibility() == VISIBLE && mImageView.isZoomed()) return false;
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            mSwipeStartX = ev.getX();
            mSwipeStartY = ev.getY();
            mSwiping = false;
        } else if (a == MotionEvent.ACTION_MOVE) {
            float dx = ev.getX() - mSwipeStartX;
            float dy = ev.getY() - mSwipeStartY;
            if (Math.abs(dx) > 24f && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                mSwiping = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!mSwiping) return super.onTouchEvent(ev);
        if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            float dx = ev.getX() - mSwipeStartX;
            mSwiping = false;
            if (dx < -40f && mIndex < mItems.size() - 1) {
                mIndex++;
                showCurrent();
            } else if (dx > 40f && mIndex > 0) {
                mIndex--;
                showCurrent();
            }
            return true;
        }
        return true;
    }
}
