/*
 * SPDX-FileCopyrightText: 2018 The LineageOS Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.display;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.hbm.HBMModeSwitch;
import org.lineageos.settings.utils.FileUtils;

public class DcDimmingTileService extends TileService {

    public static final String DC_DIMMING_ENABLE_KEY = "dc_dimming_enable";
    public static final String DC_DIMMING_NODE =
            "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/dimlayer_exposure";

    private final BroadcastReceiver mScreenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
                boolean enabled = sharedPrefs.getBoolean(DC_DIMMING_ENABLE_KEY, false);
                if (enabled && FileUtils.isFileWritable(DC_DIMMING_NODE)) {
                    FileUtils.writeLine(DC_DIMMING_NODE, "1");
                }
            }
        }
    };

    private void updateUI(boolean enabled) {
        final Tile tile = getQsTile();
        if (tile == null) return;
        boolean supported = FileUtils.fileExists(DC_DIMMING_NODE);
        tile.setState(!supported ? Tile.STATE_UNAVAILABLE
                : (enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE));
        tile.updateTile();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        registerReceiver(mScreenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(mScreenStateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        super.onDestroy();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        updateUI(sharedPrefs.getBoolean(DC_DIMMING_ENABLE_KEY, false));
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!FileUtils.isFileWritable(DC_DIMMING_NODE)) {
            updateUI(false);
            return;
        }
        SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        final boolean enabled = !sharedPrefs.getBoolean(DC_DIMMING_ENABLE_KEY, false);
        if (enabled) {
            HBMModeSwitch.setHbmEnabled(this, false);
        }
        FileUtils.writeLine(DC_DIMMING_NODE, enabled ? "1" : "0");
        sharedPrefs.edit().putBoolean(DC_DIMMING_ENABLE_KEY, enabled).apply();
        updateUI(enabled);
    }
}
