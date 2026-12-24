/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.lineageos.settings.R

/**
 * Quick Settings tile to cycle Charge Speed Limit presets on POCO F4 (munch):
 *   18W Cool → 33W Balanced → 67W Turbo (Stock) → 18W Cool
 */
class ChargeSpeedTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateUI()
    }

    override fun onClick() {
        super.onClick()
        if (!ChargeController.isChargeLimitSupported()) {
            updateUI()
            return
        }
        val enabled = ChargeController.isLimitEnabled(this)
        val level = ChargeController.getLimitLevel(this)
        when {
            !enabled || level == ChargeController.LEVEL_TURBO_67W -> {
                ChargeController.setLimitLevel(this, ChargeController.LEVEL_COOL_18W)
                ChargeController.setLimitEnabled(this, true)
            }
            level == ChargeController.LEVEL_COOL_18W -> {
                ChargeController.setLimitLevel(this, ChargeController.LEVEL_BALANCED_33W)
                ChargeController.setLimitEnabled(this, true)
            }
            else -> {
                ChargeController.setLimitLevel(this, ChargeController.LEVEL_TURBO_67W)
                ChargeController.setLimitEnabled(this, false)
            }
        }
        updateUI()
    }

    private fun updateUI() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.charge_speed_tile_title)
        if (!ChargeController.isChargeLimitSupported()) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.subtitle = getString(R.string.charge_speed_unavailable_short)
        } else if (!ChargeController.isLimitEnabled(this)) {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = getString(R.string.charge_preset_turbo_short)
        } else {
            val level = ChargeController.getLimitLevel(this)
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = ChargeController.estimateWattLabel(level)
        }
        tile.updateTile()
    }

    companion object {
        @JvmStatic
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, ChargeSpeedTileService::class.java),
                )
            }
        }
    }
}
