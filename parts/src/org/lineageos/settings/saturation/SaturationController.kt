/*
 * SPDX-FileCopyrightText: 2024-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.saturation

import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.os.ServiceManager
import android.os.UserHandle
import androidx.preference.PreferenceManager
import org.lineageos.settings.Constants

object SaturationController {
    const val DEFAULT_VALUE = 100
    const val PREF_PER_APP_ENABLED = "saturation_per_app_enabled"
    const val PREF_DISABLED_APPS = "saturation_disabled_apps"

    val PRESETS = listOf(
        90 to "Natural",
        100 to "Default",
        115 to "Vibrant",
        130 to "Cinema",
    )

    private var surfaceFlinger: IBinder? = null

    private fun getSf(): IBinder? {
        if (surfaceFlinger == null || !surfaceFlinger!!.isBinderAlive) {
            surfaceFlinger = ServiceManager.getService("SurfaceFlinger")
        }
        return surfaceFlinger
    }

    @JvmStatic
    fun applyValue(seekBarValue: Int) {
        val clamped = seekBarValue.coerceIn(50, 200)
        val saturation = if (clamped == 100) 1.001f else clamped / 100.0f
        val sf = getSf() ?: return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken("android.ui.ISurfaceComposer")
            data.writeFloat(saturation)
            sf.transact(1022, data, null, 0)
        } catch (_: RemoteException) {
            // ignored
        } finally {
            data.recycle()
        }
    }

    fun getSavedValue(context: Context): Int =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(Constants.KEY_SATURATION, DEFAULT_VALUE)
            .coerceIn(50, 200)

    fun setSavedValue(context: Context, value: Int) {
        val clamped = value.coerceIn(50, 200)
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putInt(Constants.KEY_SATURATION, clamped)
            .apply()
        applyValue(clamped)
    }

    fun isPerAppEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_PER_APP_ENABLED, false)

    fun setPerAppEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(PREF_PER_APP_ENABLED, enabled)
            .apply()
        syncService(context)
    }

    fun getDisabledApps(context: Context): Set<String> =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getStringSet(PREF_DISABLED_APPS, emptySet())
            ?.toSet() ?: emptySet()

    fun setAppDisabled(context: Context, pkg: String, disabled: Boolean) {
        val updated = getDisabledApps(context).toMutableSet()
        if (disabled) updated.add(pkg) else updated.remove(pkg)
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putStringSet(PREF_DISABLED_APPS, updated)
            .apply()
    }

    @JvmStatic
    fun restoreOnBoot(context: Context) {
        applyValue(getSavedValue(context))
        syncService(context)
    }

    @JvmStatic
    fun syncService(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, SaturationPerAppService::class.java)
        if (isPerAppEnabled(app)) {
            runCatching { app.startServiceAsUser(intent, UserHandle.CURRENT) }
        } else {
            runCatching { app.stopService(intent) }
        }
    }
}
