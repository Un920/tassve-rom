package com.tassve.music;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Binder;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Minimal MediaPlayer playback service with shade-friendly Prev/Play-Pause/Next
 * notification controls. Stops cleanly when dismissed or idle.
 */
public final class MusicService extends Service implements MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
    static final String ACTION_PLAY_PAUSE = "com.tassve.music.ACTION_PLAY_PAUSE";
    static final String ACTION_NEXT = "com.tassve.music.ACTION_NEXT";
    static final String ACTION_PREV = "com.tassve.music.ACTION_PREV";
    static final String ACTION_STOP = "com.tassve.music.ACTION_STOP";
    static final String ACTION_STATE = "com.tassve.music.ACTION_STATE";
    private static final int NOTIF_ID = 4520;

    static final class Track {
        final String path;
        final String title;
        final String artist;
        final long durationMs;

        Track(String path, String title, String artist, long durationMs) {
            this.path = path;
            this.title = title == null ? "Track" : title;
            this.artist = artist == null ? "Unknown artist" : artist;
            this.durationMs = durationMs;
        }
    }

    final class LocalBinder extends Binder {
        MusicService service() {
            return MusicService.this;
        }
    }

    private final IBinder mBinder = new LocalBinder();
    private MediaPlayer mPlayer;
    private Track[] mQueue = new Track[0];
    private int mIndex = -1;
    private boolean mPrepared = false;

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_PLAY_PAUSE.equals(a)) {
                togglePlayPause();
            } else if (ACTION_NEXT.equals(a)) {
                next();
            } else if (ACTION_PREV.equals(a)) {
                prev();
            } else if (ACTION_STOP.equals(a)) {
                stopPlayback();
                stopForeground(true);
                stopSelf();
            }
        }
        return START_NOT_STICKY;
    }

    void playQueue(Track[] queue, int index) {
        if (queue == null || queue.length == 0) return;
        mQueue = queue;
        mIndex = Math.max(0, Math.min(index, queue.length - 1));
        startCurrent();
    }

    void playUri(Uri uri, String title) {
        if (uri == null) return;
        mQueue = new Track[] { new Track(uri.toString(), title != null ? title : "Audio", "External file", 0L) };
        mIndex = 0;
        startCurrent();
    }

    private void startCurrent() {
        releasePlayer();
        if (mIndex < 0 || mIndex >= mQueue.length) return;
        Track t = mQueue[mIndex];
        try {
            mPlayer = new MediaPlayer();
            mPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mPlayer.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            mPlayer.setOnCompletionListener(this);
            mPlayer.setOnErrorListener(this);
            if (t.path.startsWith("content://") || t.path.startsWith("file://")) {
                mPlayer.setDataSource(this, Uri.parse(t.path));
            } else {
                mPlayer.setDataSource(t.path);
            }
            mPlayer.prepare();
            mPrepared = true;
            mPlayer.start();
            updateNotification();
            notifyState();
        } catch (Throwable ignored) {
            releasePlayer();
            notifyState();
        }
    }

    void togglePlayPause() {
        if (mPlayer == null || !mPrepared) {
            if (mQueue.length > 0 && mIndex >= 0) startCurrent();
            return;
        }
        try {
            if (mPlayer.isPlaying()) {
                mPlayer.pause();
            } else {
                mPlayer.start();
            }
            updateNotification();
            notifyState();
        } catch (Throwable ignored) {
        }
    }

    void next() {
        if (mQueue.length == 0) return;
        mIndex = (mIndex + 1) % mQueue.length;
        startCurrent();
    }

    void prev() {
        if (mQueue.length == 0) return;
        if (positionMs() > 3000) {
            seekTo(0);
            return;
        }
        mIndex = (mIndex - 1 + mQueue.length) % mQueue.length;
        startCurrent();
    }

    void seekTo(int ms) {
        if (mPlayer != null && mPrepared) {
            try {
                mPlayer.seekTo(Math.max(0, ms));
            } catch (Throwable ignored) {
            }
        }
    }

    boolean isPlaying() {
        if (mPlayer == null || !mPrepared) return false;
        try {
            return mPlayer.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    int positionMs() {
        if (mPlayer == null || !mPrepared) return 0;
        try {
            return mPlayer.getCurrentPosition();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    int durationMs() {
        if (mPlayer != null && mPrepared) {
            try {
                return mPlayer.getDuration();
            } catch (Throwable ignored) {
            }
        }
        Track t = currentTrack();
        return t != null ? (int) t.durationMs : 0;
    }

    Track currentTrack() {
        return (mIndex >= 0 && mIndex < mQueue.length) ? mQueue[mIndex] : null;
    }

    private void stopPlayback() {
        releasePlayer();
        notifyState();
    }

    private void releasePlayer() {
        mPrepared = false;
        if (mPlayer != null) {
            try {
                mPlayer.stop();
            } catch (Throwable ignored) {
            }
            try {
                mPlayer.release();
            } catch (Throwable ignored) {
            }
            mPlayer = null;
        }
    }

    private void updateNotification() {
        Track t = currentTrack();
        if (t == null) {
            stopForeground(true);
            return;
        }
        Intent open = new Intent(this, MusicActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT);

        PendingIntent prevPi = servicePi(ACTION_PREV, 2);
        PendingIntent ppPi = servicePi(ACTION_PLAY_PAUSE, 3);
        PendingIntent nextPi = servicePi(ACTION_NEXT, 4);
        PendingIntent stopPi = servicePi(ACTION_STOP, 5);

        boolean playing = isPlaying();
        Notification.Builder b = new Notification.Builder(this)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(t.title)
                .setContentText(t.artist)
                .setContentIntent(openPi)
                .setDeleteIntent(stopPi)
                .setOngoing(playing)
                .addAction(android.R.drawable.ic_media_previous, "Prev", prevPi)
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "Pause" : "Play", ppPi)
                .addAction(android.R.drawable.ic_media_next, "Next", nextPi);

        Notification n = b.build();
        if (playing) {
            startForeground(NOTIF_ID, n);
        } else {
            stopForeground(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, n);
        }
    }

    private PendingIntent servicePi(String action, int req) {
        Intent i = new Intent(this, MusicService.class);
        i.setAction(action);
        return PendingIntent.getService(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void notifyState() {
        sendBroadcast(new Intent(ACTION_STATE));
    }

    @Override
    public void onCompletion(MediaPlayer mp) {
        if (mQueue.length > 1) {
            next();
        } else {
            notifyState();
            updateNotification();
        }
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        releasePlayer();
        notifyState();
        return true;
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }
}
