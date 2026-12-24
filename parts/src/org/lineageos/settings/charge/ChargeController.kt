/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.UserHandle
import android.util.Log
import androidx.preference.PreferenceManager
import java.io.File
import java.util.concurrent.Executors
import org.lineageos.settings.utils.FileUtils

/**
 * Unified hardware controller for POCO F4 (munch) / SM8250 charging features:
 *   1. Charge Speed Limit (Turbo Charging) via:
 *        /sys/class/power_supply/battery/charge_control_limit
 *      (qpnp-smb5 smblib_set_prop_system_temp_level, levels 0..15)
 *      On munch DTS (qcom,thermal-fcc-pps-bq):
 *        0 = 12.4A (67W Turbo), 3 = 8.0A (33W Balanced), 8 = 4.1A (18W Cool), 15 = 0.5A
 *   2. Bypass Charging via:
 *        /sys/class/power_supply/battery/input_suspend
 *      with hysteresis safety gates for battery level and temperature.
 */
object ChargeController {

    private const val TAG = "ChargeController"

    const val NODE_CHARGE_LIMIT = "/sys/class/power_supply/battery/charge_control_limit"
    const val NODE_CHARGE_LIMIT_MAX = "/sys/class/power_supply/battery/charge_control_limit_max"
    const val NODE_INPUT_SUSPEND = "/sys/class/power_supply/battery/input_suspend"
    const val NODE_FASTCHARGE_MODE = "/sys/class/power_supply/usb/fastcharge_mode"
    const val NODE_PD_VERIFIED = "/sys/class/power_supply/usb/pd_verifed"
    const val NODE_CHARGER_TEMP = "/sys/class/thermal/thermal_message/charger_temp"

    // SharedPreferences keys (single source of truth across UI, services, and QS tiles)
    const val PREF_LIMIT_ENABLED = "turbo_limit_enabled"
    const val PREF_LIMIT_LEVEL = "turbo_limit_level"
    const val PREF_BOOST_ENABLED = "charge_boost_enabled"
    const val PREF_BOOST_FORCE_AUTH = "charge_boost_force_auth"
    const val PREF_BYPASS_ENABLED = "bypass_charge"
    const val PREF_BYPASS_MAX_TEMP_C = "bypass_max_temp_c"
    const val PREF_BYPASS_MIN_LEVEL = "bypass_min_level"
    const val PREF_BYPASS_AUTO_LIMIT = "bypass_auto_limit_enabled"
    const val PREF_BYPASS_LIMIT_PCT = "bypass_auto_limit_pct"
    const val PREF_BYPASS_AUTO_GAMES = "bypass_auto_games"
    const val PREF_BYPASS_PER_APP = "bypass_per_app_enabled"
    const val PREF_BYPASS_APPS = "bypass_per_app_list"

    const val DEFAULT_AUTO_LIMIT_PCT = 80
    private const val AUTO_LIMIT_HYSTERESIS = 5

    // Curated presets matched to munch-sm8250.dtsi qcom,thermal-fcc-pps-bq
    const val LEVEL_TURBO_67W = 0       // 12.4A
    const val LEVEL_BALANCED_33W = 3    //  8.0A
    const val LEVEL_COOL_18W = 8        //  4.1A
    const val LEVEL_GENTLE_10W = 11     //  2.4A
    const val DEFAULT_MAX_LEVEL = 15

    // Safety defaults (with hysteresis)
    const val DEFAULT_MIN_BYPASS_LEVEL = 20
    const val DEFAULT_MAX_BYPASS_TEMP_C = 45
    private const val RESUME_CAPACITY_DELTA = 3
    private const val RESUME_TEMP_DELTA_C = 2

    /** Serializes sysfs writes off the main thread. */
    private val ioExecutor = Executors.newSingleThreadExecutor()

    /** Exact PPS fast-charge current table from arch/arm64/boot/dts/vendor/qcom/munch-sm8250.dtsi */
    val MUNCH_PPS_FCC_MA = intArrayOf(
        12400, 10000, 8800, 8000, 7000, 6000, 5600, 5000,
        4100, 3500, 3000, 2400, 2000, 1500, 1000, 500,
    )

    @Volatile
    private var lowBatteryLockout = false

    @Volatile
    private var highTempLockout = false

    @Volatile
    private var autoLimitTripped = false

    @Volatile
    private var inGameApp = false

    @Volatile
    private var inBypassListedApp = false

