/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.resolution

import android.app.ActivityManager
import android.app.compat.PackageOverride
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.RemoteException
import android.os.ServiceManager
import android.provider.Settings
import android.util.ArrayMap
import android.util.Log
import android.view.inputmethod.InputMethodManager
import com.android.internal.compat.CompatibilityOverrideConfig
import com.android.internal.compat.IPlatformCompat
import org.lineageos.settings.thermal.ThermalUtils

/**
 * Per-app resolution downscaling powered by AOSP PlatformCompat change IDs.
 * Adapted from project-sm7435/device_xiaomi_garnet (b2ec544 + f356c23 + 8598847),
 * including full IME exclusion and default keyboard restart fix.
 */
object SmartResolutionUtils {

    private const val TAG = "SmartResolutionUtils"
    private const val PREFS_NAME = "smart_resolution_prefs"
    private const val KEY_PREFIX = "scale_"

    const val SCALE_NATIVE = "100"
    const val SCALE_90 = "90"
    const val SCALE_80 = "80"
    const val SCALE_70 = "70"
    const val SCALE_60 = "60"
    const val SCALE_50 = "50"

    val ALL_SCALES = listOf(
        SCALE_NATIVE, SCALE_90, SCALE_80, SCALE_70, SCALE_60, SCALE_50,
    )

    // AOSP PlatformCompat downscale change IDs
    private const val CHANGE_DOWNSCALED = 168419799L
    private const val CHANGE_DOWNSCALE_90 = 182811243L
    private const val CHANGE_DOWNSCALE_80 = 176926753L
    private const val CHANGE_DOWNSCALE_70 = 176926829L
    private const val CHANGE_DOWNSCALE_60 = 176926771L
    private const val CHANGE_DOWNSCALE_50 = 176926741L

    private val ALL_SCALE_IDS = longArrayOf(
        CHANGE_DOWNSCALE_90,
        CHANGE_DOWNSCALE_80,
        CHANGE_DOWNSCALE_70,
        CHANGE_DOWNSCALE_60,
        CHANGE_DOWNSCALE_50,
    )

    fun getScaleLabel(scale: String): String = when (scale) {
        SCALE_90 -> "90% (Balanced)"
        SCALE_80 -> "80% (Sharp)"
        SCALE_70 -> "70% (Performance)"
        SCALE_60 -> "60% (High FPS)"
        SCALE_50 -> "50% (Max Efficiency)"
        else -> "100% (Native)"
    }

    fun getScaleDescription(scale: String): String = when (scale) {
        SCALE_90 -> "Slight GPU savings with near-native clarity"
        SCALE_80 -> "Good balance between sharpness and thermal headroom"
        SCALE_70 -> "Noticeably lower GPU load for sustained gaming"
        SCALE_60 -> "Higher frame rates in demanding 3D games"
        SCALE_50 -> "Half resolution per axis for maximum battery & FPS"
        else -> "Full native panel resolution"
    }

    fun getImePackages(context: Context): Set<String> {
        val imm = context.getSystemService(InputMethodManager::class.java)
        return imm?.inputMethodList?.map { it.packageName }?.toSet() ?: emptySet()
    }

    @Suppress("DEPRECATION")
    fun isGame(context: Context, info: ApplicationInfo?, pkg: String): Boolean {
        if (info != null && (info.category == ApplicationInfo.CATEGORY_GAME ||
                (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
        ) {
            return true
        }
        return runCatching {
            ThermalUtils(context).getStateForPackage(pkg) == ThermalUtils.STATE_GAMING
        }.getOrDefault(false)
    }

    @JvmStatic
    fun getAppScale(context: Context, packageName: String): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PREFIX + packageName, SCALE_NATIVE) ?: SCALE_NATIVE
    }

