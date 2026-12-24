/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder

/**
 * Keeps Charge Speed Limit applied across cable plug-in events (required by qpnp-smb5
 * since charge_control_limit writes are ignored while USB is offline) and enforces
 * bypass charging safety gates & unplug cleanup.
 */
class ChargeControlService : Service() {

    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> ChargeController.onPowerConnected(context)
                Intent.ACTION_POWER_DISCONNECTED -> ChargeController.onPowerDisconnected(context)
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (ChargeController.isBypassWanted(context) ||
                        ChargeController.isNodeBypassEnabled()
                    ) {
                        ChargeController.applyAsync(context)
                        BypassChargeTileService.updateTile(context)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!receiverRegistered) {
            receiverRegistered = runCatching {
                registerReceiver(
                    receiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_POWER_CONNECTED)
                        addAction(Intent.ACTION_POWER_DISCONNECTED)
                        addAction(Intent.ACTION_BATTERY_CHANGED)
                    },
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }.isSuccess
        }
        ChargeController.applyAsync(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ChargeController.applyAsync(this)
        return START_STICKY
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
