package com.tassve.clock;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Vibrator;

/**
 * Shared looping alarm/timer audio & vibration controller (STREAM_ALARM, API 19).
 */
final class AlarmKlaxon {
    private static MediaPlayer sPlayer;
    private static Vibrator sVibrator;

    private AlarmKlaxon() {}

    static synchronized void start(Context ctx) {
        stop();
        Context app = ctx.getApplicationContext();
        try {
            sVibrator = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
            if (sVibrator != null) {
                sVibrator.vibrate(new long[] { 0, 500, 400 }, 0);
            }
        } catch (Throwable ignored) {}

        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (uri != null) {
                MediaPlayer mp = new MediaPlayer();
                mp.setAudioStreamType(AudioManager.STREAM_ALARM);
                mp.setDataSource(app, uri);
                mp.setLooping(true);
                mp.prepare();
                mp.start();
                sPlayer = mp;
            }
        } catch (Throwable ignored) {
            stopPlayerOnly();
        }
    }

    static synchronized void stop() {
        stopPlayerOnly();
        try {
            if (sVibrator != null) { sVibrator.cancel(); sVibrator = null; }
        } catch (Throwable ignored) { sVibrator = null; }
    }

    private static void stopPlayerOnly() {
        if (sPlayer != null) {
            try { if (sPlayer.isPlaying()) sPlayer.stop(); } catch (Throwable ignored) {}
            try { sPlayer.release(); } catch (Throwable ignored) {}
            sPlayer = null;
        }
    }
}