    fun getScaledApps(context: Context): Map<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val result = linkedMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(KEY_PREFIX) && value is String && value != SCALE_NATIVE) {
                result[key.removePrefix(KEY_PREFIX)] = value
            }
        }
        return result
    }

    fun setAppScale(context: Context, packageName: String, scale: String): Boolean {
        val ok = applyCompatScale(context, packageName, scale, refreshIme = true)
        if (!ok) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (SCALE_NATIVE == scale) {
            prefs.edit().remove(KEY_PREFIX + packageName).apply()
        } else {
            prefs.edit().putString(KEY_PREFIX + packageName, scale).apply()
        }
        return true
    }

    @JvmStatic
    fun forgetPackage(context: Context, packageName: String) {
        if (packageName.isEmpty()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PREFIX + packageName)
            .apply()
    }

    fun resetAll(context: Context): Int {
        val scaled = getScaledApps(context).keys.toList()
        var resetCount = 0
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (pkg in scaled) {
            if (applyCompatScale(context, pkg, SCALE_NATIVE, refreshIme = false)) {
                editor.remove(KEY_PREFIX + pkg)
                resetCount++
            }
        }
        editor.apply()
        if (resetCount > 0) {
            refreshDefaultIme(context)
        }
        return resetCount
    }

    /**
     * Called on foreground app switch to restart the active default keyboard when
     * leaving a downscaled app, preventing stale scaled window metrics from cropping
     * the keyboard (upstream garnet commit 8598847).
     */
    @JvmStatic
    fun onForegroundAppChanged(context: Context, prevPackage: String?, nextPackage: String?) {
        if (prevPackage.isNullOrEmpty() || prevPackage == nextPackage) return
        if (getAppScale(context, prevPackage) != SCALE_NATIVE) {
            refreshDefaultIme(context, excludePackage = nextPackage)
        }
    }

    private fun applyCompatScale(
        context: Context,
        packageName: String,
        scale: String,
        refreshIme: Boolean,
    ): Boolean {
        val compat = IPlatformCompat.Stub.asInterface(
            ServiceManager.getService(Context.PLATFORM_COMPAT_SERVICE),
        )
        if (compat == null) {
            Log.e(TAG, "IPlatformCompat service unavailable")
            return false
        }

        val targetId = getChangeIdForScale(scale)
        val enable = PackageOverride.Builder().setEnabled(true).build()
        val disable = PackageOverride.Builder().setEnabled(false).build()

        val overrides: MutableMap<Long, PackageOverride> = ArrayMap()
        overrides[CHANGE_DOWNSCALED] = if (targetId != 0L) enable else disable
        for (id in ALL_SCALE_IDS) {
            overrides[id] = if (id == targetId) enable else disable
        }

        try {
            compat.putOverridesOnReleaseBuilds(CompatibilityOverrideConfig(overrides), packageName)
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to apply resolution scale $scale for $packageName", e)
            return false
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission to apply resolution scale $scale for $packageName", e)
            return false
        }

        try {
            val am = context.getSystemService(ActivityManager::class.java)
            am?.forceStopPackage(packageName)
            if (refreshIme) {
                refreshDefaultIme(context, excludePackage = packageName)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not force-stop $packageName", e)
        }
        return true
    }

    @JvmStatic
    fun refreshDefaultIme(context: Context, excludePackage: String? = null) {
        try {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD,
            )?.substringBefore("/")
            if (!defaultIme.isNullOrEmpty() && defaultIme != excludePackage) {
                val am = context.getSystemService(ActivityManager::class.java)
                am?.forceStopPackage(defaultIme)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not force-stop default IME", e)
        }
    }

    private fun getChangeIdForScale(scale: String): Long = when (scale) {
        SCALE_90 -> CHANGE_DOWNSCALE_90
        SCALE_80 -> CHANGE_DOWNSCALE_80
        SCALE_70 -> CHANGE_DOWNSCALE_70
        SCALE_60 -> CHANGE_DOWNSCALE_60
        SCALE_50 -> CHANGE_DOWNSCALE_50
        else -> 0L
    }
}
