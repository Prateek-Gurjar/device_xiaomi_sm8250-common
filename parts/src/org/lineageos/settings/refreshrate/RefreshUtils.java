/*
 * Copyright (C) 2020-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.refreshrate;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.Display;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dynamic Per-app Refresh Rate helper for POCO F4 (munch) and other SM8250 devices.
 *
 * Queries supported display modes from DisplayManager instead of hardcoding 60/120 Hz,
 * saves & restores the user's system min/peak refresh rates safely, and preserves
 * Landscape High-RR mode for apps configured as [RATE_LANDSCAPE].
 */
public final class RefreshUtils {

    public static final String PREFS_NAME = "per_app_refresh_rate";
    public static final String KEY_ENABLED = "per_app_refresh_enabled";
    private static final String KEY_APP_PREFIX = "app_rate_";
    private static final String KEY_SAVED_MIN = "saved_system_min_rate";
    private static final String KEY_SAVED_PEAK = "saved_system_peak_rate";
    private static final String KEY_OVERRIDE_ACTIVE = "override_active";
    private static final String KEY_MIGRATED = "migrated_v2";
    private static final String LEGACY_PREF = "refresh_control";

    private static final String SETTING_MIN_RR = "min_refresh_rate";
    private static final String SETTING_PEAK_RR = "peak_refresh_rate";

    public static final int RATE_DEFAULT = 0;
    public static final int RATE_LANDSCAPE_MAX = -1;

    private final Context mContext;
    private final SharedPreferences mPrefs;

    public RefreshUtils(Context context) {
        mContext = context.getApplicationContext();
        mPrefs = mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        migrateLegacyIfNeeded();
    }

    public static void startService(Context context) {
        context.startServiceAsUser(new Intent(context, RefreshService.class), UserHandle.CURRENT);
    }

    private void migrateLegacyIfNeeded() {
        if (mPrefs.getBoolean(KEY_MIGRATED, false)) return;
        SharedPreferences legacyPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(mContext);
        String legacy = legacyPrefs.getString(LEGACY_PREF, null);
        SharedPreferences.Editor editor = mPrefs.edit();
        if (legacy != null && !legacy.isEmpty()) {
            String[] sections = legacy.split(":");
            if (sections.length >= 3) {
                parseLegacySection(editor, sections[0], 60);
                parseLegacySection(editor, sections[1], 120);
                parseLegacySection(editor, sections[2], RATE_LANDSCAPE_MAX);
                editor.putBoolean(KEY_ENABLED, true);
            }
        }
        editor.putBoolean(KEY_MIGRATED, true).apply();
    }

    private void parseLegacySection(SharedPreferences.Editor editor, String section, int rate) {
        int eq = section.indexOf('=');
        if (eq >= 0) section = section.substring(eq + 1);
        for (String pkg : section.split(",")) {
            String clean = pkg.trim();
            if (!clean.isEmpty()) {
                editor.putInt(KEY_APP_PREFIX + clean, rate);
            }
        }
    }

    public List<Integer> getSupportedRefreshRates() {
        List<Integer> rates = new ArrayList<>();
        DisplayManager dm = mContext.getSystemService(DisplayManager.class);
        if (dm != null) {
            Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (display != null) {
                for (Display.Mode mode : display.getSupportedModes()) {
                    int hz = Math.round(mode.getRefreshRate());
                    if (hz >= 30 && !rates.contains(hz)) {
                        rates.add(hz);
                    }
                }
            }
        }
        if (rates.isEmpty()) {
            rates.add(60);
            rates.add(120);
        }
        Collections.sort(rates);
        return rates;
    }

    public int getMaxSupportedRate() {
        List<Integer> rates = getSupportedRefreshRates();
        return rates.get(rates.size() - 1);
    }

    public boolean isEnabled() {
        return mPrefs.getBoolean(KEY_ENABLED, true);
    }

    public void setEnabled(boolean enabled) {
        mPrefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (!enabled) {
            restoreSystemRefreshRate();
        }
    }

    public int getRateForPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return RATE_DEFAULT;
        return mPrefs.getInt(KEY_APP_PREFIX + packageName, RATE_DEFAULT);
    }

    public void setRateForPackage(String packageName, int rateHz) {
        if (packageName == null || packageName.isEmpty()) return;
        SharedPreferences.Editor editor = mPrefs.edit();
        if (rateHz == RATE_DEFAULT) {
            editor.remove(KEY_APP_PREFIX + packageName);
        } else {
            editor.putInt(KEY_APP_PREFIX + packageName, rateHz);
        }
        editor.apply();
    }

    public int countOverrides() {
        int count = 0;
        for (String key : mPrefs.getAll().keySet()) {
            if (key.startsWith(KEY_APP_PREFIX)) count++;
        }
        return count;
    }

    public void resetAllOverrides() {
        SharedPreferences.Editor editor = mPrefs.edit();
        List<String> keys = new ArrayList<>();
        for (String key : mPrefs.getAll().keySet()) {
            if (key.startsWith(KEY_APP_PREFIX)) keys.add(key);
        }
        for (String k : keys) editor.remove(k);
        editor.apply();
        restoreSystemRefreshRate();
    }

    public void applyForPackage(String packageName, boolean isLandscape) {
        if (!isEnabled() || packageName == null || packageName.isEmpty()) {
            restoreSystemRefreshRate();
            return;
        }
        int setting = getRateForPackage(packageName);
        if (setting == RATE_DEFAULT) {
            restoreSystemRefreshRate();
        } else if (setting == RATE_LANDSCAPE_MAX) {
            applyOverrideRate(isLandscape ? getMaxSupportedRate() : 60);
        } else if (setting > 0) {
            applyOverrideRate(setting);
        }
    }

    public void restoreSystemRefreshRate() {
        if (!mPrefs.getBoolean(KEY_OVERRIDE_ACTIVE, false)) {
            return;
        }
        ContentResolver cr = mContext.getContentResolver();
        float savedMin = mPrefs.getFloat(KEY_SAVED_MIN, -1f);
        float savedPeak = mPrefs.getFloat(KEY_SAVED_PEAK, -1f);
        if (savedMin > 0f) {
            Settings.System.putFloat(cr, SETTING_MIN_RR, savedMin);
        } else {
            Settings.System.putString(cr, SETTING_MIN_RR, null);
        }
        if (savedPeak > 0f) {
            Settings.System.putFloat(cr, SETTING_PEAK_RR, savedPeak);
        } else {
            Settings.System.putString(cr, SETTING_PEAK_RR, null);
        }
        mPrefs.edit().putBoolean(KEY_OVERRIDE_ACTIVE, false).apply();
    }

    private void applyOverrideRate(int hz) {
        ContentResolver cr = mContext.getContentResolver();
        if (!mPrefs.getBoolean(KEY_OVERRIDE_ACTIVE, false)) {
            float curMin = Settings.System.getFloat(cr, SETTING_MIN_RR, -1f);
            float curPeak = Settings.System.getFloat(cr, SETTING_PEAK_RR, -1f);
            mPrefs.edit()
                    .putFloat(KEY_SAVED_MIN, curMin)
                    .putFloat(KEY_SAVED_PEAK, curPeak)
                    .putBoolean(KEY_OVERRIDE_ACTIVE, true)
                    .apply();
        }
        float target = (float) hz;
        Settings.System.putFloat(cr, SETTING_MIN_RR, target);
        Settings.System.putFloat(cr, SETTING_PEAK_RR, target);
    }
}
