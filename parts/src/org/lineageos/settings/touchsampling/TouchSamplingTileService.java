/*
 * Copyright (C) 2024-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touchsampling;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.lineageos.settings.R;
import org.lineageos.settings.touch.TouchControlCoordinator;
import org.lineageos.settings.touch.TouchPrefs;
import org.lineageos.settings.touch.TouchSamplingUtils;

public class TouchSamplingTileService extends TileService {

    private void updateUI() {
        final Tile tile = getQsTile();
        if (tile == null) return;

        if (!TouchSamplingUtils.isSupported()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle(getString(R.string.touch_tile_unavailable));
        } else {
            final boolean globalEnabled = TouchPrefs.isHtsrGlobalEnabled(this);
            final boolean autoEnabled = TouchPrefs.isHtsrAutoEnabled(this);
            if (globalEnabled) {
                tile.setState(Tile.STATE_ACTIVE);
                tile.setSubtitle(getString(R.string.touch_tile_on));
            } else if (autoEnabled) {
                tile.setState(Tile.STATE_ACTIVE);
                tile.setSubtitle(getString(R.string.touch_tile_auto));
            } else {
                tile.setState(Tile.STATE_INACTIVE);
                tile.setSubtitle(getString(R.string.touch_tile_off));
            }
        }
        tile.updateTile();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateUI();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!TouchSamplingUtils.isSupported()) {
            updateUI();
            return;
        }
        final boolean next = !TouchPrefs.isHtsrGlobalEnabled(this);
        TouchPrefs.setHtsrGlobalEnabled(this, next);
        TouchControlCoordinator.syncService(this);
        updateUI();
    }
}
