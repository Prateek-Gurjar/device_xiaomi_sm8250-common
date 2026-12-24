/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hbm

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.preference.PreferenceManager
import org.lineageos.settings.utils.FileUtils

/**
 * Quick Settings tile for toggling Automatic High Brightness Mode (Auto HBM).
 * Adapted from project-sm7435/device_xiaomi_garnet.
 */
class AutoHbmTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val enabled = PreferenceManager.getDefaultSharedPreferences(this)
            .getBoolean(HBMFragment.KEY_AUTO_HBM_SWITCH, false)
        updateTile(enabled)
    }

    override fun onClick() {
        super.onClick()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val enabled = !prefs.getBoolean(HBMFragment.KEY_AUTO_HBM_SWITCH, false)
        prefs.edit().putBoolean(HBMFragment.KEY_AUTO_HBM_SWITCH, enabled).apply()
        FileUtils.enableService(this)
        updateTile(enabled)
    }

    private fun updateTile(enabled: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (enabled) "On" else "Off"
        tile.updateTile()
    }
}
