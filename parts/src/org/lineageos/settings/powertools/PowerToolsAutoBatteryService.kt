/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.powertools

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.os.UserHandle

/**
 * Automatically switches Power Tools to Battery Saver preset when battery drops
 * below the configured threshold, and restores the user's previous preset above threshold+5%.
 */
class PowerToolsAutoBatteryService : Service() {

    private var savedPreset: String? = null
    private var saverEngaged = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return
            val pct = (level * 100) / scale
            val p = PowerToolsManager.prefs(context)
            val threshold = p.getInt(PowerToolsManager.PREF_AUTO_BATTERY_LEVEL, 20).coerceIn(5, 50)

            if (pct <= threshold && !saverEngaged) {
                savedPreset = p.getString(PowerToolsManager.PREF_PRESET, PowerToolsManager.PRESET_BALANCED)
                saverEngaged = true
                PowerToolsManager.applyPreset(context, PowerToolsManager.PRESET_BATTERY)
            } else if (pct >= threshold + 5 && saverEngaged) {
                saverEngaged = false
                PowerToolsManager.applyPreset(context, savedPreset ?: PowerToolsManager.PRESET_BALANCED)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @JvmStatic
        fun syncService(context: Context) {
            val appContext = context.applicationContext
            val enabled = PowerToolsManager.prefs(appContext)
                .getBoolean(PowerToolsManager.PREF_AUTO_BATTERY, false)
            val intent = Intent(appContext, PowerToolsAutoBatteryService::class.java)
            if (enabled) {
                runCatching { appContext.startServiceAsUser(intent, UserHandle.CURRENT) }
            } else {
                runCatching { appContext.stopService(intent) }
            }
        }
    }
}
