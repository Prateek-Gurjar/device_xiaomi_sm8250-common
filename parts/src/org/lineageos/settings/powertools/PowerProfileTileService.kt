/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.powertools

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.lineageos.settings.R

/**
 * Quick Settings tile to cycle PowerTools presets:
 * Stock -> Balanced -> Performance -> Battery -> Stock.
 */
class PowerProfileTileService : TileService() {

    private val cycleOrder = listOf(
        PowerToolsManager.PRESET_STOCK,
        PowerToolsManager.PRESET_BALANCED,
        PowerToolsManager.PRESET_PERFORMANCE,
        PowerToolsManager.PRESET_BATTERY,
    )

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        val current = PowerToolsManager.prefs(this)
            .getString(PowerToolsManager.PREF_PRESET, PowerToolsManager.PRESET_BALANCED)
            ?: PowerToolsManager.PRESET_BALANCED
        val nextIdx = (cycleOrder.indexOf(current) + 1) % cycleOrder.size
        PowerToolsManager.applyPreset(this, cycleOrder[nextIdx])
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val preset = PowerToolsManager.prefs(this)
            .getString(PowerToolsManager.PREF_PRESET, PowerToolsManager.PRESET_BALANCED)
            ?: PowerToolsManager.PRESET_BALANCED

        val (subtitle, iconRes, state) = when (preset) {
            PowerToolsManager.PRESET_PERFORMANCE ->
                Triple("Performance", R.drawable.ic_thermal_benchmark, Tile.STATE_ACTIVE)
            PowerToolsManager.PRESET_BATTERY ->
                Triple("Battery", R.drawable.ic_thermal_default, Tile.STATE_ACTIVE)
            PowerToolsManager.PRESET_CUSTOM ->
                Triple("Custom", R.drawable.ic_settings_thermal, Tile.STATE_ACTIVE)
            PowerToolsManager.PRESET_STOCK ->
                Triple("Stock", R.drawable.ic_thermal_default, Tile.STATE_INACTIVE)
            else ->
                Triple("Balanced", R.drawable.ic_settings_thermal, Tile.STATE_INACTIVE)
        }

        tile.label = getString(R.string.powerprofile_tile_label)
        tile.subtitle = subtitle
        tile.icon = Icon.createWithResource(this, iconRes)
        tile.state = state
        tile.updateTile()
    }

    companion object {
        @JvmStatic
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, PowerProfileTileService::class.java),
                )
            }
        }
    }
}
