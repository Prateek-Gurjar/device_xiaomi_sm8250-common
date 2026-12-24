/*
 * SPDX-FileCopyrightText: 2018 The OmniROM Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hbm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.display.DcDimmingTileService;

public class HBMModeTileService extends TileService {

    private final BroadcastReceiver mScreenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
                sharedPrefs.edit().putBoolean(HBMModeSwitch.HBM_KEY, false).apply();
                updateUI(false);
            }
        }
    };

    private void updateUI(boolean enabled) {
        final Tile tile = getQsTile();
        if (tile == null) return;
        boolean dcDimming = PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false);
        tile.setState(dcDimming ? Tile.STATE_UNAVAILABLE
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
        updateUI(sharedPrefs.getBoolean(HBMModeSwitch.HBM_KEY, false));
    }

    @Override
    public void onClick() {
        super.onClick();
        SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        final boolean target = !sharedPrefs.getBoolean(HBMModeSwitch.HBM_KEY, false);
        if (HBMModeSwitch.setHbmEnabled(this, target)) {
            updateUI(target);
        } else {
            updateUI(sharedPrefs.getBoolean(HBMModeSwitch.HBM_KEY, false));
        }
    }
}
