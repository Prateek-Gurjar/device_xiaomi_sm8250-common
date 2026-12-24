/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import org.lineageos.settings.charge.ChargeController
import org.lineageos.settings.charge.ChargerReader
import org.lineageos.settings.utils.FileUtils

data class BatteryHealthSnapshot(
    val levelPercent: Int,
    val statusLabel: String,
    val healthRating: String,
    val technology: String,
    val chargerType: String,
    val bypassActive: Boolean,
    val hwSohPercent: Int,           // Direct TI bq27z561 fuel-gauge SOH% (-1 if unavailable)
    val estimatedHealthPercent: Int, // charge_full / charge_full_design (-1 if unavailable)
    val chargeFullMah: Int,
    val chargeDesignMah: Int,
    val chargeCounterMah: Int,
    val cycleCount: Int,
    val resistanceMohm: Int,
    val voltageVolts: Float,
    val currentMa: Int,
    val powerWatts: Float,
    val tempCelsius: Float,
    val timeToFullSec: Long,
    val timeToEmptySec: Long,
) {
    val bestHealthPercent: Int
        get() = when {
            hwSohPercent in 1..100 -> hwSohPercent
            estimatedHealthPercent in 1..100 -> estimatedHealthPercent
            else -> -1
        }
}

/**
 * Battery Health & Stats reader tuned for POCO F4 (munch).
 * Probes TI bq27z561 fuel-gauge (/sys/class/power_supply/bms/*) and
 * qpnp-smb5 (/sys/class/power_supply/battery/*) with BatteryManager fallbacks.
 */
object BatteryHealthUtils {

    private const val BATT = "/sys/class/power_supply/battery"
    private const val BMS = "/sys/class/power_supply/bms"

    @JvmStatic
    fun readSnapshot(context: Context): BatteryHealthSnapshot {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val bm = context.getSystemService(BatteryManager::class.java)
        val charger = ChargerReader.read(context)

        val level = ChargeController.readBatteryCapacity(context)
        val tempC = ChargeController.readBatteryTempC(context)

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val statusLabel = when {
            charger.bypassActive -> "Bypass active"
            status == BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            status == BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            status == BatteryManager.BATTERY_STATUS_FULL -> "Full"
            status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }

        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthRating = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }

        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }
            ?: "Li-poly"

        // TI bq27z561 fuel-gauge health nodes (munch)
        val hwSoh = readIntFirst("$BMS/soh", "$BATT/soh")?.takeIf { it in 1..100 } ?: -1

        val fullMah = readLongFirst("$BMS/charge_full", "$BATT/charge_full")
            ?.let { normalizeMah(it) } ?: -1
        val designMah = readLongFirst("$BMS/charge_full_design", "$BATT/charge_full_design")
            ?.let { normalizeMah(it) } ?: -1
        val estimatedPct = if (fullMah > 0 && designMah > 0) {
            ((fullMah * 100f) / designMah).roundToInt().coerceIn(1, 100)
        } else {
            -1
        }

        val counterMah = readLongFirst("$BMS/charge_counter", "$BATT/charge_counter")
            ?.let { normalizeMah(it) }
            ?: bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                ?.takeIf { it > 0 }?.let { normalizeMah(it.toLong()) }
            ?: -1

        val cycles = readIntFirst("$BMS/cycle_count", "$BATT/cycle_count")?.takeIf { it >= 0 }
            ?: intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
            ?: -1

        val resistanceRaw = readLongFirst("$BMS/resistance", "$BATT/resistance")
        val resistanceMohm = if (resistanceRaw != null && resistanceRaw > 0) {
            if (resistanceRaw > 1000L) (resistanceRaw / 1000L).toInt() else resistanceRaw.toInt()
        } else {
            -1
        }

        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageV = if (voltageMv > 0) {
            voltageMv / 1000f
        } else {
            val uv = readLongFirst("$BATT/voltage_now", "$BMS/voltage_now") ?: -1L
            if (uv > 0) uv / 1_000_000f else -1f
        }

        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
            ?.toLong()
            ?: readLongFirst("$BATT/current_now", "$BMS/current_now")
            ?: Long.MIN_VALUE
        val currentMa = if (rawCurrent != Long.MIN_VALUE) {
            if (abs(rawCurrent) > 10_000L) (rawCurrent / 1000L).toInt() else rawCurrent.toInt()
        } else {
            Int.MIN_VALUE
        }

        val watts = when {
            charger.watts > 0f -> charger.watts
            voltageV > 0f && currentMa != Int.MIN_VALUE -> abs(voltageV * currentMa / 1000f)
            else -> -1f
        }

        val ttf = readLongFirst("$BMS/time_to_full_avg", "$BATT/time_to_full_avg")?.takeIf { it > 0 } ?: -1L
        val tte = readLongFirst("$BMS/time_to_empty_now", "$BATT/time_to_empty_now")?.takeIf { it > 0 } ?: -1L

        return BatteryHealthSnapshot(
            levelPercent = level,
            statusLabel = statusLabel,
            healthRating = healthRating,
            technology = tech,
            chargerType = charger.chargerType,
            bypassActive = charger.bypassActive,
            hwSohPercent = hwSoh,
            estimatedHealthPercent = estimatedPct,
            chargeFullMah = fullMah,
            chargeDesignMah = designMah,
            chargeCounterMah = counterMah,
            cycleCount = cycles,
            resistanceMohm = resistanceMohm,
            voltageVolts = voltageV,
            currentMa = currentMa,
            powerWatts = watts,
            tempCelsius = tempC,
            timeToFullSec = ttf,
            timeToEmptySec = tte,
        )
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "—"
        val mins = seconds / 60
        val h = mins / 60
        val m = mins % 60
        return if (h > 0) String.format(Locale.US, "%dh %dm", h, m) else String.format(Locale.US, "%dm", m)
    }

    private fun normalizeMah(raw: Long): Int =
        if (raw > 100_000L) (raw / 1000L).toInt() else raw.toInt()

    private fun readLongFirst(vararg paths: String): Long? {
        for (p in paths) {
            val v = FileUtils.readOneLine(p)?.trim()?.toLongOrNull()
            if (v != null) return v
        }
        return null
    }

    private fun readIntFirst(vararg paths: String): Int? =
        readLongFirst(*paths)?.toInt()
}
