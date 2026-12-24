/*
 * SPDX-FileCopyrightText: 2024-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.saturation

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile cycling display saturation presets:
 * Natural (90%) -> Default (100%) -> Vibrant (115%) -> Cinema (130%).
 */
class SaturationTileService : TileService() {

    private val values = SaturationController.PRESETS.map { it.first }

    override fun onStartListening() {
        super.onStartListening()
        updateTile(SaturationController.getSavedValue(this))
    }

    override fun onClick() {
        super.onClick()
        val cur = SaturationController.getSavedValue(this)
        val idx = values.indexOf(cur)
        val next = if (idx >= 0) values[(idx + 1) % values.size] else SaturationController.DEFAULT_VALUE
        SaturationController.setSavedValue(this, next)
        updateTile(next)
    }

    private fun updateTile(value: Int) {
        val tile = qsTile ?: return
        tile.state = if (value == SaturationController.DEFAULT_VALUE) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        val label = SaturationController.PRESETS.firstOrNull { it.first == value }?.second
        tile.subtitle = if (label != null) "$label ($value%)" else "$value%"
        tile.updateTile()
    }
}
