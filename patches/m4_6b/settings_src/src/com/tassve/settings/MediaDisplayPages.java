package com.tassve.settings;

import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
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
import android.widget.LinearLayout;
import android.widget.TextView;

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

    static void renderLockscreen(final SettingsActivity act, LinearLayout content) {
        final String[] lcIds = { "stacked", "bold", "minimal" };
        final String[] lcLbls = { "Stacked", "Bold", "Minimal" };
        String curLbl = "Stacked";
        for (int i = 0; i < lcIds.length; i++) if (lcIds[i].equals(act.mStore.lockClock)) curLbl = lcLbls[i];

        M3Ui.Group g = new M3Ui.Group(act);
        final View lcRow = M3Ui.makeRow(act, "Clock style", curLbl,
                R.drawable.ic_clock, 0xFF89DCEB, act.mBold, act.mNorm, true, null);
        lcRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = 0;
                for (int i = 0; i < lcIds.length; i++) if (lcIds[i].equals(act.mStore.lockClock)) sel = i;
                M3Dialog.showSingleChoice(act, "Lockscreen clock style", lcLbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setStr(SettingsStore.KEY_LOCK_CLOCK, lcIds[w]);
                                ((TextView) lcRow.getTag()).setText(lcLbls[w]);
                            }
                        });
            }
        });
        g.add(lcRow);

        final View ownRow = M3Ui.makeRow(act, "Add text on lockscreen",
                act.mStore.lockOwner.length() > 0 ? act.mStore.lockOwner : "None",
                0, 0, act.mBold, act.mNorm, true, null);
        ownRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showTextInput(act, "Lockscreen text", "Owner info or note",
                        act.mStore.lockOwner, false, "Save", act.mStore.accent, new M3Dialog.OnText() {
                            @Override public void onSubmit(String text) {
                                String t = text.trim();
                                act.mStore.setStr(SettingsStore.KEY_LOCK_OWNER, t);
                                ((TextView) ownRow.getTag()).setText(t.length() > 0 ? t : "None");
                            }
                        });
            }
        });
        g.add(ownRow);
        boolean patVis = SettingsStore.getSecureInt(act.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        g.add(M3Ui.makeToggleRow(act, "Make pattern visible", "Show line when drawing unlock pattern",
                R.drawable.ic_pattern, 0xFF89DCEB, patVis, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSecureInt("lock_pattern_visible_pattern", on ? 1 : 0);
                        act.mStore.putSysInt("lock_pattern_visible_pattern", on ? 1 : 0);
                    }
                }));
        M3Ui.addGroup(content, g);

        // Wallpaper dim/tint slider
        M3Ui.addSectionHeader(act, content, "Wallpaper dim / tint", act.mStore.accent, act.mBold);
        LinearLayout dimCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        final TextView dimVal = new TextView(act);
        dimVal.setText(act.mStore.lockTint + "%");
        dimVal.setTypeface(act.mBold);
        dimVal.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        dimVal.setTextColor(act.mStore.accent);
        dimVal.setPadding(2, 0, 0, 5);
        dimCard.addView(dimVal);
        M3SeekPill dimPill = new M3SeekPill(act, 0, 75, act.mStore.lockTint, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                dimVal.setText(val + "%");
                if (done) act.mStore.setInt(SettingsStore.KEY_LOCK_TINT, val);
            }
        });
        dimPill.setColors(act.mStore.accent, M3Ui.PILL, act.mStore.accentOn);
        dimCard.addView(dimPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));
        content.addView(dimCard);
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
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, 22, 1f);
            dlp.setMargins(2, 0, 2, 0);
            swRow.addView(dot, dlp);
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
                        act.mStore.setInt(SettingsStore.KEY_LOCK_TINT, on ? 40 : 0);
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
