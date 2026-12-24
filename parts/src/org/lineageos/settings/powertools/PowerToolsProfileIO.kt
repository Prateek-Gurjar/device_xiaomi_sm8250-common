/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.powertools

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/**
 * Exports and imports PowerTools Extended configurations as JSON.
 */
object PowerToolsProfileIO {
    private const val TAG = "PowerToolsProfileIO"
    private const val FORMAT_TAG = "xiaomiparts_powertools_v1"

    private val LONG_KEYS = setOf(
        PowerToolsManager.PREF_CPU_LITTLE_MIN,
        PowerToolsManager.PREF_CPU_LITTLE_MAX,
        PowerToolsManager.PREF_CPU_BIG_MIN,
        PowerToolsManager.PREF_CPU_BIG_MAX,
        PowerToolsManager.PREF_CPU_PRIME_MIN,
        PowerToolsManager.PREF_CPU_PRIME_MAX,
        PowerToolsManager.PREF_GPU_MIN_HZ,
        PowerToolsManager.PREF_GPU_MAX_HZ,
    )

    private val EXPORT_KEYS = listOf(
        PowerToolsManager.PREF_PRESET,
        PowerToolsManager.PREF_APPLY_ON_BOOT,
        PowerToolsManager.PREF_AUTO_BATTERY,
        PowerToolsManager.PREF_AUTO_BATTERY_LEVEL,
        PowerToolsManager.PREF_CPU_SCHEDUTIL_PROFILE,
        PowerToolsManager.PREF_CPU_UCLAMP_PROFILE,
        PowerToolsManager.PREF_CPU_PRIME_OFFLINE,
        PowerToolsManager.PREF_CPU_LIMIT_PRIME,
        PowerToolsManager.PREF_CPU_BG_CPUSET,
        PowerToolsManager.PREF_CPU_LITTLE_GOV,
        PowerToolsManager.PREF_CPU_LITTLE_MIN,
        PowerToolsManager.PREF_CPU_LITTLE_MAX,
        PowerToolsManager.PREF_CPU_BIG_GOV,
        PowerToolsManager.PREF_CPU_BIG_MIN,
        PowerToolsManager.PREF_CPU_BIG_MAX,
        PowerToolsManager.PREF_CPU_PRIME_GOV,
        PowerToolsManager.PREF_CPU_PRIME_MIN,
        PowerToolsManager.PREF_CPU_PRIME_MAX,
        PowerToolsManager.PREF_GPU_GOV,
        PowerToolsManager.PREF_GPU_MIN_HZ,
        PowerToolsManager.PREF_GPU_MAX_HZ,
        PowerToolsManager.PREF_GPU_IDLE_TIMER,
        PowerToolsManager.PREF_GPU_THERMAL_PWRLEVEL,
        PowerToolsManager.PREF_GPU_BUS_SPLIT,
        PowerToolsManager.PREF_GPU_NO_NAP,
        PowerToolsManager.PREF_ZRAM_SIZE_MB,
        PowerToolsManager.PREF_ZRAM_ALGO,
        PowerToolsManager.PREF_VM_SWAPPINESS,
        PowerToolsManager.PREF_VM_VFS_CACHE,
        PowerToolsManager.PREF_VM_PAGE_CLUSTER,
        PowerToolsManager.PREF_VM_DIRTY_PROFILE,
        PowerToolsManager.PREF_VM_WATERMARK_SCALE,
        PowerToolsManager.PREF_IO_SCHEDULER,
        PowerToolsManager.PREF_IO_READ_AHEAD,
        PowerToolsManager.PREF_IO_STATS,
        PowerToolsManager.PREF_IO_ADD_RANDOM,
        PowerToolsManager.PREF_NET_TCP,
        PowerToolsManager.PREF_NET_QDISC,
        PowerToolsManager.PREF_NET_FASTOPEN,
        PowerToolsManager.PREF_NET_TCP_ECN,
    )

    fun exportToUri(context: Context, uri: Uri): Boolean = runCatching {
        val all = PowerToolsManager.prefs(context).all
        val root = JSONObject().apply {
            put("_format", FORMAT_TAG)
            EXPORT_KEYS.forEach { key ->
                if (all.containsKey(key)) {
                    put(key, all[key])
                }
            }
        }
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(root.toString(2).toByteArray(StandardCharsets.UTF_8))
            out.flush()
            true
        } ?: false
    }.onFailure {
        Log.e(TAG, "Failed to export PowerTools profile", it)
    }.getOrDefault(false)

    fun importFromUri(context: Context, uri: Uri): Boolean = runCatching {
        val json = context.contentResolver.openInputStream(uri)?.use { input ->
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
        } ?: return false
        val root = JSONObject(json)
        val editor = PowerToolsManager.prefs(context).edit()
        EXPORT_KEYS.forEach { key ->
            if (!root.has(key) || root.isNull(key)) return@forEach
            val value = root.get(key)
            when {
                value is Boolean -> editor.putBoolean(key, value)
                value is String -> editor.putString(key, value)
                value is Number && key in LONG_KEYS -> editor.putLong(key, value.toLong())
                value is Number -> editor.putInt(key, value.toInt())
            }
        }
        editor.apply()
        PowerToolsManager.applySavedSettings(context)
        true
    }.onFailure {
        Log.e(TAG, "Failed to import PowerTools profile", it)
    }.getOrDefault(false)
}
