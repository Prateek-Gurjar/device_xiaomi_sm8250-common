/*
 * SPDX-FileCopyrightText: 2021 Trần Mạnh Cường <maytinhdibo>
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.pocket

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.util.Log
import androidx.preference.PreferenceManager

object PocketModePrefs {
    private const val TAG = "PocketMode"

    const val KEY_ENABLED = "pocket_mode_enabled"
    const val KEY_DEBOUNCE_ENABLED = "pocket_mode_debounce_enabled"
    const val KEY_DEBOUNCE_MS = "pocket_mode_debounce_ms"
    const val KEY_ALARM_GUARD = "pocket_mode_alarm_guard"
    const val KEY_CALL_GUARD = "pocket_mode_call_guard"

    const val DEFAULT_DEBOUNCE_MS = 300
    const val MIN_DEBOUNCE_MS = 100
    const val MAX_DEBOUNCE_MS = 600

    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun hasProximitySensor(context: Context): Boolean {
        val sm = context.getSystemService(SensorManager::class.java) ?: return false
        return sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
    }

    fun getProximitySensorName(context: Context): String? {
        val sm = context.getSystemService(SensorManager::class.java) ?: return null
        return sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.name
    }

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        syncService(context)
    }

    fun isDebounceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DEBOUNCE_ENABLED, true)

    fun setDebounceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEBOUNCE_ENABLED, enabled).apply()
    }

    fun getDebounceMs(context: Context): Int =
        prefs(context).getInt(KEY_DEBOUNCE_MS, DEFAULT_DEBOUNCE_MS)
            .coerceIn(MIN_DEBOUNCE_MS, MAX_DEBOUNCE_MS)

    fun setDebounceMs(context: Context, ms: Int) {
        prefs(context).edit()
            .putInt(KEY_DEBOUNCE_MS, ms.coerceIn(MIN_DEBOUNCE_MS, MAX_DEBOUNCE_MS))
            .apply()
    }

    fun isAlarmGuardEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALARM_GUARD, true)

    fun setAlarmGuardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALARM_GUARD, enabled).apply()
    }

    fun isCallGuardEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CALL_GUARD, true)

    fun setCallGuardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CALL_GUARD, enabled).apply()
    }

    @JvmStatic
    fun syncService(context: Context) {
        if (isEnabled(context) && hasProximitySensor(context)) {
            startService(context)
        } else {
            stopService(context)
        }
    }

    @JvmStatic
    fun startService(context: Context) {
        if (!hasProximitySensor(context)) return
        runCatching {
            context.startService(Intent(context, PocketModeService::class.java))
        }.onFailure {
            Log.e(TAG, "Failed to start PocketModeService", it)
        }
    }

    @JvmStatic
    fun stopService(context: Context) {
        runCatching {
            context.stopService(Intent(context, PocketModeService::class.java))
        }.onFailure {
            Log.e(TAG, "Failed to stop PocketModeService", it)
        }
    }
}
