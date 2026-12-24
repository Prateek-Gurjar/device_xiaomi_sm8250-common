/*
 * SPDX-FileCopyrightText: 2018-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dirac;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

public class DiracTileService extends TileService {
    private static final String TAG = "DiracTileService";

    private DiracUtils getDiracSafely() {
        try {
            return DiracUtils.getInstance(getApplicationContext());
        } catch (Exception e) {
            Log.w(TAG, "Dirac/MiSound is not available", e);
            return null;
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        DiracUtils utils = getDiracSafely();
        if (utils == null) {
            tile.setState(Tile.STATE_UNAVAILABLE);
        } else {
            tile.setState(utils.isDiracEnabled() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile == null) return;
        DiracUtils utils = getDiracSafely();
        if (utils == null) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.updateTile();
            return;
        }
        boolean enable = !utils.isDiracEnabled();
        utils.setEnabled(enable);
        tile.setState(enable ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
