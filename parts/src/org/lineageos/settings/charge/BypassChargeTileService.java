/*
 * Copyright (C) 2025-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.Toast;

import org.lineageos.settings.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BypassChargeTileService extends TileService {

    private static final String TAG = "BypassChargeTile";
    private ExecutorService executorService;
    private Handler mainHandler;

    @Override
    public void onCreate() {
        super.onCreate();
        executorService = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        executorService.execute(() -> {
            boolean supported = ChargeController.isBypassSupported();
            boolean enabled = supported && ChargeController.isNodeBypassEnabled();
            mainHandler.post(() -> updateTileUI(supported, enabled));
        });
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile == null) return;

        boolean nextEnabled = tile.getState() != Tile.STATE_ACTIVE;
        executorService.execute(() -> {
            if (nextEnabled) {
                ChargeController.SafetyStatus status = ChargeController.checkBypassSafety(this);
                if (!status.getSafe()) {
                    mainHandler.post(() -> {
                        Toast.makeText(this,
                                getString(R.string.charge_bypass_safety_failed, status.getReason()),
                                Toast.LENGTH_LONG).show();
                        updateTileUI(ChargeController.isBypassSupported(), false);
                    });
                    return;
                }
            }
            ChargeController.setBypassEnabled(this, nextEnabled);
            mainHandler.post(() -> updateTileUI(ChargeController.isBypassSupported(), nextEnabled));
        });
    }

    private void updateTileUI(boolean supported, boolean enabled) {
        Tile tile = getQsTile();
        if (tile == null) return;
        if (!supported) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle(getString(R.string.charge_speed_unavailable_short));
        } else {
            tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.setSubtitle(enabled ? getString(R.string.touch_tile_on) : getString(R.string.touch_tile_off));
        }
        tile.updateTile();
    }

    public static void updateTile(Context context) {
        try {
            requestListeningState(
                    context,
                    new ComponentName(context, BypassChargeTileService.class)
            );
        } catch (Exception e) {
            Log.e(TAG, "Failed to request tile update", e);
        }
    }
}
