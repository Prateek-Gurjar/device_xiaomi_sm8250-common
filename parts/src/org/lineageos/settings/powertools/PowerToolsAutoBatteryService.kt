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
import android.os.SystemProperties
import android.os.UserHandle
import android.util.Log

/**
 * Automatically switches PowerTools Extended to an ultra-saving battery state
 * (Prime core offline, schedutil/uclamp battery profile, GPU capped) when unplugged
 * battery level drops at or below the configured threshold, and restores saved
 * settings on recharge or above threshold + hysteresis.
 */
class PowerToolsAutoBatteryService : Service() {

    private var saverEngaged = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                evaluate(context, intent)
            }
        }
    }

    private fun evaluate(context: Context, intent: Intent) {
        val p = PowerToolsManager.prefs(context)
        if (!p.getBoolean(PowerToolsManager.PREF_AUTO_BATTERY, false)) {
            stopSelf()
            return
        }
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val pct = (level * 100) / scale
        val threshold = p.getInt(PowerToolsManager.PREF_AUTO_BATTERY_LEVEL, 20).coerceIn(5, 50)

        if (!saverEngaged && !plugged && pct in 1..threshold) {
            saverEngaged = true
            Log.i(TAG, "Low battery ($pct% <= $threshold%, unplugged): engaging battery saver tuning")
            PowerToolsManager.setPrimeCoreOnline(false)
            runCatching { SystemProperties.set("sys.parts.cpu.schedutil_profile", "battery") }
            if (PowerToolsManager.isUclampSupported()) {
                runCatching { SystemProperties.set("sys.parts.cpu.uclamp", "battery") }
            }
            runCatching { SystemProperties.set("sys.parts.cpu.bg_cpuset", "0-1") }
            val gpuFreqs = PowerToolsManager.getGpuFrequenciesHz()
            if (gpuFreqs.isNotEmpty()) {
                val cap = gpuFreqs[((gpuFreqs.size - 1) * 45 / 100).coerceIn(0, gpuFreqs.lastIndex)]
                PowerToolsManager.setGpuMaxHz(context, cap, save = false)
            }
        } else if (saverEngaged && (plugged || pct >= threshold + HYSTERESIS)) {
            saverEngaged = false
            Log.i(TAG, "Battery recovered ($pct%, plugged=$plugged): restoring saved settings")
            PowerToolsManager.setPrimeCoreOnline(true)
            PowerToolsManager.applySavedSettings(context)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val sticky = registerReceiver(
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED,
        )
        if (sticky != null) {
            evaluate(this, sticky)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!PowerToolsManager.prefs(this).getBoolean(PowerToolsManager.PREF_AUTO_BATTERY, false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "PowerToolsAutoBattery"
        private const val HYSTERESIS = 5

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
