/*
 * SPDX-FileCopyrightText: 2016 The OmniROM Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hbm;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceManager;

import org.lineageos.settings.display.DcDimmingTileService;
import org.lineageos.settings.utils.FileUtils;

public class HBMModeSwitch implements OnPreferenceChangeListener {
    public static final String HBM = "/sys/class/drm/card0/card0-DSI-1/disp_param";
    public static final String BACKLIGHT = "/sys/class/backlight/panel0-backlight/brightness";
    public static final String HBM_KEY = "hbm";
    private static final String SAVED_BRIGHTNESS = "hbm_saved_brightness";
    private final Context mContext;

    public HBMModeSwitch(Context context) {
        mContext = context;
    }

    public static String getHBM() {
        return FileUtils.isFileWritable(HBM) ? HBM : null;
    }

    public static String getBACKLIGHT() {
        return FileUtils.isFileWritable(BACKLIGHT) ? BACKLIGHT : null;
    }

    public static boolean setHbmEnabled(Context context, boolean enabled) {
        String hbmNode = getHBM();
        if (hbmNode == null) {
            return false;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean dcDimmingEnabled = prefs.getBoolean(
                DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false);
        if (enabled && dcDimmingEnabled) {
            return false;
        }
        String backlightNode = getBACKLIGHT();
        if (enabled) {
            int current = Settings.System.getInt(context.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, 255);
            if (!prefs.contains(SAVED_BRIGHTNESS)) {
                prefs.edit().putInt(SAVED_BRIGHTNESS, current).apply();
            }
            if (backlightNode != null) {
                FileUtils.writeLine(backlightNode, "2047");
            }
            Settings.System.putInt(context.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, 255);
        }
        boolean ok = FileUtils.writeLine(hbmNode, enabled ? "0x10000" : "0xF0000");
        if (!enabled) {
            int saved = prefs.getInt(SAVED_BRIGHTNESS, -1);
            if (saved >= 0) {
                Settings.System.putInt(context.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, saved);
                if (backlightNode != null) {
                    FileUtils.writeLine(backlightNode, String.valueOf(saved * 2047 / 255));
                }
                prefs.edit().remove(SAVED_BRIGHTNESS).apply();
            }
        }
        if (ok) {
            prefs.edit().putBoolean(HBM_KEY, enabled).apply();
        }
        return ok;
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        return setHbmEnabled(mContext, (Boolean) newValue);
    }
}
