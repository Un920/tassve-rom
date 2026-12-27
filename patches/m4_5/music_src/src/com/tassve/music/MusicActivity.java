package com.tassve.music;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ultra-lean zero-dependency Mini Pixel Music player for 240x320 LDPI.
 * Scans MediaStore.Audio.Media (Tracks / Folders), renders a rounded art card,
 * pill transport controls, SeekBar, and live ACTION_THEME_CHANGED accenting.
 */
public final class MusicActivity extends Activity {
    private static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";
    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_PILL = 0xFF2B2933;
    private static final int SURFACE_PILL_PRS = 0xFF3A3746;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_HINT = 0xFF847F90;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;

    private Typeface mBold;
    private Typeface mNormal;
    private final Handler mHandler = new Handler();

    private MusicService mService;
    private boolean mBound = false;
    private boolean mVisible = false;
    private boolean mRegistered = false;
    private boolean mSeeking = false;
    private boolean mFoldersTab = false;

    private final List<MusicService.Track> mTracks = new ArrayList<MusicService.Track>();
    private final Map<String, List<MusicService.Track>> mFolders = new LinkedHashMap<String, List<MusicService.Track>>();

    private ArtPlaceholderView mArtView;
    private TextView mTrackTitle;
    private TextView mTrackArtist;
    private SeekBar mSeekBar;
    private TextView mTimeCur;
    private TextView mTimeDur;
    private TextView mBtnPlay;
    private TextView mTabTracks;
    private TextView mTabFolders;
    private LinearLayout mListBox;

