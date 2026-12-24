/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.pocket

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.lineageos.settings.R

class PocketModeTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!PocketModePrefs.hasProximitySensor(this)) {
            updateTile()
            return
        }
        val next = !PocketModePrefs.isEnabled(this)
        PocketModePrefs.setEnabled(this, next)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        if (!PocketModePrefs.hasProximitySensor(this)) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.subtitle = getString(R.string.pocket_mode_unavailable_short)
            tile.updateTile()
            return
        }
        val enabled = PocketModePrefs.isEnabled(this)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.pocket_mode_title)
        tile.subtitle = getString(if (enabled) R.string.tile_on else R.string.tile_off)
        tile.updateTile()
    }
}
