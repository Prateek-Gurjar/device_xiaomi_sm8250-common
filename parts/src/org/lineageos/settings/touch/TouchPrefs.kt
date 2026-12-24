/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

data class TouchProfile(
    val enabled: Boolean = false,
    val expertMode: Boolean = false,
    val expertPreset: Int = 1,
    val upThreshold: Int = 3,
    val tolerance: Int = 3,
    val aimSensitivity: Int = 3,
    val tapStability: Int = 3,
    val edgeFilter: Int = 2,
    val boostHtsr: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("expertMode", expertMode)
        put("expertPreset", expertPreset)
        put("upThreshold", upThreshold)
        put("tolerance", tolerance)
        put("aimSensitivity", aimSensitivity)
        put("tapStability", tapStability)
        put("edgeFilter", edgeFilter)
        put("boostHtsr", boostHtsr)
    }

    companion object {
        fun fromJson(json: JSONObject, defaults: TouchProfile = TouchProfile()): TouchProfile =
            TouchProfile(
                enabled = json.optBoolean("enabled", defaults.enabled),
                expertMode = json.optBoolean("expertMode", defaults.expertMode),
                expertPreset = json.optInt("expertPreset", defaults.expertPreset),
                upThreshold = json.optInt("upThreshold", defaults.upThreshold),
                tolerance = json.optInt("tolerance", defaults.tolerance),
                aimSensitivity = json.optInt("aimSensitivity", defaults.aimSensitivity),
                tapStability = json.optInt("tapStability", defaults.tapStability),
                edgeFilter = json.optInt("edgeFilter", defaults.edgeFilter),
                boostHtsr = json.optBoolean("boostHtsr", defaults.boostHtsr),
            )
    }
}

/**
 * Single unified Device-Protected SharedPreferences store for HTSR, TouchFeature
 * Game Mode profiles, custom apps, and UI style preferences.
 *
 * Automatically migrates legacy fragmented preferences from older XiaomiParts builds:
 *   - "SHAREDHTSR" int preference (old TouchSamplingSettingsFragment)
 *   - "htsr_enable" boolean default pref (old TouchSamplingTileService)
 *   - per-app "game,response,sensitivity,resistant" CSV strings (old TouchSettingsFragment)
 */
object TouchPrefs {

    const val PREFS_NAME = "touch_control_prefs"

    const val KEY_HTSR_GLOBAL = "htsr_global_enabled"
    const val KEY_HTSR_AUTO = "htsr_auto_enabled"
    const val KEY_HTSR_APPS = "htsr_auto_apps"
    const val KEY_GAME_MODE_AUTO = "touch_game_mode_auto_enabled"
    const val KEY_GYRO_BOOST = "touch_gyro_boost_enabled"
    const val KEY_CUSTOM_PACKAGES = "touch_custom_packages"
    const val KEY_AMOLED_BLACK = "ui_amoled_black"
    const val KEY_MIGRATED_LEGACY = "legacy_migrated_v1"

    private const val PROFILE_PREFIX = "profile_"
    private const val LEGACY_HTSR_PREFS = "SHAREDHTSR"
    private const val LEGACY_HTSR_TILE_KEY = "htsr_enable"

    fun getSharedPreferences(context: Context): SharedPreferences {
        val dpsContext = context.createDeviceProtectedStorageContext()
        val prefs = dpsContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMigrated(dpsContext, prefs)
        return prefs
    }

    @Synchronized
    private fun ensureMigrated(context: Context, prefs: SharedPreferences) {
        if (prefs.getBoolean(KEY_MIGRATED_LEGACY, false)) return
        val editor = prefs.edit()

        runCatching {
            val legacyHtsr = context.getSharedPreferences(LEGACY_HTSR_PREFS, Context.MODE_PRIVATE)
            val legacyIntEnabled = legacyHtsr.getInt(LEGACY_HTSR_PREFS, 0) == 1
            val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(context)
            val legacyTileEnabled = defaultPrefs.getBoolean(LEGACY_HTSR_TILE_KEY, false)
            if (legacyIntEnabled || legacyTileEnabled) {
                editor.putBoolean(KEY_HTSR_GLOBAL, true)
            }

            // Migrate legacy ThermalUtils CSV touch profiles ("game,response,sensitivity,resistant")
            val customSet = mutableSetOf<String>()
            for ((key, value) in defaultPrefs.all) {
                if (!key.contains('.') || value !is String) continue
                val parts = value.split(",")
                if (parts.size != 4) continue
                val numbers = parts.mapNotNull { it.trim().toIntOrNull() }
                if (numbers.size != 4) continue
                val enabled = numbers[0] == 1
                if (!enabled && numbers.drop(1).all { it == 0 }) continue

                // Legacy UI used 0..3; kernel munch focaltech_3658u uses 1..5 for threshold/tolerance
                val profile = TouchProfile(
                    enabled = enabled,
                    expertMode = false,
                    expertPreset = 1,
                    upThreshold = (numbers[1] + 1).coerceIn(1, 5),
                    tolerance = (numbers[2] + 1).coerceIn(1, 5),
                    aimSensitivity = 3,
                    tapStability = 3,
                    edgeFilter = numbers[3].coerceIn(0, 3),
                    boostHtsr = true,
                )
                editor.putString(profileKey(key), profile.toJson().toString())
                customSet.add(key)
            }
            if (customSet.isNotEmpty()) {
                editor.putStringSet(KEY_CUSTOM_PACKAGES, customSet)
            }
        }

        editor.putBoolean(KEY_MIGRATED_LEGACY, true).apply()
    }

