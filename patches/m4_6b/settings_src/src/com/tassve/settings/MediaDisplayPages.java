package com.tassve.settings;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Native M3 sub-screens for Sound & vibration, Display, Lockscreen, and Wallpaper & style.
 * Zero stock KitKat Settings.apk fallbacks!
 */
final class MediaDisplayPages {
    private static Ringtone sPreviewRing;

    static void stopPreview() {
        if (sPreviewRing != null) {
            try { if (sPreviewRing.isPlaying()) sPreviewRing.stop(); } catch (Throwable ignored) {}
            sPreviewRing = null;
        }
    }

    static void renderSound(final SettingsActivity act, LinearLayout content) {
        final AudioManager am = (AudioManager) act.getSystemService(SettingsActivity.AUDIO_SERVICE);
        if (am == null) {
            content.addView(M3Ui.makeEmptyText(act, "Audio service unavailable", act.mNorm));
            return;
        }

        // 1. Ring / Vibrate / Silent segmented pill (updates in place!)
        M3Ui.addSectionHeader(act, content, "Ring mode", act.mStore.accent, act.mBold);
        final int[] modes = { AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT };
        final String[] modeLbls = { "Ring", "Vibrate", "Silent" };
        final TextView[] modeBtns = new TextView[3];
        LinearLayout seg = new LinearLayout(act);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            final int m = modes[i];
            modeBtns[i] = M3Ui.makePillBtn(act, modeLbls[i], am.getRingerMode() == m,
                    act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            try { am.setRingerMode(m); } catch (Throwable ignored) {}
                            for (int j = 0; j < 3; j++) {
                                boolean on = (j == idx);
                                modeBtns[j].setBackground(M3Ui.pillBg(
                                        on ? act.mStore.accent : M3Ui.PILL,
                                        on ? M3Ui.mix(act.mStore.accent, M3Ui.INK, 0.2f) : M3Ui.CARD_PRESS, 14f));
                                modeBtns[j].setTextColor(on ? act.mStore.accentOn : M3Ui.INK);
                            }
                        }
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 28, 1f);
            if (i < 2) lp.rightMargin = 4;
            seg.addView(modeBtns[i], lp);
        }
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        sLp.bottomMargin = 10;
        content.addView(seg, sLp);

        // 1b. Default volume control (Ring vs Media)
        M3Ui.addSectionHeader(act, content, "Default volume control", act.mStore.accent, act.mBold);
        final int curDefMedia = SettingsStore.getInt(act.getContentResolver(), "tassve_volume_default_media", 0) != 0 ? 1 : 0;
        final String[] defLbls = { "Ring", "Media" };
        final TextView[] defBtns = new TextView[2];
        LinearLayout defSeg = new LinearLayout(act);
        defSeg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            defBtns[i] = M3Ui.makePillBtn(act, defLbls[i], curDefMedia == idx,
                    act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            act.mStore.putSysInt("tassve_volume_default_media", idx);
                            for (int j = 0; j < 2; j++) {
                                boolean on = (j == idx);
                                defBtns[j].setBackground(M3Ui.pillBg(
                                        on ? act.mStore.accent : M3Ui.PILL,
                                        on ? M3Ui.mix(act.mStore.accent, M3Ui.INK, 0.2f) : M3Ui.CARD_PRESS, 14f));
                                defBtns[j].setTextColor(on ? act.mStore.accentOn : M3Ui.INK);
                            }
                        }
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 28, 1f);
            if (i == 0) lp.rightMargin = 4;
            defSeg.addView(defBtns[i], lp);
        }
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        dLp.bottomMargin = 10;
        content.addView(defSeg, dLp);

        // 2. Thick M3 full-height volume pill sliders
        M3Ui.addSectionHeader(act, content, "Volumes", act.mStore.accent, act.mBold);
        LinearLayout volCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        addVolSlider(act, volCard, am, "Media", AudioManager.STREAM_MUSIC, R.drawable.ic_volume, false);
        addVolSlider(act, volCard, am, "Call", AudioManager.STREAM_VOICE_CALL, R.drawable.ic_volume, false);
        addVolSlider(act, volCard, am, "Ring", AudioManager.STREAM_RING, R.drawable.ic_ringtone, false);
        addVolSlider(act, volCard, am, "Notification", AudioManager.STREAM_NOTIFICATION, R.drawable.ic_notifications, false);
        addVolSlider(act, volCard, am, "Alarm", AudioManager.STREAM_ALARM, R.drawable.ic_clock, true);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.bottomMargin = 10;
        content.addView(volCard, vLp);

        // 3. Native Ringtone & Notification pickers
        M3Ui.addSectionHeader(act, content, "Sounds", act.mStore.accent, act.mBold);
        M3Ui.Group tones = new M3Ui.Group(act);
        final View ringRow = M3Ui.makeRow(act, "Phone ringtone",
                currentToneName(act, RingtoneManager.TYPE_RINGTONE),
                R.drawable.ic_ringtone, 0xFFC6A0F6, act.mBold, act.mNorm, true, null);
        ringRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showTonePicker(act, RingtoneManager.TYPE_RINGTONE, "Phone ringtone", (TextView) ringRow.getTag());
            }
        });
        tones.add(ringRow);
        final View notifRow = M3Ui.makeRow(act, "Notification sound",
                currentToneName(act, RingtoneManager.TYPE_NOTIFICATION),
                R.drawable.ic_notifications, 0xFFC6A0F6, act.mBold, act.mNorm, true, null);
        notifRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showTonePicker(act, RingtoneManager.TYPE_NOTIFICATION, "Notification sound", (TextView) notifRow.getTag());
            }
        });
        tones.add(notifRow);
        final View alarmRow = M3Ui.makeRow(act, "Default alarm sound",
                currentToneName(act, RingtoneManager.TYPE_ALARM),
                R.drawable.ic_clock, 0xFFC6A0F6, act.mBold, act.mNorm, true, null);
        alarmRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showTonePicker(act, RingtoneManager.TYPE_ALARM, "Default alarm sound", (TextView) alarmRow.getTag());
            }
        });
        tones.add(alarmRow);
        M3Ui.addGroup(content, tones);

        // 4. System sound & vibration switches
        M3Ui.addSectionHeader(act, content, "Feedback & vibration", act.mStore.accent, act.mBold);
        M3Ui.Group fb = new M3Ui.Group(act);
        fb.add(sysToggle(act, "Vibrate for calls", "vibrate_when_ringing", 1, "Buzz on incoming call"));
        fb.add(sysToggle(act, "Dial pad tones", Settings.System.DTMF_TONE_WHEN_DIALING, 1, "Beep when dialing"));
        fb.add(sysToggle(act, "Screen lock sound", "lockscreen_sounds_enabled", 1, "Play click on lock/unlock"));
        fb.add(sysToggle(act, "Touch sounds", Settings.System.SOUND_EFFECTS_ENABLED, 1, "Subtle tap feedback"));
        fb.add(sysToggle(act, "Haptic feedback", Settings.System.HAPTIC_FEEDBACK_ENABLED, 1, "Vibrate on button press"));
        M3Ui.addGroup(content, fb);
    }

    private static View sysToggle(final SettingsActivity act, String title, final String key, int def, String sub) {
        boolean on = SettingsStore.getInt(act.getContentResolver(), key, def) != 0;
        return M3Ui.makeToggleRow(act, title, sub, on, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView s, M3Switch sw) {
                        act.mStore.putSysInt(key, checked ? 1 : 0);
                    }
                });
    }

    private static void addVolSlider(SettingsActivity act, LinearLayout parent,
                                     final AudioManager am, final String label,
                                     final int stream, int iconRes, boolean isLast) {
        final int max = Math.max(1, am.getStreamMaxVolume(stream));
        int cur = am.getStreamVolume(stream);
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setPadding(2, 0, 2, 4);
        TextView lbl = new TextView(act);
        lbl.setText(label);
        lbl.setTypeface(act.mBold);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.0f);
        lbl.setTextColor(M3Ui.INK);
        top.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView valTv = new TextView(act);
        valTv.setText(cur + " / " + max);
        valTv.setTypeface(act.mNorm);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        valTv.setTextColor(act.mStore.accent);
        top.addView(valTv);
        parent.addView(top);

        M3SeekPill pill = new M3SeekPill(act, 0, max, cur, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                try { am.setStreamVolume(stream, val, 0); } catch (Throwable ignored) {}
                valTv.setText(val + " / " + max);
            }
        });
        pill.setIcon(iconRes);
        pill.setColors(act.mStore.accent, M3Ui.PILL, act.mStore.accentOn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        lp.bottomMargin = isLast ? 0 : 9;
        parent.addView(pill, lp);
    }

    private static String currentToneName(SettingsActivity act, int type) {
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(act, type);
            if (u == null) return "Silent";
            Ringtone rt = RingtoneManager.getRingtone(act, u);
            if (rt != null) return rt.getTitle(act);
        } catch (Throwable ignored) {}
        return "Default";
    }

    private static void showTonePicker(final SettingsActivity act, final int type,
                                       String title, final TextView subView) {
        final List<String> names = new ArrayList<String>();
        final List<Uri> uris = new ArrayList<Uri>();
        names.add("Silent");
        uris.add(null);
        Uri current = null;
        int sel = 0;
        Cursor c = null;
        try {
            current = RingtoneManager.getActualDefaultRingtoneUri(act, type);
            RingtoneManager rm = new RingtoneManager(act);
            rm.setType(type);
            c = rm.getCursor();
            int i = 1;
            while (c != null && c.moveToNext()) {
                String t = c.getString(RingtoneManager.TITLE_COLUMN_INDEX);
                Uri u = rm.getRingtoneUri(c.getPosition());
                names.add(t != null ? t : ("Tone " + i));
                uris.add(u);
                if (current != null && u != null && current.toString().equals(u.toString())) sel = i;
                i++;
            }
        } catch (Throwable ignored) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }

        String[] arr = names.toArray(new String[0]);
        M3Dialog.showSingleChoice(act, title, arr, sel, act.mStore.accent,
                new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface dialog) { stopPreview(); }
                },
                new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        stopPreview();
                        Uri picked = uris.get(w);
                        try {
                            RingtoneManager.setActualDefaultRingtoneUri(act, type, picked);
                            if (picked != null) {
                                sPreviewRing = RingtoneManager.getRingtone(act, picked);
                                if (sPreviewRing != null) sPreviewRing.play();
                            }
                            if (subView != null) subView.setText(names.get(w));
                            act.toast("Set " + names.get(w));
                        } catch (Throwable ignored) { act.toast("Cannot update tone"); }
                    }
                });
    }

    static void renderDisplay(final SettingsActivity act, LinearLayout content) {
        int br = SettingsStore.getInt(act.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 160);
        LinearLayout brCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setPadding(2, 0, 2, 5);
        TextView blbl = new TextView(act);
        blbl.setText("Brightness level");
        blbl.setTypeface(act.mBold);
        blbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        blbl.setTextColor(M3Ui.INK);
        top.addView(blbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView bval = new TextView(act);
        bval.setText(Math.round(br * 100f / 255f) + "%");
        bval.setTypeface(act.mNorm);
        bval.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
        bval.setTextColor(act.mStore.accent);
        top.addView(bval);
        brCard.addView(top);

        M3SeekPill bs = new M3SeekPill(act, 10, 255, br, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                act.mStore.putSysInt(Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                act.mStore.putSysInt(Settings.System.SCREEN_BRIGHTNESS, val);
                bval.setText(Math.round(val * 100f / 255f) + "%");
            }
        });
        bs.setIcon(R.drawable.ic_display);
        bs.setColors(act.mStore.accent, M3Ui.PILL, act.mStore.accentOn);
        brCard.addView(bs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30));
        LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bcLp.bottomMargin = 10;
        content.addView(brCard, bcLp);

        // Screen options
        int timeout = SettingsStore.getInt(act.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 30000);
        boolean rot = SettingsStore.getInt(act.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
        M3Ui.Group opts = new M3Ui.Group(act);
        opts.add(M3Ui.makeToggleRow(act, "Auto-rotate screen", rot ? "On" : "Locked portrait",
                R.drawable.ic_rotate, 0xFF89DCEB, rot, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setAutoRotate(on);
                        s.setText(on ? "On" : "Locked portrait");
                    }
                }));
        boolean wakePlug = SettingsStore.getGlobalInt(act.getContentResolver(), "wake_when_plugged_or_unplugged", 1) != 0;
        opts.add(M3Ui.makeToggleRow(act, "Wake on plug", "Turn screen on when charger connects",
                R.drawable.ic_battery_chg, 0xFF89DCEB, wakePlug, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt("wake_when_plugged_or_unplugged", on ? 1 : 0);
                    }
                }));
        final View toRow = M3Ui.makeRow(act, "Screen timeout", fmtTimeout(timeout),
                R.drawable.ic_clock, 0xFF89DCEB, act.mBold, act.mNorm, true, null);
        toRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTimeoutDialog(act, (TextView) toRow.getTag()); }
        });
        opts.add(toRow);
        opts.add(M3Ui.makeRow(act, "Lockscreen", "Clock style, dim tint, owner text",
                R.drawable.ic_lock, 0xFF89DCEB, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_LOCKSCREEN, true); }
                }));
        M3Ui.addGroup(content, opts);

        // Font size live preview & selector
        M3Ui.addSectionHeader(act, content, "Font size", act.mStore.accent, act.mBold);
        float fs = 1.0f;
        try { fs = act.getResources().getConfiguration().fontScale; } catch (Throwable ignored) {}
        final float[] scales = { 0.85f, 1.0f, 1.15f, 1.30f };
        final String[] sLbls = { "Small", "Default", "Large", "Largest" };
        int curIdx = 1;
        for (int i = 0; i < scales.length; i++) if (Math.abs(fs - scales[i]) < 0.06f) curIdx = i;

        LinearLayout fCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        final TextView sample = new TextView(act);
        sample.setText("The quick brown fox jumps over the lazy dog.");
        sample.setTypeface(act.mNorm);
        sample.setTextColor(M3Ui.INK);
        sample.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f * fs);
        sample.setPadding(0, 0, 0, 8);
        fCard.addView(sample);

        final TextView[] fBtns = new TextView[4];
        LinearLayout seg = new LinearLayout(act);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            fBtns[i] = M3Ui.makePillBtn(act, sLbls[i], i == curIdx,
                    act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            act.mStore.applyFontScale(scales[idx]);
                            sample.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f * scales[idx]);
                            for (int j = 0; j < 4; j++) {
                                boolean on = j == idx;
                                fBtns[j].setBackground(M3Ui.pillBg(on ? act.mStore.accent : M3Ui.PILL,
                                        on ? M3Ui.mix(act.mStore.accent, M3Ui.INK, 0.2f) : M3Ui.CARD_PRESS, 12f));
                                fBtns[j].setTextColor(on ? act.mStore.accentOn : M3Ui.INK);
                            }
                            act.toast("Font size: " + sLbls[idx]);
                        }
                    });
            fBtns[i].setPadding(2, 0, 2, 0);
            fBtns[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, 24, 1f);
            if (i < 3) flp.rightMargin = 3;
            seg.addView(fBtns[i], flp);
        }
        fCard.addView(seg);
        content.addView(fCard);
    }

    private static void showTimeoutDialog(final SettingsActivity act, final TextView sub) {
        final int[] ms = { 15000, 30000, 60000, 120000, 300000, 600000 };
        final String[] lbl = { "15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes" };
        int cur = SettingsStore.getInt(act.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 30000);
        int sel = 1;
        for (int i = 0; i < ms.length; i++) if (ms[i] == cur) sel = i;
        M3Dialog.showSingleChoice(act, "Screen timeout", lbl, sel, act.mStore.accent,
                new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        act.mStore.putSysInt(Settings.System.SCREEN_OFF_TIMEOUT, ms[w]);
                        if (sub != null) sub.setText(lbl[w]);
                    }
                });
    }

    private static String fmtTimeout(int ms) {
        if (ms >= 60000) return (ms / 60000) + (ms == 60000 ? " minute" : " minutes");
        return (ms / 1000) + " seconds";
    }

    private static int resolveLockClockColor(SettingsStore store) {
        String c = store.lockClockColor;
        if (c == null || c.length() == 0 || "accent".equalsIgnoreCase(c)) return store.accent;
        try {
            return Color.parseColor(c.startsWith("#") ? c : ("#" + c));
        } catch (Throwable ignored) {
            return store.accent;
        }
    }

    private static Bitmap loadLockPreviewBitmap(Context ctx, SettingsStore store) {
        if ("bundled".equals(store.lockWpMode) && store.lockWpValue.length() > 0) {
            try {
                Context lc = ctx.createPackageContext("com.tassve.launcher", 0);
                int id = lc.getResources().getIdentifier(store.lockWpValue, "drawable", "com.tassve.launcher");
                if (id != 0) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 2;
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    return BitmapFactory.decodeResource(lc.getResources(), id, o);
                }
            } catch (Throwable ignored) {}
        } else if ("custom".equals(store.lockWpMode) && store.lockWpValue.length() > 0) {
            InputStream is = null;
            try {
                is = ctx.getContentResolver().openInputStream(Uri.parse(store.lockWpValue));
                if (is != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 2;
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    return BitmapFactory.decodeStream(is, null, o);
                }
            } catch (Throwable ignored) {}
            finally { if (is != null) try { is.close(); } catch (Throwable ignored) {} }
        }
        try {
            Drawable d = WallpaperManager.getInstance(ctx).getDrawable();
            if (d instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) d).getBitmap();
                if (b != null && !b.isRecycled()) return b;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String lockWpLabel(SettingsStore store) {
        if ("bundled".equals(store.lockWpMode)) {
            if ("wp_pixel_blue".equals(store.lockWpValue)) return "Pixel Blue";
            if ("wp_midnight_slate".equals(store.lockWpValue)) return "Slate";
            if ("wp_aurora_mint".equals(store.lockWpValue)) return "Aurora";
            if ("wp_obsidian_rose".equals(store.lockWpValue)) return "Obsidian";
            if ("wp_pixel_lavender".equals(store.lockWpValue)) return "Lavender";
            return "Separate";
        }
        if ("custom".equals(store.lockWpMode)) return "Custom photo";
        return "Same as home";
    }

    private static String clockStyleLabel(String id) {
        if ("bold".equals(id)) return "Bold";
        if ("minimal".equals(id)) return "Minimal";
        if ("analog".equals(id)) return "Analog";
        if ("outline".equals(id)) return "Outline";
        return "Stacked";
    }

    private static void drawMiniClock(Canvas c, String style, float cx, float cy, float scale,
                                      int color, Typeface bold, Paint p, Path path) {
        p.setTextAlign(Paint.Align.CENTER);
        if ("analog".equals(style)) {
            float outerR = 19f * scale;
            float baseR = outerR * 0.885f, amp = outerR * 0.115f;
            path.reset();
            for (int i = 0; i <= 72; i++) {
                double th = (2.0 * Math.PI * i) / 72.0;
                double wave = 0.5 + 0.5 * Math.cos(12.0 * th);
                double r = baseR + amp * Math.sqrt(wave);
                float px = cx + (float) (Math.cos(th) * r);
                float py = cy + (float) (Math.sin(th) * r);
                if (i == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xD8201D2A);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(2f, 3.2f * scale));
            p.setColor(color);
            c.drawLine(cx, cy, cx - 6f * scale, cy - 4f * scale, p);
            p.setStrokeWidth(Math.max(1.5f, 2.3f * scale));
            p.setColor(0xFFF4EFF4);
            c.drawLine(cx, cy, cx + 8f * scale, cy - 8f * scale, p);
            p.setStyle(Paint.Style.FILL);
        } else if ("outline".equals(style)) {
            p.setTypeface(bold);
            p.setTextSize(17f * scale);
            p.setStyle(Paint.Style.FILL);
            p.setColor((color & 0x00FFFFFF) | 0x26000000);
            c.drawText("10:09", cx, cy + 5.5f * scale, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.0f, 1.3f * scale));
            p.setColor(color);
            c.drawText("10:09", cx, cy + 5.5f * scale, p);
            p.setStyle(Paint.Style.FILL);
        } else if ("bold".equals(style)) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(bold);
            p.setTextSize(17f * scale);
            p.setColor(color);
            c.drawText("10:09", cx, cy + 5.5f * scale, p);
        } else if ("minimal".equals(style)) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(bold);
            p.setTextSize(12.5f * scale);
            p.setColor(color);
            c.drawText("10:09", cx, cy + 4f * scale, p);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(bold);
            p.setTextSize(18f * scale);
            p.setColor(color);
            c.drawText("10", cx, cy - 1.5f * scale, p);
            p.setColor(0xFFF4EFF4);
            c.drawText("09", cx, cy + 13.5f * scale, p);
        }
    }

    private static final class LockPreviewCard extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path mPath = new Path();
        private final RectF mRect = new RectF();
        private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
        private final Typeface mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        private SettingsStore mStore;
        private Bitmap mWp;
        private int mTintOverride = -1;
        private boolean mOwnWp = false;

        LockPreviewCard(Context ctx, SettingsStore store) {
            super(ctx);
            mStore = store;
            reloadWp();
        }

        void reloadWp() {
            if (mOwnWp && mWp != null && !mWp.isRecycled()) mWp.recycle();
            mWp = loadLockPreviewBitmap(getContext(), mStore);
            mOwnWp = ("bundled".equals(mStore.lockWpMode) || "custom".equals(mStore.lockWpMode)) && mWp != null;
            invalidate();
        }

        void refresh(int tintOverride) {
            mTintOverride = tintOverride;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            mRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(M3Ui.mix(M3Ui.CARD, mStore.accent, 0.14f));
            c.drawRoundRect(mRect, 14f, 14f, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1f);
            mPaint.setColor(M3Ui.mix(M3Ui.OUTLINE, mStore.accent, 0.35f));
            c.drawRoundRect(mRect, 14f, 14f, mPaint);

            // Portrait mini phone preview on left
            float pw = 74f, ph = 102f;
            float px = 12f, py = (h - ph) * 0.5f;
            mRect.set(px, py, px + pw, py + ph);
            mPath.reset();
            mPath.addRoundRect(mRect, 12f, 12f, Path.Direction.CW);
            c.save();
            c.clipPath(mPath);
            if (mWp != null && !mWp.isRecycled()) {
                int sw = mWp.getWidth(), sh = mWp.getHeight();
                float ta = pw / ph, sa = (float) sw / sh;
                Rect sr = sa > ta
                        ? new Rect((sw - Math.round(sh * ta)) / 2, 0, (sw + Math.round(sh * ta)) / 2, sh)
                        : new Rect(0, (sh - Math.round(sw / ta)) / 2, sw, (sh + Math.round(sw / ta)) / 2);
                c.drawBitmap(mWp, sr, mRect, mPaint);
            } else {
                mPaint.setStyle(Paint.Style.FILL);
                mPaint.setColor(0xFF231E30);
                c.drawRect(mRect, mPaint);
            }

            int tintPct = mTintOverride >= 0 ? mTintOverride : mStore.lockTint;
            if (tintPct > 0) c.drawColor(Math.round(tintPct * 2.55f) << 24);

            float szMul = "small".equals(mStore.lockClockSize) ? 0.84f
                    : ("large".equals(mStore.lockClockSize) ? 1.16f : 1.0f);
            int cCol = resolveLockClockColor(mStore);
            float pcx = px + pw * 0.5f;
            drawMiniClock(c, mStore.lockClock, pcx, py + 34f, szMul, cCol, mBold, mPaint, mPath);

            float metaY = py + 60f;
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setTextAlign(Paint.Align.CENTER);
            mPaint.setTypeface(mNorm);
            if (mStore.lockShowDate) {
                mPaint.setTextSize(6.5f);
                mPaint.setColor(0xFFF4EFF4);
                c.drawText("Fri, Jan 1", pcx, metaY, mPaint);
                metaY += 8f;
            }
            if (mStore.lockOwner.length() > 0) {
                mPaint.setTextSize(5.5f);
                mPaint.setColor(0xDDEAE4F2);
                String ow = mStore.lockOwner.length() > 14 ? mStore.lockOwner.substring(0, 14) : mStore.lockOwner;
                c.drawText(ow, pcx, metaY, mPaint);
                metaY += 7f;
            }
            if (mStore.lockShowBattery) {
                mPaint.setTextSize(5.5f);
                mPaint.setColor(0xCCDCD6E6);
                c.drawText("50%", pcx, metaY, mPaint);
            }

            // Bottom padlock dot + optional hint
            mPaint.setColor(0x66000000);
            c.drawCircle(pcx, py + ph - 14f, 6.5f, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(0.9f);
            mPaint.setColor(0x66FFFFFF);
            c.drawCircle(pcx, py + ph - 14f, 6.5f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
            if (mStore.lockShowHint) {
                mPaint.setColor(0xCCF4EFF4);
                mPaint.setTextSize(4.6f);
                c.drawText("Swipe up", pcx, py + ph - 3.5f, mPaint);
            }
            c.restore();

            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.2f);
            mPaint.setColor(0x55FFFFFF);
            c.drawRoundRect(mRect, 12f, 12f, mPaint);

            // Right side summary chips
            float rx = px + pw + 12f;
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setTextAlign(Paint.Align.LEFT);
            mPaint.setTypeface(mBold);
            mPaint.setTextSize(10.8f);
            mPaint.setColor(M3Ui.INK);
            c.drawText("Lock screen", rx, py + 18f, mPaint);

            drawMetaChip(c, rx, py + 28f, w - rx - 10f, "Clock: " + clockStyleLabel(mStore.lockClock), mStore.accent);
            drawMetaChip(c, rx, py + 50f, w - rx - 10f, "BG: " + lockWpLabel(mStore), M3Ui.INK2);
            drawMetaChip(c, rx, py + 72f, w - rx - 10f, "Dim: " + tintPct + "%", M3Ui.INK2);
        }

        private void drawMetaChip(Canvas c, float x, float y, float cw, String txt, int col) {
            mRect.set(x, y, x + cw, y + 17f);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(0xFF282532);
            c.drawRoundRect(mRect, 8.5f, 8.5f, mPaint);
            mPaint.setTextSize(8.2f);
            mPaint.setTypeface(mBold);
            mPaint.setColor(col);
            c.drawText(txt, x + 7f, y + 11.4f, mPaint);
        }

        @Override protected void onDetachedFromWindow() {
            if (mOwnWp && mWp != null && !mWp.isRecycled()) {
                mWp.recycle();
                mWp = null;
            }
            super.onDetachedFromWindow();
        }
    }

    private static final class ClockThumbView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final RectF mRect = new RectF();
        private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
        private final String mStyleId;
        private boolean mActive;
        private int mColor;
        private int mAccent;

        ClockThumbView(Context ctx, String styleId, boolean active, int color, int accent) {
            super(ctx);
            mStyleId = styleId;
            mActive = active;
            mColor = color;
            mAccent = accent;
        }

        void update(boolean active, int color, int accent) {
            mActive = active;
            mColor = color;
            mAccent = accent;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            mRect.set(1.5f, 1.5f, w - 1.5f, h - 1.5f);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mActive ? M3Ui.mix(M3Ui.CARD, mAccent, 0.22f) : M3Ui.CARD);
            c.drawRoundRect(mRect, 11f, 11f, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(mActive ? 2f : 1f);
            mPaint.setColor(mActive ? mAccent : M3Ui.OUTLINE);
            c.drawRoundRect(mRect, 11f, 11f, mPaint);
            drawMiniClock(c, mStyleId, w * 0.5f, h * 0.50f, 0.78f, mColor, mBold, mPaint, mPath);
        }
    }

    static void renderLockscreen(final SettingsActivity act, LinearLayout content) {
        final SettingsStore store = act.mStore;

        // 1. Hero Live Preview Card
        final LockPreviewCard preview = new LockPreviewCard(act, store);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 120);
        pvLp.bottomMargin = 8;
        content.addView(preview, pvLp);

        // 2. Prominent Change Wallpaper button (opens Home/Lock/Both picker!)
        TextView wpBtn = M3Ui.makePillBtn(act, "Change wallpaper", true,
                store.accent, store.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            Intent wp = new Intent("com.tassve.launcher.ACTION_WALLPAPER_PICKER");
                            wp.setClassName("com.tassve.launcher", "com.tassve.launcher.WallpaperPickerActivity");
                            act.startActivity(wp);
                        } catch (Throwable e) {
                            act.toast("Wallpaper picker unavailable");
                        }
                    }
                });
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        wpLp.bottomMargin = 10;
        content.addView(wpBtn, wpLp);

        // 3. Visual Clock Style Strip (5 styles)
        M3Ui.addSectionHeader(act, content, "Clock style", store.accent, act.mBold);
        final String[] lcIds = { "stacked", "bold", "minimal", "analog", "outline" };
        final String[] lcLbls = { "Stacked", "Bold", "Minimal", "Analog", "Outline" };
        final ClockThumbView[] thumbs = new ClockThumbView[lcIds.length];
        final TextView[] thumbLbls = new TextView[lcIds.length];

        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(act);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < lcIds.length; i++) {
            final int idx = i;
            final String id = lcIds[i];
            boolean active = id.equals(store.lockClock);

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(54, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = 6;

            thumbs[i] = new ClockThumbView(act, id, active, resolveLockClockColor(store), store.accent);
            M3Dialog.attachPressScale(thumbs[i]);
            col.addView(thumbs[i], new LinearLayout.LayoutParams(52, 46));

            thumbLbls[i] = new TextView(act);
            thumbLbls[i].setText(lcLbls[i]);
            thumbLbls[i].setTypeface(active ? act.mBold : act.mNorm);
            thumbLbls[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
            thumbLbls[i].setTextColor(active ? store.accent : M3Ui.INK2);
            thumbLbls[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = 3;
            col.addView(thumbLbls[i], llp);

            col.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.setStr(SettingsStore.KEY_LOCK_CLOCK, id);
                    int cc = resolveLockClockColor(store);
                    for (int j = 0; j < lcIds.length; j++) {
                        boolean on = (j == idx);
                        thumbs[j].update(on, cc, store.accent);
                        thumbLbls[j].setTypeface(on ? act.mBold : act.mNorm);
                        thumbLbls[j].setTextColor(on ? store.accent : M3Ui.INK2);
                    }
                    preview.refresh(-1);
                }
            });
            strip.addView(col, cLp);
        }
        hsv.addView(strip);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svLp.bottomMargin = 10;
        content.addView(hsv, svLp);

        // 4. Clock Color & Size card
        M3Ui.addSectionHeader(act, content, "Clock color & size", store.accent, act.mBold);
        LinearLayout appCard = (LinearLayout) M3Ui.makeCustomCard(act, 10, 10, M3Ui.R_OUTER);

        final String[] colorVals = { "accent", "#F4EFF4", "#8AB4F8", "#7DD9B2", "#FFB4AB", "#F5C36B", "#F2B8D4" };
        final View[] swatchViews = new View[colorVals.length];
        LinearLayout swRow = new LinearLayout(act);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        final Runnable paintSwatches = new Runnable() {
            @Override public void run() {
                for (int i = 0; i < colorVals.length; i++) {
                    boolean active = colorVals[i].equalsIgnoreCase(store.lockClockColor);
                    int fill = "accent".equals(colorVals[i]) ? store.accent : Color.parseColor(colorVals[i]);
                    GradientDrawable g = new GradientDrawable();
                    g.setShape(GradientDrawable.OVAL);
                    g.setColor(fill);
                    if (active) g.setStroke(2, M3Ui.INK);
                    swatchViews[i].setBackground(g);
                }
            }
        };
        for (int i = 0; i < colorVals.length; i++) {
            final int idx = i;
            View dot = new View(act);
            swatchViews[i] = dot;
            M3Dialog.attachPressScale(dot);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.setStr(SettingsStore.KEY_LOCK_CLOCK_COLOR, colorVals[idx]);
                    paintSwatches.run();
                    int cc = resolveLockClockColor(store);
                    for (int j = 0; j < lcIds.length; j++) {
                        thumbs[j].update(lcIds[j].equals(store.lockClock), cc, store.accent);
                    }
                    preview.refresh(-1);
                }
            });
            FrameLayout cell = new FrameLayout(act);
            cell.addView(dot, new FrameLayout.LayoutParams(22, 22, Gravity.CENTER));
            swRow.addView(cell, new LinearLayout.LayoutParams(0, 24, 1f));
        }
        paintSwatches.run();
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 24);
        srLp.bottomMargin = 8;
        appCard.addView(swRow, srLp);

        final String[] szIds = { "small", "medium", "large" };
        final String[] szLbls = { "Small", "Medium", "Large" };
        final TextView[] szBtns = new TextView[3];
        LinearLayout szSeg = new LinearLayout(act);
        szSeg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            boolean active = szIds[i].equalsIgnoreCase(store.lockClockSize);
            szBtns[i] = M3Ui.makePillBtn(act, szLbls[i], active, store.accent, store.accentOn, act.mBold,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            store.setStr(SettingsStore.KEY_LOCK_CLOCK_SIZE, szIds[idx]);
                            for (int j = 0; j < 3; j++) {
                                boolean on = (j == idx);
                                szBtns[j].setBackground(M3Ui.pillBg(
                                        on ? store.accent : M3Ui.PILL,
                                        on ? M3Ui.mix(store.accent, M3Ui.INK, 0.2f) : M3Ui.CARD_PRESS, 12f));
                                szBtns[j].setTextColor(on ? store.accentOn : M3Ui.INK);
                            }
                            preview.refresh(-1);
                        }
                    });
            szBtns[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, 24, 1f);
            if (i < 2) blp.rightMargin = 4;
            szSeg.addView(szBtns[i], blp);
        }
        appCard.addView(szSeg);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.bottomMargin = 10;
        content.addView(appCard, acLp);

        // 5. Wallpaper dim / tint slider (updates preview live!)
        M3Ui.addSectionHeader(act, content, "Wallpaper dim / tint", store.accent, act.mBold);
        LinearLayout dimCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        final TextView dimVal = new TextView(act);
        dimVal.setText(store.lockTint + "%");
        dimVal.setTypeface(act.mBold);
        dimVal.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        dimVal.setTextColor(store.accent);
        dimVal.setPadding(2, 0, 0, 5);
        dimCard.addView(dimVal);
        M3SeekPill dimPill = new M3SeekPill(act, 0, 75, store.lockTint, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                dimVal.setText(val + "%");
                preview.refresh(val);
                if (done) store.setInt(SettingsStore.KEY_LOCK_TINT, val);
            }
        });
        dimPill.setColors(store.accent, M3Ui.PILL, store.accentOn);
        dimCard.addView(dimPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));
        LinearLayout.LayoutParams dcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dcLp.bottomMargin = 10;
        content.addView(dimCard, dcLp);

        // 6. Display & security options
        M3Ui.addSectionHeader(act, content, "Display & security", store.accent, act.mBold);
        M3Ui.Group g = new M3Ui.Group(act);
        final View ownRow = M3Ui.makeRow(act, "Add text on lockscreen",
                store.lockOwner.length() > 0 ? store.lockOwner : "None",
                0, 0, act.mBold, act.mNorm, true, null);
        ownRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showTextInput(act, "Lockscreen text", "Owner info or note",
                        store.lockOwner, false, "Save", store.accent, new M3Dialog.OnText() {
                            @Override public void onSubmit(String text) {
                                String t = text.trim();
                                store.setStr(SettingsStore.KEY_LOCK_OWNER, t);
                                ((TextView) ownRow.getTag()).setText(t.length() > 0 ? t : "None");
                                preview.refresh(-1);
                            }
                        });
            }
        });
        g.add(ownRow);
        g.add(M3Ui.makeToggleRow(act, "Show date", "Display day & date under clock",
                store.lockShowDate, store, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        store.setInt(SettingsStore.KEY_LOCK_SHOW_DATE, on ? 1 : 0);
                        preview.refresh(-1);
                    }
                }));
        g.add(M3Ui.makeToggleRow(act, "Show battery status", "Display charge level on lockscreen",
                store.lockShowBattery, store, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        store.setInt(SettingsStore.KEY_LOCK_SHOW_BATTERY, on ? 1 : 0);
                        preview.refresh(-1);
                    }
                }));
        g.add(M3Ui.makeToggleRow(act, "Show swipe hint", "Show \"Swipe up to unlock\" text",
                store.lockShowHint, store, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        store.setInt(SettingsStore.KEY_LOCK_SHOW_HINT, on ? 1 : 0);
                        preview.refresh(-1);
                    }
                }));
        boolean patVis = SettingsStore.getSecureInt(act.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        g.add(M3Ui.makeToggleRow(act, "Make pattern visible", "Show line when drawing unlock pattern",
                R.drawable.ic_pattern, 0xFF89DCEB, patVis, store, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        store.putSecureInt("lock_pattern_visible_pattern", on ? 1 : 0);
                        store.putSysInt("lock_pattern_visible_pattern", on ? 1 : 0);
                    }
                }));
        g.add(M3Ui.makeRow(act, "Screen lock", "Current: " + SecuritySystemExtras.currentLockStatus(act),
                R.drawable.ic_lock, store.accent, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_SCREEN_LOCK, true); }
                }));
        M3Ui.addGroup(content, g);
    }

    static void renderStyle(final SettingsActivity act, LinearLayout content) {
        // 1. Live preview
        final M3Ui.StylePreviewView preview = new M3Ui.StylePreviewView(act, act.mStore);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60);
        pLp.bottomMargin = 8;
        content.addView(preview, pLp);

        // 2. Change wallpaper -> exported M3 Wallpaper Picker
        TextView wpBtn = M3Ui.makePillBtn(act, "Change wallpaper", true,
                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            Intent wp = new Intent("com.tassve.launcher.ACTION_WALLPAPER_PICKER");
                            wp.setClassName("com.tassve.launcher", "com.tassve.launcher.WallpaperPickerActivity");
                            act.startActivity(wp);
                        } catch (Throwable e) {
                            act.toast("Wallpaper picker unavailable");
                        }
                    }
                });
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        wpLp.bottomMargin = 10;
        content.addView(wpBtn, wpLp);

        // 3. Accent presets + hex picker
        M3Ui.addSectionHeader(act, content, "Accent color", act.mStore.accent, act.mBold);
        LinearLayout accCard = (LinearLayout) M3Ui.makeCustomCard(act, 10, 10, M3Ui.R_OUTER);
        LinearLayout swRow = new LinearLayout(act);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] p : SettingsStore.PRESETS) {
            boolean active = p[1].equalsIgnoreCase(act.mStore.accentHex);
            View dot = new View(act);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Color.parseColor(p[1]));
            if (active) g.setStroke(2, M3Ui.INK);
            dot.setBackground(g);
            M3Dialog.attachPressScale(dot);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    act.mStore.setAccent(p[1], p[2]);
                    preview.update(act.mStore);
                    act.renderKeepScroll();
                }
            });
            FrameLayout cell = new FrameLayout(act);
            cell.addView(dot, new FrameLayout.LayoutParams(22, 22, Gravity.CENTER));
            swRow.addView(cell, new LinearLayout.LayoutParams(0, 24, 1f));
        }
        accCard.addView(swRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 24));

        LinearLayout hexRow = new LinearLayout(act);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 26);
        hrLp.topMargin = 8;
        final EditText hx = new EditText(act);
        hx.setSingleLine(true);
        hx.setText(act.mStore.accentHex);
        hx.setTextColor(M3Ui.INK);
        hx.setTypeface(act.mNorm);
        hx.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        hx.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hx.setFilters(new InputFilter[] { new InputFilter.LengthFilter(7) });
        hx.setBackground(M3Ui.roundRect(M3Ui.PILL, 12f));
        hx.setPadding(10, 0, 10, 0);
        hexRow.addView(hx, new LinearLayout.LayoutParams(0, 26, 1f));
        TextView ap = M3Ui.makePillBtn(act, "Apply", true, act.mStore.accent, act.mStore.accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String n = SettingsStore.normHex(hx.getText().toString());
                        if (n == null) act.toast("Use #RRGGBB hex");
                        else {
                            act.mStore.setAccent(n, null);
                            preview.update(act.mStore);
                            act.renderKeepScroll();
                        }
                    }
                });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(54, 26);
        aLp.leftMargin = 6;
        hexRow.addView(ap, aLp);
        accCard.addView(hexRow, hrLp);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.bottomMargin = 10;
        content.addView(accCard, acLp);

        // 4. Icons & Home Drawer
        M3Ui.addSectionHeader(act, content, "Icons & home", act.mStore.accent, act.mBold);
        M3Ui.Group ih = new M3Ui.Group(act);
        final String[] shapeIds = { "circle", "squircle", "rounded_square", "square" };
        final String[] shapeLbls = { "Circle", "Squircle", "Rounded square", "Square" };
        String curShape = "Squircle";
        for (int i = 0; i < shapeIds.length; i++) if (shapeIds[i].equals(act.mStore.iconShape)) curShape = shapeLbls[i];
        final View shapeRow = M3Ui.makeRow(act, "Icon shape", curShape, 0, 0, act.mBold, act.mNorm, true, null);
        shapeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = 1;
                for (int i = 0; i < shapeIds.length; i++) if (shapeIds[i].equals(act.mStore.iconShape)) sel = i;
                M3Dialog.showSingleChoice(act, "Icon shape", shapeLbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setStr(SettingsStore.KEY_ICON_SHAPE, shapeIds[w]);
                                ((TextView) shapeRow.getTag()).setText(shapeLbls[w]);
                                preview.update(act.mStore);
                            }
                        });
            }
        });
        ih.add(shapeRow);
        ih.add(M3Ui.makeToggleRow(act, "Themed monochrome icons", "Tint launcher glyphs to accent",
                act.mStore.themedIcons, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_THEMED_ICONS, on ? 1 : 0);
                        preview.update(act.mStore);
                    }
                }));
        ih.add(M3Ui.makeToggleRow(act, "Frosted drawer blur", "Blur wallpaper behind app drawer",
                act.mStore.drawerBlur, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_DRAWER_BLUR, on ? 1 : 0);
                    }
                }));
        final int[] tints = { 0, 20, 40, 60 };
        final String[] tintLbls = { "0% (Pure blur)", "20% subtle", "40% balanced", "60% dark" };
        String curTint = "0% (Pure blur)";
        for (int i = 0; i < tints.length; i++) if (tints[i] == act.mStore.blurTint) curTint = tintLbls[i];
        final View tintRow = M3Ui.makeRow(act, "Dock & drawer tint", curTint, 0, 0, act.mBold, act.mNorm, true, null);
        tintRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = 0;
                for (int i = 0; i < tints.length; i++) if (tints[i] == act.mStore.blurTint) sel = i;
                M3Dialog.showSingleChoice(act, "Dock & drawer tint", tintLbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setInt(SettingsStore.KEY_BLUR_TINT, tints[w]);
                                ((TextView) tintRow.getTag()).setText(tintLbls[w]);
                            }
                        });
            }
        });
        ih.add(tintRow);
        ih.add(M3Ui.makeToggleRow(act, "Home search bar", "Show bottom pill on Home",
                act.mStore.showSearchBar, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_SHOW_SEARCH, on ? 1 : 0);
                        preview.update(act.mStore);
                    }
                }));
        ih.add(M3Ui.makeToggleRow(act, "Lockscreen dark tint", "Dim wallpaper behind lockscreen clock",
                act.mStore.lockTint > 0, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_LOCK_TINT, on ? 44 : 0);
                    }
                }));
        M3Ui.addGroup(content, ih);

        // 5. Reset defaults
        M3Ui.Group rst = new M3Ui.Group(act);
        rst.add(M3Ui.makeRow(act, "Reset Mini Pixel defaults", "Restore Lavender theme & toggles",
                R.drawable.ic_restart, act.mStore.accent, act.mBold, act.mNorm, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Reset Mini Pixel defaults?",
                                "Restore Pixel Lavender accent, icon shape, blur, tint, and animation speed.",
                                "Reset", act.mStore.accent, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        act.mStore.resetDefaults();
                                        act.toast("Defaults restored");
                                        act.renderKeepScroll();
                                    }
                                });
                    }
                }));
        M3Ui.addGroup(content, rst);
    }
}