    private final ServiceConnection mConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mService = ((MusicService.LocalBinder) binder).service();
            mBound = true;
            handleExternalIntent(getIntent());
            refreshNowPlaying();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mBound = false;
            mService = null;
        }
    };

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ACTION_THEME_CHANGED.equals(intent.getAction())) {
                loadTheme(intent);
                applyTheme();
            } else {
                refreshNowPlaying();
            }
        }
    };

    private final Runnable mProgressTick = new Runnable() {
        @Override
        public void run() {
            if (!mVisible || mService == null || !mService.isPlaying()) return;
            if (!mSeeking) {
                int pos = mService.positionMs();
                int dur = mService.durationMs();
                mSeekBar.setMax(Math.max(1, dur));
                mSeekBar.setProgress(pos);
                mTimeCur.setText(fmtMs(pos));
                mTimeDur.setText(fmtMs(dur));
            }
            mHandler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNormal = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE_WINDOW);
        root.setPadding(8, 6, 8, 6);

        // Now playing card (rounded #1D1B24)
        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setBackground(roundRect(SURFACE_CARD, 14, OUTLINE, 1));
        player.setPadding(10, 8, 10, 8);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        mArtView = new ArtPlaceholderView(this);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(42, 42);
        alp.rightMargin = 10;
        topRow.addView(mArtView, alp);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        mTrackTitle = new TextView(this);
        mTrackTitle.setTypeface(mBold);
        mTrackTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        mTrackTitle.setTextColor(INK_PRIMARY);
        mTrackTitle.setSingleLine(true);
        mTrackTitle.setText("No track playing");
        meta.addView(mTrackTitle);

        mTrackArtist = new TextView(this);
        mTrackArtist.setTypeface(mNormal);
        mTrackArtist.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mTrackArtist.setTextColor(INK_SECONDARY);
        mTrackArtist.setSingleLine(true);
        mTrackArtist.setText("Mini Pixel Music");
        meta.addView(mTrackArtist);
        topRow.addView(meta, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        player.addView(topRow);

        mSeekBar = new SeekBar(this);
        mSeekBar.setPadding(6, 4, 6, 2);
        mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) mTimeCur.setText(fmtMs(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                mSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                mSeeking = false;
                if (mService != null) mService.seekTo(sb.getProgress());
            }
        });
        player.addView(mSeekBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 18));

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        mTimeCur = new TextView(this);
        mTimeCur.setText("0:00");
        mTimeCur.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mTimeCur.setTextColor(INK_HINT);
        timeRow.addView(mTimeCur, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mTimeDur = new TextView(this);
        mTimeDur.setText("0:00");
        mTimeDur.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mTimeDur.setTextColor(INK_HINT);
        timeRow.addView(mTimeDur);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = 6;
        player.addView(timeRow, tlp);

        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);
        TextView btnPrev = makePill("Prev", 11f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mService != null) mService.prev();
            }
        });
        mBtnPlay = makePill("Play", 11.5f, mAccent, mAccent, mAccentOn);
        mBtnPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mService == null) return;
                if (mService.currentTrack() == null && !mTracks.isEmpty()) {
                    mService.playQueue(mTracks.toArray(new MusicService.Track[0]), 0);
                } else {
                    mService.togglePlayPause();
                }
            }
        });
        TextView btnNext = makePill("Next", 11f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mService != null) mService.next();
            }
        });
        ctrls.addView(btnPrev, new LinearLayout.LayoutParams(0, 28, 1f));
        ctrls.addView(new View(this), new LinearLayout.LayoutParams(6, 1));
        ctrls.addView(mBtnPlay, new LinearLayout.LayoutParams(0, 28, 1.3f));
        ctrls.addView(new View(this), new LinearLayout.LayoutParams(6, 1));
        ctrls.addView(btnNext, new LinearLayout.LayoutParams(0, 28, 1f));
        player.addView(ctrls);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = 6;
        root.addView(player, plp);

        // Tabs: Tracks / Folders
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        mTabTracks = makePill("Tracks", 11f, SURFACE_CARD, SURFACE_PILL_PRS, INK_PRIMARY);
        mTabFolders = makePill("Folders", 11f, SURFACE_CARD, SURFACE_PILL_PRS, INK_SECONDARY);
        mTabTracks.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mFoldersTab = false;
                styleTabs();
                renderList();
            }
        });
        mTabFolders.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mFoldersTab = true;
                styleTabs();
                renderList();
            }
        });
        tabs.addView(mTabTracks, new LinearLayout.LayoutParams(0, 24, 1f));
        tabs.addView(new View(this), new LinearLayout.LayoutParams(6, 1));
        tabs.addView(mTabFolders, new LinearLayout.LayoutParams(0, 24, 1f));
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        tabLp.bottomMargin = 6;
        root.addView(tabs, tabLp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        mListBox = new LinearLayout(this);
        mListBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(mListBox);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        applyTheme();
        scanMediaStore();
        renderList();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent svc = new Intent(this, MusicService.class);
        bindService(svc, mConn, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mBound) {
            unbindService(mConn);
            mBound = false;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mVisible = true;
        if (!mRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_THEME_CHANGED);
            f.addAction(MusicService.ACTION_STATE);
            registerReceiver(mReceiver, f);
            mRegistered = true;
        }
        loadTheme(null);
        applyTheme();
        refreshNowPlaying();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mVisible = false;
        mHandler.removeCallbacks(mProgressTick);
        if (mRegistered) {
            try {
                unregisterReceiver(mReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mRegistered = false;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleExternalIntent(intent);
    }

    private void handleExternalIntent(Intent intent) {
        if (intent == null || mService == null) return;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            Uri u = intent.getData();
            mService.playUri(u, u.getLastPathSegment());
            intent.setData(null);
        }
    }

    private void scanMediaStore() {
        mTracks.clear();
        mFolders.clear();
        Cursor c = null;
        try {
            String[] proj = new String[] {
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DURATION
            };
            c = getContentResolver().query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    proj,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0",
                    null,
                    MediaStore.Audio.Media.TITLE + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String path = c.getString(0);
                    if (path == null || path.length() == 0) continue;
                    String title = c.getString(1);
                    String artist = c.getString(2);
                    long dur = c.getLong(3);
                    MusicService.Track t = new MusicService.Track(path, title, artist, dur);
                    mTracks.add(t);
                    File parent = new File(path).getParentFile();
                    String fName = parent != null ? parent.getName() : "Internal";
                    List<MusicService.Track> fl = mFolders.get(fName);
                    if (fl == null) {
                        fl = new ArrayList<MusicService.Track>();
                        mFolders.put(fName, fl);
                    }
                    fl.add(t);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
    }

    private void renderList() {
        mListBox.removeAllViews();
        if (mTracks.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No audio files found.\nAdd music to /sdcard/Music.");
            empty.setTypeface(mNormal);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
            empty.setTextColor(INK_HINT);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(12, 32, 12, 32);
            mListBox.addView(empty);
            return;
        }
        if (!mFoldersTab) {
            final MusicService.Track[] arr = mTracks.toArray(new MusicService.Track[0]);
            for (int i = 0; i < arr.length; i++) {
                final int idx = i;
                final MusicService.Track t = arr[i];
                mListBox.addView(makeRow(t.title, t.artist + " · " + fmtMs(t.durationMs), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mService != null) mService.playQueue(arr, idx);
                    }
                }));
            }
        } else {
            for (Map.Entry<String, List<MusicService.Track>> e : mFolders.entrySet()) {
                final List<MusicService.Track> fl = e.getValue();
                mListBox.addView(makeRow(e.getKey(), fl.size() + " tracks", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mService != null) {
                            mService.playQueue(fl.toArray(new MusicService.Track[0]), 0);
                        }
                    }
                }));
            }
        }
    }

    private View makeRow(String title, String sub, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(pillSelector(SURFACE_CARD, SURFACE_PILL, 10));
        row.setPadding(10, 6, 10, 6);
        row.setOnClickListener(click);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        t1.setTextColor(INK_PRIMARY);
        t1.setSingleLine(true);
        row.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(sub);
        t2.setTypeface(mNormal);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        t2.setTextColor(INK_SECONDARY);
        t2.setSingleLine(true);
        row.addView(t2);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 4;
        row.setLayoutParams(lp);
        return row;
    }

    private void refreshNowPlaying() {
        mHandler.removeCallbacks(mProgressTick);
        if (mService == null) return;
        MusicService.Track t = mService.currentTrack();
        boolean playing = mService.isPlaying();
        if (t != null) {
            mTrackTitle.setText(t.title);
            mTrackArtist.setText(t.artist);
            int dur = mService.durationMs();
            int pos = mService.positionMs();
            mSeekBar.setMax(Math.max(1, dur));
            mSeekBar.setProgress(pos);
            mTimeCur.setText(fmtMs(pos));
            mTimeDur.setText(fmtMs(dur));
        }
        mBtnPlay.setText(playing ? "Pause" : "Play");
        if (playing && mVisible) {
            mHandler.postDelayed(mProgressTick, 500L);
        }
    }

    private void applyTheme() {
        mArtView.setAccent(mAccent);
        mBtnPlay.setBackground(pillSelector(mAccent, mix(mAccent, 0xFFFFFFFF, 0.16f), 14));
        mBtnPlay.setTextColor(mAccentOn);
        styleTabs();
    }

    private void styleTabs() {
        if (!mFoldersTab) {
            mTabTracks.setBackground(roundRect(mix(SURFACE_CARD, mAccent, 0.25f), 12, 0, 0));
            mTabTracks.setTextColor(mAccent);
            mTabFolders.setBackground(roundRect(SURFACE_CARD, 12, 0, 0));
            mTabFolders.setTextColor(INK_SECONDARY);
        } else {
            mTabFolders.setBackground(roundRect(mix(SURFACE_CARD, mAccent, 0.25f), 12, 0, 0));
            mTabFolders.setTextColor(mAccent);
            mTabTracks.setBackground(roundRect(SURFACE_CARD, 12, 0, 0));
            mTabTracks.setTextColor(INK_SECONDARY);
        }
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String aHex = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String oHex = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            if (extra.hasExtra("accent_color")) aHex = extra.getStringExtra("accent_color");
            if (extra.hasExtra("accent_on_color")) oHex = extra.getStringExtra("accent_on_color");
        }
        try {
            mAccent = Color.parseColor(aHex.trim());
        } catch (Throwable ignored) {
            mAccent = 0xFFD0BCFF;
        }
        try {
            mAccentOn = Color.parseColor(oHex.trim());
        } catch (Throwable ignored) {
            mAccentOn = 0xFF381E72;
        }
    }

    private TextView makePill(String txt, float px, int bg, int prs, int fg) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setTextColor(fg);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setBackground(pillSelector(bg, prs, 14));
        tv.setClickable(true);
        return tv;
    }

    private static String fmtMs(long ms) {
        if (ms < 0) ms = 0;
        long sec = ms / 1000L;
        return String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L);
    }

    private static StateListDrawable pillSelector(int n, int p, float r) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] { android.R.attr.state_pressed }, roundRect(p, r, 0, 0));
        sld.addState(new int[] {}, roundRect(n, r, 0, 0));
        return sld;
    }

    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(r);
        if (sw > 0) gd.setStroke(sw, stroke);
        return gd;
    }

    private static int mix(int a, int b, float w) {
        float inv = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * inv + Color.red(b) * w),
                Math.round(Color.green(a) * inv + Color.green(b) * w),
                Math.round(Color.blue(a) * inv + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : v.trim();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static final class ArtPlaceholderView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private int mAccent = 0xFFD0BCFF;

        ArtPlaceholderView(Context c) {
            super(c);
        }

        void setAccent(int accent) {
            mAccent = accent;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            mRect.set(0, 0, w, h);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mix(0xFF1D1B24, mAccent, 0.28f));
            canvas.drawRoundRect(mRect, 10f, 10f, mPaint);
            mPaint.setColor(mAccent);
            canvas.drawCircle(w * 0.36f, h * 0.67f, w * 0.10f, mPaint);
            canvas.drawCircle(w * 0.64f, h * 0.60f, w * 0.10f, mPaint);
            mPaint.setStrokeWidth(3f);
            canvas.drawLine(w * 0.43f, h * 0.65f, w * 0.43f, h * 0.30f, mPaint);
            canvas.drawLine(w * 0.71f, h * 0.58f, w * 0.71f, h * 0.24f, mPaint);
            mPaint.setStrokeWidth(4f);
            canvas.drawLine(w * 0.42f, h * 0.30f, w * 0.72f, h * 0.24f, mPaint);
        }
    }
}