    private fun profileKey(packageName: String) = "$PROFILE_PREFIX$packageName"

    fun defaultProfile(): TouchProfile {
        val upDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_UP_THRESHOLD)?.def ?: 3
        val tolDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_TOLERANCE)?.def ?: 3
        val aimDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_AIM_SENSITIVITY)?.def ?: 3
        val tapDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_TAP_STABILITY)?.def ?: 3
        val edgeDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_EDGE_FILTER)?.def ?: 2
        val expDef = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_EXPERT_MODE)?.def ?: 1
        return TouchProfile(
            enabled = false,
            expertMode = false,
            expertPreset = expDef,
            upThreshold = upDef,
            tolerance = tolDef,
            aimSensitivity = aimDef,
            tapStability = tapDef,
            edgeFilter = edgeDef,
            boostHtsr = true,
        )
    }

    @JvmStatic
    fun isHtsrGlobalEnabled(context: Context): Boolean =
        getSharedPreferences(context).getBoolean(KEY_HTSR_GLOBAL, false)

    @JvmStatic
    fun setHtsrGlobalEnabled(context: Context, enabled: Boolean) {
        getSharedPreferences(context).edit().putBoolean(KEY_HTSR_GLOBAL, enabled).apply()
    }

    @JvmStatic
    fun isHtsrAutoEnabled(context: Context): Boolean =
        getSharedPreferences(context).getBoolean(KEY_HTSR_AUTO, false)

    @JvmStatic
    fun setHtsrAutoEnabled(context: Context, enabled: Boolean) {
        getSharedPreferences(context).edit().putBoolean(KEY_HTSR_AUTO, enabled).apply()
    }

    fun getHtsrAutoApps(context: Context): Set<String> =
        getSharedPreferences(context).getStringSet(KEY_HTSR_APPS, emptySet())?.toSet() ?: emptySet()

    fun setHtsrAutoApps(context: Context, apps: Set<String>) {
        getSharedPreferences(context).edit().putStringSet(KEY_HTSR_APPS, apps.toSet()).apply()
    }

    fun setHtsrAppEnabled(context: Context, packageName: String, enabled: Boolean) {
        val updated = getHtsrAutoApps(context).toMutableSet()
        if (enabled) updated.add(packageName) else updated.remove(packageName)
        setHtsrAutoApps(context, updated)
    }

    fun isGameModeAutoEnabled(context: Context): Boolean =
        getSharedPreferences(context).getBoolean(KEY_GAME_MODE_AUTO, true)

    fun setGameModeAutoEnabled(context: Context, enabled: Boolean) {
        getSharedPreferences(context).edit().putBoolean(KEY_GAME_MODE_AUTO, enabled).apply()
    }

    fun getCustomPackages(context: Context): Set<String> =
        getSharedPreferences(context).getStringSet(KEY_CUSTOM_PACKAGES, emptySet())?.toSet() ?: emptySet()

    fun addCustomPackage(context: Context, packageName: String) {
        val updated = getCustomPackages(context).toMutableSet()
        updated.add(packageName)
        getSharedPreferences(context).edit().putStringSet(KEY_CUSTOM_PACKAGES, updated).apply()
    }

    fun removeCustomPackage(context: Context, packageName: String) {
        val updated = getCustomPackages(context).toMutableSet()
        updated.remove(packageName)
        getSharedPreferences(context).edit()
            .putStringSet(KEY_CUSTOM_PACKAGES, updated)
            .remove(profileKey(packageName))
            .apply()
    }

    fun getProfile(context: Context, packageName: String): TouchProfile {
        val raw = getSharedPreferences(context).getString(profileKey(packageName), null)
        val defaults = defaultProfile()
        if (raw.isNullOrBlank()) return defaults
        return runCatching {
            TouchProfile.fromJson(JSONObject(raw), defaults)
        }.getOrDefault(defaults)
    }

    fun hasConfiguredProfile(context: Context, packageName: String): Boolean {
        val prefs = getSharedPreferences(context)
        return prefs.contains(profileKey(packageName))
    }

    fun hasAnyEnabledGameProfile(context: Context): Boolean {
        val prefs = getSharedPreferences(context)
        for ((key, value) in prefs.all) {
            if (!key.startsWith(PROFILE_PREFIX) || value !is String) continue
            val enabled = runCatching { JSONObject(value).optBoolean("enabled", false) }.getOrDefault(false)
            if (enabled) return true
        }
        return false
    }

    fun setProfile(context: Context, packageName: String, profile: TouchProfile) {
        getSharedPreferences(context).edit()
            .putString(profileKey(packageName), profile.toJson().toString())
            .apply()
    }

    fun resetProfile(context: Context, packageName: String) {
        getSharedPreferences(context).edit()
            .remove(profileKey(packageName))
            .apply()
    }

    fun isGyroBoostEnabled(context: Context): Boolean =
        getSharedPreferences(context).getBoolean(KEY_GYRO_BOOST, true)

    fun setGyroBoostEnabled(context: Context, enabled: Boolean) {
        getSharedPreferences(context).edit().putBoolean(KEY_GYRO_BOOST, enabled).apply()
    }

    fun isAmoledBlackEnabled(context: Context): Boolean =
        getSharedPreferences(context).getBoolean(KEY_AMOLED_BLACK, false)

    fun setAmoledBlackEnabled(context: Context, enabled: Boolean) {
        getSharedPreferences(context).edit().putBoolean(KEY_AMOLED_BLACK, enabled).apply()
    }

    fun exportSettings(context: Context): JSONObject {
        val profiles = JSONObject()
        val prefs = getSharedPreferences(context)
        for ((key, value) in prefs.all) {
            if (!key.startsWith(PROFILE_PREFIX) || value !is String) continue
            runCatching {
                profiles.put(key.removePrefix(PROFILE_PREFIX), JSONObject(value))
            }
        }
        return JSONObject().apply {
            put(KEY_HTSR_GLOBAL, isHtsrGlobalEnabled(context))
            put(KEY_HTSR_AUTO, isHtsrAutoEnabled(context))
            put(KEY_HTSR_APPS, JSONArray(getHtsrAutoApps(context).sorted()))
            put(KEY_GAME_MODE_AUTO, isGameModeAutoEnabled(context))
            put(KEY_GYRO_BOOST, isGyroBoostEnabled(context))
            put(KEY_CUSTOM_PACKAGES, JSONArray(getCustomPackages(context).sorted()))
            put(KEY_AMOLED_BLACK, isAmoledBlackEnabled(context))
            put("profiles", profiles)
        }
    }

    fun importSettings(context: Context, json: JSONObject) {
        val editor = getSharedPreferences(context).edit()
        if (json.has(KEY_HTSR_GLOBAL)) {
            editor.putBoolean(KEY_HTSR_GLOBAL, json.optBoolean(KEY_HTSR_GLOBAL, false))
        }
        if (json.has(KEY_HTSR_AUTO)) {
            editor.putBoolean(KEY_HTSR_AUTO, json.optBoolean(KEY_HTSR_AUTO, false))
        }
        if (json.has(KEY_GAME_MODE_AUTO)) {
            editor.putBoolean(KEY_GAME_MODE_AUTO, json.optBoolean(KEY_GAME_MODE_AUTO, true))
        }
        if (json.has(KEY_GYRO_BOOST)) {
            editor.putBoolean(KEY_GYRO_BOOST, json.optBoolean(KEY_GYRO_BOOST, true))
        }
        if (json.has(KEY_AMOLED_BLACK)) {
            editor.putBoolean(KEY_AMOLED_BLACK, json.optBoolean(KEY_AMOLED_BLACK, false))
        }
        if (json.has(KEY_HTSR_APPS)) {
            val array = json.optJSONArray(KEY_HTSR_APPS)
            val set = mutableSetOf<String>()
            if (array != null) {
                for (i in 0 until array.length()) {
                    array.optString(i)?.takeIf { it.isNotBlank() }?.let(set::add)
                }
            }
            editor.putStringSet(KEY_HTSR_APPS, set)
        }
        if (json.has(KEY_CUSTOM_PACKAGES)) {
            val array = json.optJSONArray(KEY_CUSTOM_PACKAGES)
            val set = mutableSetOf<String>()
            if (array != null) {
                for (i in 0 until array.length()) {
                    array.optString(i)?.takeIf { it.isNotBlank() }?.let(set::add)
                }
            }
            editor.putStringSet(KEY_CUSTOM_PACKAGES, set)
        }
        val profiles = json.optJSONObject("profiles")
        if (profiles != null) {
            val keys = profiles.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val obj = profiles.optJSONObject(pkg) ?: continue
                editor.putString(profileKey(pkg), TouchProfile.fromJson(obj, defaultProfile()).toJson().toString())
            }
        }
        editor.apply()
    }
}