    @Volatile
    private var boostHotLockout = false

    private const val BOOST_TEMP_HOT_C = 42f
    private const val BOOST_TEMP_RESUME_C = 40f

    data class SafetyStatus(
        val safe: Boolean,
        val plugged: Boolean,
        val tempC: Float,
        val maxTempC: Int,
        val capacity: Int,
        val minCapacity: Int,
        val reason: String,
    )

    private fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    @JvmStatic
    fun isChargeLimitSupported(): Boolean =
        FileUtils.isFileReadable(NODE_CHARGE_LIMIT) && FileUtils.isFileWritable(NODE_CHARGE_LIMIT)

    @JvmStatic
    fun isBypassSupported(): Boolean =
        FileUtils.isFileReadable(NODE_INPUT_SUSPEND) && FileUtils.isFileWritable(NODE_INPUT_SUSPEND)

    @JvmStatic
    fun isChargeBoostSupported(): Boolean =
        FileUtils.fileExists(NODE_FASTCHARGE_MODE) || FileUtils.fileExists(NODE_CHARGER_TEMP)

    @JvmStatic
    fun isChargeBoostEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BOOST_ENABLED, false)

    @JvmStatic
    fun setChargeBoostEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_BOOST_ENABLED, enabled).apply()
        applyAsync(context)
        syncService(context)
    }

    @JvmStatic
    fun isBoostForceAuthEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BOOST_FORCE_AUTH, false)

    @JvmStatic
    fun setBoostForceAuthEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_BOOST_FORCE_AUTH, enabled).apply()
        applyAsync(context)
    }

    @JvmStatic
    fun isBoostHotGated(): Boolean = boostHotLockout

    @JvmStatic
    fun getMaxLimitLevel(): Int {
        val raw = FileUtils.readOneLine(NODE_CHARGE_LIMIT_MAX)?.trim()?.toIntOrNull()
        return if (raw != null && raw in 1..30) raw else DEFAULT_MAX_LEVEL
    }

    @JvmStatic
    fun readCurrentLimitLevel(): Int =
        FileUtils.readOneLine(NODE_CHARGE_LIMIT)?.trim()?.toIntOrNull() ?: -1

    @JvmStatic
    fun isNodeBypassEnabled(): Boolean =
        FileUtils.readOneLine(NODE_INPUT_SUSPEND)?.trim() == "1"

    @JvmStatic
    fun isLimitEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_LIMIT_ENABLED, false)

    @JvmStatic
    fun setLimitEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_LIMIT_ENABLED, enabled).apply()
        applyAsync(context)
        syncService(context)
        ChargeSpeedTileService.requestUpdate(context)
    }

    @JvmStatic
    fun getLimitLevel(context: Context): Int {
        val max = getMaxLimitLevel()
        return prefs(context).getInt(PREF_LIMIT_LEVEL, LEVEL_TURBO_67W).coerceIn(0, max)
    }

    @JvmStatic
    fun setLimitLevel(context: Context, level: Int) {
        val clamped = level.coerceIn(0, getMaxLimitLevel())
        prefs(context).edit().putInt(PREF_LIMIT_LEVEL, clamped).apply()
        applyAsync(context)
        ChargeSpeedTileService.requestUpdate(context)
    }

    @JvmStatic
    fun isBypassWanted(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BYPASS_ENABLED, false)

    @JvmStatic
    fun getBypassMaxTempC(context: Context): Int =
        prefs(context).getInt(PREF_BYPASS_MAX_TEMP_C, DEFAULT_MAX_BYPASS_TEMP_C).coerceIn(38, 50)

    @JvmStatic
    fun getBypassMinLevel(context: Context): Int =
        prefs(context).getInt(PREF_BYPASS_MIN_LEVEL, DEFAULT_MIN_BYPASS_LEVEL).coerceIn(10, 80)

    @JvmStatic
    fun isBypassAutoLimitEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BYPASS_AUTO_LIMIT, false)

    @JvmStatic
    fun setBypassAutoLimitEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_BYPASS_AUTO_LIMIT, enabled).apply()
        if (!enabled) autoLimitTripped = false
        applyAsync(context)
        syncService(context)
    }

    @JvmStatic
    fun getBypassLimitPercent(context: Context): Int =
        prefs(context).getInt(PREF_BYPASS_LIMIT_PCT, DEFAULT_AUTO_LIMIT_PCT).coerceIn(60, 95)

    @JvmStatic
    fun setBypassLimitPercent(context: Context, pct: Int) {
        prefs(context).edit().putInt(PREF_BYPASS_LIMIT_PCT, pct.coerceIn(60, 95)).apply()
        applyAsync(context)
    }

    @JvmStatic
    fun isBypassAutoGamesEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BYPASS_AUTO_GAMES, false)

    @JvmStatic
    fun setBypassAutoGamesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_BYPASS_AUTO_GAMES, enabled).apply()
        if (!enabled) inGameApp = false
        applyAsync(context)
        syncService(context)
    }

    @JvmStatic
    fun setForegroundIsGame(context: Context, isGame: Boolean) {
        if (inGameApp == isGame) return
        inGameApp = isGame
        if (isBypassAutoGamesEnabled(context)) {
            applyAsync(context)
        }
    }

    @JvmStatic
    fun isBypassPerAppEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PREF_BYPASS_PER_APP, false)

    @JvmStatic
    fun setBypassPerAppEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(PREF_BYPASS_PER_APP, enabled).apply()
        if (!enabled) inBypassListedApp = false
        applyAsync(context)
        syncService(context)
    }

    @JvmStatic
    fun getBypassApps(context: Context): Set<String> =
        prefs(context).getStringSet(PREF_BYPASS_APPS, emptySet())?.toSet() ?: emptySet()

    @JvmStatic
    fun setBypassAppSelected(context: Context, packageName: String, selected: Boolean) {
        val updated = getBypassApps(context).toMutableSet()
        if (selected) updated.add(packageName) else updated.remove(packageName)
        prefs(context).edit().putStringSet(PREF_BYPASS_APPS, updated).apply()
        applyAsync(context)
    }

    @JvmStatic
    fun setForegroundPackage(context: Context, pkg: String, isGame: Boolean) {
        val listed = pkg in getBypassApps(context)
        if (inGameApp == isGame && inBypassListedApp == listed) return
        inGameApp = isGame
        inBypassListedApp = listed
        if (isBypassAutoGamesEnabled(context) || isBypassPerAppEnabled(context)) {
            applyAsync(context)
        }
    }

    @JvmStatic
    fun isBypassAutoActive(): Boolean = autoLimitTripped || inGameApp || inBypassListedApp

    @JvmStatic
    fun setBypassMaxTempC(context: Context, tempC: Int) {
        prefs(context).edit().putInt(PREF_BYPASS_MAX_TEMP_C, tempC.coerceIn(38, 50)).apply()
        applyAsync(context)
    }

    @JvmStatic
    fun setBypassMinLevel(context: Context, level: Int) {
        prefs(context).edit().putInt(PREF_BYPASS_MIN_LEVEL, level.coerceIn(10, 80)).apply()
        applyAsync(context)
    }

    @JvmStatic
    fun estimateCurrentLabel(level: Int): String {
        val ma = MUNCH_PPS_FCC_MA.getOrNull(level) ?: return "Level $level"
        return String.format("%.1f A", ma / 1000f)
    }

    @JvmStatic
    fun estimateWattLabel(level: Int): String = when (level) {
        0 -> "~67W"
        1 -> "~50W"
        2 -> "~40W"
        3 -> "~33W"
        4 -> "~30W"
        5 -> "~25W"
        6 -> "~23W"
        7 -> "~21W"
        8 -> "~18W"
        9 -> "~15W"
        10 -> "~12W"
        11 -> "~10W"
        12 -> "~8W"
        13 -> "~6W"
        14 -> "~4W"
        15 -> "~2W"
        else -> "L$level"
    }

    @JvmStatic
    fun getPresetLabel(level: Int): String = when (level) {
        LEVEL_TURBO_67W -> "67W Turbo"
        LEVEL_BALANCED_33W -> "33W Balanced"
        LEVEL_COOL_18W -> "18W Cool"
        LEVEL_GENTLE_10W -> "10W Gentle"
        else -> "${estimateWattLabel(level)} (L$level)"
    }

    @JvmStatic
    fun checkBypassSafety(context: Context): SafetyStatus {
        val appContext = context.applicationContext
        val maxTemp = getBypassMaxTempC(appContext)
        val minCap = getBypassMinLevel(appContext)
        val plugged = isChargerConnected(appContext)
        val tempC = readBatteryTempC(appContext)
        val cap = readBatteryCapacity(appContext)

        // Update hysteresis lockouts
        if (cap < minCap) {
            lowBatteryLockout = true
        } else if (cap >= minCap + RESUME_CAPACITY_DELTA) {
            lowBatteryLockout = false
        }
        if (tempC >= maxTemp) {
            highTempLockout = true
        } else if (tempC <= maxTemp - RESUME_TEMP_DELTA_C) {
            highTempLockout = false
        }

        val reason = when {
            !isBypassSupported() -> "Bypass charging is not supported on this kernel"
            !plugged -> "Connect a charger first"
            highTempLockout -> String.format("Battery too warm (%.1f°C ≥ %d°C)", tempC, maxTemp)
            lowBatteryLockout -> "Battery level too low ($cap% < $minCap%)"
            else -> "All safety checks passed"
        }

        return SafetyStatus(
            safe = isBypassSupported() && plugged && !highTempLockout && !lowBatteryLockout,
            plugged = plugged,
            tempC = tempC,
            maxTempC = maxTemp,
            capacity = cap,
            minCapacity = minCap,
            reason = reason,
        )
    }

    @JvmStatic
    fun setBypassEnabled(context: Context, enable: Boolean): Boolean {
        prefs(context).edit().putBoolean(PREF_BYPASS_ENABLED, enable).apply()
        val ok = applyNow(context)
        syncService(context)
        BypassChargeTileService.updateTile(context)
        return ok
    }

    @JvmStatic
    fun applyAsync(context: Context) {
        val appContext = context.applicationContext
        ioExecutor.execute { applyNow(appContext) }
    }

    @Synchronized
    @JvmStatic
    fun applyNow(context: Context): Boolean {
        val appContext = context.applicationContext
        var ok = true

        // 1. Bypass charging (input_suspend) with manual + auto-limit + game auto-bypass & safety gates
        if (isBypassSupported()) {
            val cap = readBatteryCapacity(appContext)
            val autoLimitOn = isBypassAutoLimitEnabled(appContext)
            val limitPct = getBypassLimitPercent(appContext)
            if (autoLimitOn) {
                if (cap >= limitPct) autoLimitTripped = true
                else if (cap <= limitPct - AUTO_LIMIT_HYSTERESIS) autoLimitTripped = false
            } else {
                autoLimitTripped = false
            }

            val autoGameTrigger = isBypassAutoGamesEnabled(appContext) && inGameApp
            val perAppTrigger = isBypassPerAppEnabled(appContext) && inBypassListedApp
            val wantBypass = isBypassWanted(appContext) || autoLimitTripped || autoGameTrigger || perAppTrigger
            val shouldEngage = wantBypass && checkBypassSafety(appContext).safe
            val currentBypass = isNodeBypassEnabled()
            if (shouldEngage != currentBypass) {
                ok = FileUtils.writeLine(NODE_INPUT_SUSPEND, if (shouldEngage) "1" else "0") && ok
            }
        }

        // 2. Charge speed limit (charge_control_limit) — note qpnp-smb5 applies only when USB online
        if (isChargeLimitSupported()) {
            val targetLevel = if (isLimitEnabled(appContext)) getLimitLevel(appContext) else 0
            if (isChargerConnected(appContext) && !isNodeBypassEnabled()) {
                val cur = readCurrentLimitLevel()
                if (cur != targetLevel) {
                    ok = FileUtils.writeLine(NODE_CHARGE_LIMIT, targetLevel.toString()) && ok
                }
            }
        }

        // 3. Charge Boost (fastcharge_mode / charger_temp / optional pd_verifed) with 42°C guard
        if (isChargeBoostSupported()) {
            val tempC = readBatteryTempC(appContext)
            if (tempC >= BOOST_TEMP_HOT_C) boostHotLockout = true
            else if (tempC <= BOOST_TEMP_RESUME_C) boostHotLockout = false

            val boostOn = isChargeBoostEnabled(appContext) && !boostHotLockout &&
                isChargerConnected(appContext) && !isNodeBypassEnabled()
            if (FileUtils.fileExists(NODE_FASTCHARGE_MODE) && FileUtils.isFileWritable(NODE_FASTCHARGE_MODE)) {
                FileUtils.writeLine(NODE_FASTCHARGE_MODE, if (boostOn) "1" else "0")
            }
            if (FileUtils.fileExists(NODE_CHARGER_TEMP) && FileUtils.isFileWritable(NODE_CHARGER_TEMP)) {
                FileUtils.writeLine(NODE_CHARGER_TEMP, if (boostOn) "8" else "0")
            }
            if (boostOn && isBoostForceAuthEnabled(appContext) &&
                FileUtils.fileExists(NODE_PD_VERIFIED) && FileUtils.isFileWritable(NODE_PD_VERIFIED)
            ) {
                val curMode = FileUtils.readOneLine(NODE_FASTCHARGE_MODE)?.trim()
                if (curMode != "1") {
                    FileUtils.writeLine(NODE_PD_VERIFIED, "1")
                }
            }
        }

        return ok
    }

    @JvmStatic
    fun onPowerConnected(context: Context) {
        applyAsync(context)
        ChargeSpeedTileService.requestUpdate(context)
        BypassChargeTileService.updateTile(context)
    }

    @JvmStatic
    fun onPowerDisconnected(context: Context) {
        lowBatteryLockout = false
        highTempLockout = false
        autoLimitTripped = false
        ioExecutor.execute {
            if (isBypassSupported() && isNodeBypassEnabled()) {
                FileUtils.writeLine(NODE_INPUT_SUSPEND, "0")
            }
            // Clear bypass intent on unplug so device always charges normally next plug-in
            prefs(context).edit().putBoolean(PREF_BYPASS_ENABLED, false).apply()
            ChargeSpeedTileService.requestUpdate(context)
            BypassChargeTileService.updateTile(context)
        }
    }

    @JvmStatic
    fun resetToStock(context: Context) {
        prefs(context).edit()
            .putBoolean(PREF_LIMIT_ENABLED, false)
            .putInt(PREF_LIMIT_LEVEL, LEVEL_TURBO_67W)
            .putBoolean(PREF_BYPASS_ENABLED, false)
            .apply()
        lowBatteryLockout = false
        highTempLockout = false
        ioExecutor.execute {
            if (isBypassSupported()) FileUtils.writeLine(NODE_INPUT_SUSPEND, "0")
            if (isChargeLimitSupported()) FileUtils.writeLine(NODE_CHARGE_LIMIT, "0")
            ChargeSpeedTileService.requestUpdate(context)
            BypassChargeTileService.updateTile(context)
        }
        syncService(context)
    }

    @JvmStatic
    fun syncService(context: Context) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, ChargeControlService::class.java)
        val needed = (isChargeLimitSupported() && isLimitEnabled(appContext)) ||
            (isChargeBoostSupported() && isChargeBoostEnabled(appContext)) ||
            (isBypassSupported() && (
                isBypassWanted(appContext) ||
                    isBypassAutoLimitEnabled(appContext) ||
                    isBypassAutoGamesEnabled(appContext) ||
                    isBypassPerAppEnabled(appContext)
                ))
        if (needed) {
            runCatching { appContext.startServiceAsUser(intent, UserHandle.CURRENT) }
                .onFailure { Log.w(TAG, "Failed to start ChargeControlService", it) }
        } else {
            runCatching { appContext.stopService(intent) }
        }
    }

    @JvmStatic
    fun isChargerConnected(context: Context): Boolean {
        val usbOnline = FileUtils.readOneLine("/sys/class/power_supply/usb/online")?.trim()
        if (usbOnline == "1") return true
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    @JvmStatic
    fun readBatteryCapacity(context: Context): Int {
        FileUtils.readOneLine("/sys/class/power_supply/battery/capacity")?.trim()?.toIntOrNull()
            ?.takeIf { it in 0..100 }?.let { return it }
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 0
    }

    @JvmStatic
    fun readBatteryTempC(context: Context): Float {
        val raw = FileUtils.readOneLine("/sys/class/power_supply/battery/temp")?.trim()?.toIntOrNull()
        if (raw != null) {
            val c = if (raw > 100) raw / 10f else raw.toFloat()
            if (c in -20f..100f) return c
        }
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return if (tenths != Int.MIN_VALUE) tenths / 10f else 25f
    }

    @JvmStatic
    fun isLowBatteryGated(): Boolean = lowBatteryLockout

    @JvmStatic
    fun isHighTempGated(): Boolean = highTempLockout

    @JvmStatic
    fun getNodeAccessibilitySummary(): String =
        "limit=${File(NODE_CHARGE_LIMIT).exists()}/${File(NODE_CHARGE_LIMIT).canWrite()}, " +
            "bypass=${File(NODE_INPUT_SUSPEND).exists()}/${File(NODE_INPUT_SUSPEND).canWrite()}"
}
