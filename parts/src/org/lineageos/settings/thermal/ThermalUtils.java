/*
 * Copyright (C) 2020-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.UserHandle;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.R;
import org.lineageos.settings.utils.FileUtils;

import java.util.ArrayList;
import java.util.List;

public final class ThermalUtils {

    public static final int STATE_DEFAULT = 0;
    public static final int STATE_BENCHMARK = 1;
    public static final int STATE_BROWSER = 2;
    public static final int STATE_CAMERA = 3;
    public static final int STATE_DIALER = 4;
    public static final int STATE_GAMING = 5;
    public static final int STATE_NAVIGATION = 6;
    public static final int STATE_STREAMING = 7;
    public static final int STATE_VIDEO = 8;
    // Extended profiles resolved dynamically from vendor/etc/thermal-map.conf
    public static final int STATE_HEAVY_GAMING = 9;
    public static final int STATE_PERFORMANCE = 10;
    public static final int STATE_VIDEO_CALL = 11;
    public static final int STATE_4K_RECORDING = 12;
    public static final int STATE_COOL = 13;

    public static final int PROFILE_COUNT = 14;

    private static final String THERMAL_CONTROL = "thermal_control";
    private static final String KEY_APP_STATE_PREFIX = "thermal_app_state_";
    public static final String KEY_GLOBAL_PROFILE = "thermal_global_profile";
    public static final String KEY_AUTO_PROFILES = "thermal_auto_profiles";
    public static final String KEY_PER_APP_ENABLED = "thermal_per_app_enabled";
    public static final String KEY_COOL_SCREEN_OFF = "thermal_cool_screen_off";
    private static final String KEY_MIGRATED_V2 = "thermal_migrated_v2";

    public static final String THERMAL_SCONFIG = "/sys/class/thermal/thermal_message/sconfig";

    private static final int[] PROFILE_NAME_RES = {
            R.string.thermal_default,
            R.string.thermal_benchmark,
            R.string.thermal_browser,
            R.string.thermal_camera,
            R.string.thermal_dialer,
            R.string.thermal_gaming,
            R.string.thermal_navigation,
            R.string.thermal_streaming,
            R.string.thermal_video,
            R.string.thermal_heavy_gaming,
            R.string.thermal_performance,
            R.string.thermal_video_call,
            R.string.thermal_4k_recording,
            R.string.thermal_cool,
    };

    private static final int[] PROFILE_DESC_RES = {
            R.string.thermal_default_desc,
            R.string.thermal_benchmark_desc,
            R.string.thermal_browser_desc,
            R.string.thermal_camera_desc,
            R.string.thermal_dialer_desc,
            R.string.thermal_gaming_desc,
            R.string.thermal_navigation_desc,
            R.string.thermal_streaming_desc,
            R.string.thermal_video_desc,
            R.string.thermal_heavy_gaming_desc,
            R.string.thermal_performance_desc,
            R.string.thermal_video_call_desc,
            R.string.thermal_4k_recording_desc,
            R.string.thermal_cool_desc,
    };

    private static volatile int sActiveState = STATE_DEFAULT;
    private static volatile String sActivePackage = null;
    private static volatile boolean sActiveIsPerApp = false;

    private final Context mContext;
    private final SharedPreferences mSharedPrefs;
    private final ThermalAutoClassifier mClassifier;

    public ThermalUtils(Context context) {
        mContext = context.getApplicationContext();
        mSharedPrefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        mClassifier = new ThermalAutoClassifier(mContext);
        ThermalMapResolver.ensureLoaded();
        migrateLegacyIfNeeded();
    }

    public static void startService(Context context) {
        if (FileUtils.fileExists(THERMAL_SCONFIG)) {
            context.startServiceAsUser(new Intent(context, ThermalService.class),
                    UserHandle.CURRENT);
        }
    }

    public static int getProfileNameRes(int state) {
        return PROFILE_NAME_RES[state >= 0 && state < PROFILE_COUNT ? state : STATE_DEFAULT];
    }

    public static int getProfileDescRes(int state) {
        return PROFILE_DESC_RES[state >= 0 && state < PROFILE_COUNT ? state : STATE_DEFAULT];
    }

    public static boolean isProfileAvailable(int state) {
        return ThermalMapResolver.isProfileAvailable(state);
    }

    public static List<Integer> getAvailableProfiles() {
        return ThermalMapResolver.getAvailableStates();
    }

    public static boolean isTouchTunableProfile(int state) {
        return state == STATE_BENCHMARK
                || state == STATE_GAMING
                || state == STATE_HEAVY_GAMING
                || state == STATE_PERFORMANCE;
    }

    public static int getActiveState() {
        return sActiveState;
    }

    public static String getActivePackage() {
        return sActivePackage;
    }

    public static boolean isActivePerApp() {
        return sActiveIsPerApp;
    }

    public static String getProfileCode(int state) {
        return ThermalMapResolver.getCodeForState(state);
    }

    private void migrateLegacyIfNeeded() {
        if (mSharedPrefs.getBoolean(KEY_MIGRATED_V2, false)) {
            return;
        }
        String legacy = mSharedPrefs.getString(THERMAL_CONTROL, null);
        SharedPreferences.Editor editor = mSharedPrefs.edit();
        if (legacy != null && !legacy.isEmpty()) {
            String[] modes = legacy.split(":");
            int[] stateByIdx = {
                    STATE_BENCHMARK, STATE_BROWSER, STATE_CAMERA, STATE_DIALER,
                    STATE_GAMING, STATE_NAVIGATION, STATE_STREAMING, STATE_VIDEO
            };
            for (int i = 0; i < Math.min(modes.length, stateByIdx.length); i++) {
                String section = modes[i];
                int eq = section.indexOf('=');
                if (eq >= 0) {
                    section = section.substring(eq + 1);
                }
                for (String pkg : section.split(",")) {
                    String clean = pkg.trim();
                    if (!clean.isEmpty()) {
                        editor.putInt(KEY_APP_STATE_PREFIX + clean, stateByIdx[i]);
                    }
                }
            }
        }
        editor.putBoolean(KEY_MIGRATED_V2, true).apply();
    }

    public int getGlobalProfile() {
        int state = mSharedPrefs.getInt(KEY_GLOBAL_PROFILE, STATE_DEFAULT);
        return (state >= 0 && state < PROFILE_COUNT && isProfileAvailable(state))
                ? state : STATE_DEFAULT;
    }

    public void setGlobalProfile(int state) {
        int valid = (state >= 0 && state < PROFILE_COUNT && isProfileAvailable(state))
                ? state : STATE_DEFAULT;
        mSharedPrefs.edit().putInt(KEY_GLOBAL_PROFILE, valid).apply();
        applyState(valid, null, false);
        ThermalTileService.requestUpdate(mContext);
    }

    public boolean isAutoProfilesEnabled() {
        return mSharedPrefs.getBoolean(KEY_AUTO_PROFILES, true);
    }

    public void setAutoProfilesEnabled(boolean enabled) {
        mSharedPrefs.edit().putBoolean(KEY_AUTO_PROFILES, enabled).apply();
        ThermalTileService.requestUpdate(mContext);
    }

    public boolean isPerAppEnabled() {
        return mSharedPrefs.getBoolean(KEY_PER_APP_ENABLED, true);
    }

    public void setPerAppEnabled(boolean enabled) {
        mSharedPrefs.edit().putBoolean(KEY_PER_APP_ENABLED, enabled).apply();
        ThermalTileService.requestUpdate(mContext);
    }

    public boolean isCoolScreenOffEnabled() {
        return mSharedPrefs.getBoolean(KEY_COOL_SCREEN_OFF, true);
    }

    public void setCoolScreenOffEnabled(boolean enabled) {
        mSharedPrefs.edit().putBoolean(KEY_COOL_SCREEN_OFF, enabled).apply();
    }

    public boolean hasManualStateForPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        return mSharedPrefs.contains(KEY_APP_STATE_PREFIX + packageName);
    }

    public int getStateForPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return STATE_DEFAULT;
        String key = KEY_APP_STATE_PREFIX + packageName;
        if (mSharedPrefs.contains(key)) {
            int state = mSharedPrefs.getInt(key, STATE_DEFAULT);
            return state >= 0 && state < PROFILE_COUNT ? state : STATE_DEFAULT;
        }
        return STATE_DEFAULT;
    }

    public int getEffectiveStateForPackage(String packageName) {
        if (hasManualStateForPackage(packageName)) {
            return getStateForPackage(packageName);
        }
        if (isAutoProfilesEnabled()) {
            return mClassifier.classify(packageName);
        }
        return STATE_DEFAULT;
    }

    public int getAutoClassifiedState(String packageName) {
        return mClassifier.classify(packageName);
    }

    public int countManualOverrides() {
        int count = 0;
        for (String key : mSharedPrefs.getAll().keySet()) {
            if (key.startsWith(KEY_APP_STATE_PREFIX)) {
                count++;
            }
        }
        return count;
    }

    public void writePackage(String packageName, int mode) {
        if (packageName == null || packageName.isEmpty()) return;
        SharedPreferences.Editor editor = mSharedPrefs.edit();
        if (mode < STATE_DEFAULT || mode >= PROFILE_COUNT) {
            editor.remove(KEY_APP_STATE_PREFIX + packageName);
        } else {
            editor.putInt(KEY_APP_STATE_PREFIX + packageName, mode);
        }
        editor.apply();
    }

    public void clearPackageOverride(String packageName) {
        if (packageName == null || packageName.isEmpty()) return;
        mSharedPrefs.edit().remove(KEY_APP_STATE_PREFIX + packageName).apply();
    }

    public void resetAllOverrides() {
        SharedPreferences.Editor editor = mSharedPrefs.edit();
        List<String> toRemove = new ArrayList<>();
        for (String key : mSharedPrefs.getAll().keySet()) {
            if (key.startsWith(KEY_APP_STATE_PREFIX)) {
                toRemove.add(key);
            }
        }
        for (String key : toRemove) {
            editor.remove(key);
        }
        editor.remove(THERMAL_CONTROL);
        editor.apply();
        mClassifier.clearCache();
    }

    protected void setDefaultThermalProfile() {
        if (isCoolScreenOffEnabled()) {
            String code = ThermalMapResolver.getScreenOffCoolCode();
            FileUtils.writeLine(THERMAL_SCONFIG, code);
            sActiveState = isProfileAvailable(STATE_COOL) ? STATE_COOL : STATE_DEFAULT;
        } else {
            FileUtils.writeLine(THERMAL_SCONFIG, ThermalMapResolver.getDefaultCode());
            sActiveState = STATE_DEFAULT;
        }
        sActivePackage = null;
        sActiveIsPerApp = false;
        ThermalTileService.requestUpdate(mContext);
    }

    public void setThermalProfile(String packageName) {
        int global = getGlobalProfile();
        if (!isPerAppEnabled() || packageName == null || packageName.isEmpty()) {
            applyState(global, null, false);
            ThermalTileService.requestUpdate(mContext);
            return;
        }

        int resolved;
        boolean perApp = false;
        if (hasManualStateForPackage(packageName)) {
            int manual = getStateForPackage(packageName);
            resolved = manual != STATE_DEFAULT ? manual : global;
            perApp = manual != STATE_DEFAULT;
        } else if (isAutoProfilesEnabled()) {
            int auto = mClassifier.classify(packageName);
            resolved = auto != STATE_DEFAULT ? auto : global;
            perApp = auto != STATE_DEFAULT;
        } else {
            resolved = global;
        }
        applyState(resolved, perApp ? packageName : null, perApp);
        ThermalTileService.requestUpdate(mContext);
    }

    private void applyState(int state, String pkg, boolean perApp) {
        String code = ThermalMapResolver.getCodeForState(state);
        FileUtils.writeLine(THERMAL_SCONFIG, code);
        sActiveState = state;
        sActivePackage = pkg;
        sActiveIsPerApp = perApp;
    }

    protected void resetTouchModes() {
        // Delegated to unified TouchControlService / TouchControlCoordinator
    }

    protected void updateTouchRotation() {
        // Delegated to unified TouchControlService / TouchControlCoordinator
    }
}
