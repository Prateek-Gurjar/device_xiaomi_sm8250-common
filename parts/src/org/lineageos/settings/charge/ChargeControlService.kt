/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.app.ActivityTaskManager
import android.app.Service
import android.app.TaskStackListener
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.IBinder

/**
 * Keeps Charge Speed Limit applied across cable plug-in events (required by qpnp-smb5
 * since charge_control_limit writes are ignored while USB is offline), enforces bypass
 * charging safety gates, auto-limit target %, and game auto-bypass via TaskStackListener.
 */
class ChargeControlService : Service() {

    private var receiverRegistered = false
    private var taskListenerRegistered = false
    private var lastForegroundPkg: String? = null

    private val taskListener = object : TaskStackListener() {
        override fun onTaskStackChanged() {
            val pkg = runCatching {
                ActivityTaskManager.getService().focusedRootTaskInfo?.topActivity?.packageName
            }.getOrNull() ?: return
            if (pkg == lastForegroundPkg || pkg == "com.android.systemui") return
            lastForegroundPkg = pkg
            @Suppress("DEPRECATION")
            val isGame = runCatching {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                ai.category == ApplicationInfo.CATEGORY_GAME ||
                    (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            }.getOrDefault(false)
            ChargeController.setForegroundPackage(this@ChargeControlService, pkg, isGame)
            BypassChargeTileService.updateTile(this@ChargeControlService)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> ChargeController.onPowerConnected(context)
                Intent.ACTION_POWER_DISCONNECTED -> ChargeController.onPowerDisconnected(context)
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (ChargeController.isBypassWanted(context) ||
                        ChargeController.isBypassAutoLimitEnabled(context) ||
                        ChargeController.isBypassAutoGamesEnabled(context) ||
                        ChargeController.isBypassPerAppEnabled(context) ||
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
        if (!taskListenerRegistered) {
            taskListenerRegistered = runCatching {
                ActivityTaskManager.getService().registerTaskStackListener(taskListener)
            }.isSuccess
        }
        ChargeController.applyAsync(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ChargeController.applyAsync(this)
        return START_STICKY
    }

    override fun onDestroy() {
        if (taskListenerRegistered) {
            runCatching { ActivityTaskManager.getService().unregisterTaskStackListener(taskListener) }
            taskListenerRegistered = false
        }
        if (receiverRegistered) {
            runCatching { unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
