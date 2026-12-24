/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs
import org.lineageos.settings.utils.FileUtils

data class ChargerSnapshot(
    val plugged: Boolean,
    val charging: Boolean,
    val bypassActive: Boolean,
    val pumpActive: Boolean,
    val pumpName: String?,
    val chargerType: String,
    val volts: Float,
    val amps: Float,
    val watts: Float,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val pumpTempC: Int?,
    val currentLimitLevel: Int,
    val maxLimitLevel: Int,
)

/**
 * Live charging telemetry reader adapted for POCO F4 (munch / Qualcomm SM8250).
 * Probes qpnp-smb5 usb/battery nodes, plus bq2597x-standalone / bq2597x-master /
 * ln8000_charger charge-pump nodes when present, falling back to BatteryManager.
 */
object ChargerReader {

    private const val USB_DIR = "/sys/class/power_supply/usb"
    private const val BATT_DIR = "/sys/class/power_supply/battery"

    private val PUMP_CANDIDATES = listOf(
        "bq2597x-standalone",
        "bq2597x-master",
        "ln8000_charger",
    )

    @JvmStatic
    fun read(context: Context): ChargerSnapshot {
        val plugged = ChargeController.isChargerConnected(context)
        val bypassActive = ChargeController.isBypassSupported() && ChargeController.isNodeBypassEnabled()
        val battPercent = ChargeController.readBatteryCapacity(context)
        val battTempC = ChargeController.readBatteryTempC(context)
        val curLimit = if (ChargeController.isChargeLimitSupported()) {
            ChargeController.readCurrentLimitLevel()
        } else {
            -1
        }
        val maxLimit = if (ChargeController.isChargeLimitSupported()) {
            ChargeController.getMaxLimitLevel()
        } else {
            ChargeController.DEFAULT_MAX_LEVEL
        }

        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val isCharging = plugged && !bypassActive &&
            (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)

        if (!plugged) {
            return ChargerSnapshot(
                plugged = false,
                charging = false,
                bypassActive = false,
                pumpActive = false,
                pumpName = null,
                chargerType = "Unplugged",
                volts = -1f,
                amps = -1f,
                watts = -1f,
                batteryPercent = battPercent,
                batteryTempC = battTempC,
                pumpTempC = null,
                currentLimitLevel = curLimit,
                maxLimitLevel = maxLimit,
            )
        }

        // Detect active charge pump (bq2597x / ln8000 on munch)
        var pumpName: String? = null
        var pumpV = -1f
        var pumpA = -1f
        var pumpTemp: Int? = null

        for (candidate in PUMP_CANDIDATES) {
            val dir = "/sys/class/power_supply/$candidate"
            val busMv = readInt("$dir/ti_bus_voltage")
                ?: readInt("$dir/voltage_now")?.let { if (it > 100000) it / 1000 else it }
            val busMa = readInt("$dir/ti_bus_current")
                ?: readInt("$dir/current_now")?.let { if (abs(it) > 10000) abs(it) / 1000 else abs(it) }
            if (busMv != null && busMv >= 3500 && busMa != null && busMa >= 200) {
                pumpName = candidate
                pumpV = busMv / 1000f
                pumpA = busMa / 1000f
                pumpTemp = readInt("$dir/ti_die_temperature")?.takeIf { it in 10..120 }
                break
            }
        }

        val rawType = (FileUtils.readOneLine("$USB_DIR/real_type")
            ?: FileUtils.readOneLine("$USB_DIR/type"))?.trim()?.uppercase().orEmpty()
        val chargerType = when {
            pumpName != null && rawType.contains("PPS") -> "PD PPS (Turbo)"
            pumpName != null -> "Charge Pump"
            rawType.contains("PD_PPS") || rawType.contains("PPS") -> "PD PPS"
            rawType.contains("PD") -> "USB PD"
            rawType.contains("HVDCP") || rawType.contains("QC") -> "Quick Charge"
            rawType == "DCP" -> "AC Wall"
            rawType == "CDP" -> "CDP USB"
            rawType == "SDP" -> "Standard USB"
            rawType.isNotEmpty() -> rawType
            else -> "AC Charger"
        }

        // Voltage / current reading (prefer charge pump when active; else battery/usb sysfs or BatteryManager)
        val volts: Float
        val amps: Float
        if (pumpV > 0f && pumpA > 0f) {
            volts = pumpV
            amps = pumpA
        } else {
            val battUv = readInt("$BATT_DIR/voltage_now")
                ?: intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }?.times(1000)
            volts = if (battUv != null && battUv > 0) battUv / 1_000_000f else -1f

            val bm = context.getSystemService(BatteryManager::class.java)
            val rawBattCur = readInt("$BATT_DIR/current_now")
                ?: bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            amps = if (rawBattCur != null && rawBattCur != Int.MIN_VALUE) {
                val a = abs(rawBattCur).toFloat()
                if (a > 1000f) a / 1_000_000f else a / 1000f
            } else {
                -1f
            }
        }

        val watts = if (volts > 0f && amps >= 0f) volts * amps else -1f

        return ChargerSnapshot(
            plugged = true,
            charging = isCharging,
            bypassActive = bypassActive,
            pumpActive = pumpName != null,
            pumpName = pumpName,
            chargerType = chargerType,
            volts = volts,
            amps = amps,
            watts = watts,
            batteryPercent = battPercent,
            batteryTempC = battTempC,
            pumpTempC = pumpTemp,
            currentLimitLevel = curLimit,
            maxLimitLevel = maxLimit,
        )
    }

    private fun readInt(path: String): Int? {
        if (!FileUtils.isFileReadable(path)) return null
        return FileUtils.readOneLine(path)?.trim()?.toIntOrNull()
    }
}
