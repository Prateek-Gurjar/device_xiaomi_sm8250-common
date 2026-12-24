/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import androidx.preference.PreferenceManager

/**
 * Opt-in bridge to Qualcomm's PowerOffAlarm app (shipped in vendor_xiaomi_sm8250-common),
 * allowing the device to power on ~2 minutes before the next alarm only when explicitly enabled.
 * Adapted from PocoF3Releases/device_xiaomi_sm8250-common (e371910).
 */
object PowerOffAlarm {
    private const val PACKAGE = "com.qualcomm.qti.poweroffalarm"
    private const val ACTION_SET = "org.codeaurora.poweroffalarm.action.SET_ALARM"
    private const val ACTION_CANCEL = "org.codeaurora.poweroffalarm.action.CANCEL_ALARM"
    private const val PREF_ENABLED = "power_off_alarm_enabled"
    private const val PREF_TIME = "power_off_alarm_time"

    private fun prefs(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

    fun isAvailable(context: Context): Boolean = runCatching {
        context.packageManager.getApplicationInfo(PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_ENABLED, enabled).apply()
        update(context)
    }

    fun nextAlarmTimeMs(context: Context): Long? =
        context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime

    fun update(context: Context) {
        if (!isAvailable(context)) return
        val p = prefs(context)
        val old = p.getLong(PREF_TIME, 0L)
        val next = if (isEnabled(context)) nextAlarmTimeMs(context) ?: 0L else 0L
        if (old != 0L) send(context, ACTION_CANCEL, old)
        if (next != 0L) send(context, ACTION_SET, next)
        p.edit().putLong(PREF_TIME, next).apply()
    }

    private fun send(context: Context, action: String, time: Long) {
        runCatching {
            context.sendBroadcastAsUser(
                Intent(action)
                    .setPackage(PACKAGE)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra("time", time),
                UserHandle.SYSTEM,
            )
        }
    }
}

class NextAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED,
            Intent.ACTION_TIME_CHANGED -> PowerOffAlarm.update(context)
        }
    }
}
