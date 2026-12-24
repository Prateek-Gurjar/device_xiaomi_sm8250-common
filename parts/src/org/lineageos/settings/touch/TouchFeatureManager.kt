/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.os.IHwBinder
import android.util.Log
import android.view.Surface
import vendor.xiaomi.hardware.touchfeature.V1_0.ITouchFeature

/**
 * Hardware abstraction wrapper around vendor.xiaomi.hardware.touchfeature@1.0.
 *
 * Mode indices verified against re-noroi/kernel_sm8250:
 *   drivers/input/touchscreen/xiaomi/xiaomi_touch.h (CONFIG_TOUCHSCREEN_SUPPORT_NEW_GAME_MODE=y)
 *   drivers/input/touchscreen/focaltech_3658u/focaltech_core.c (POCO F4 / munch)
 *
 * On munch (focaltech_3658u), the DTS defines:
 *   touch-range-array  = <1 5 10 15 20> (modes 2..5 report min=1, max=5)
 *   touch-def-array    = <3 3 3 3>      (modes 2..5 report def=3)
 *   touch-expert-array = 3 presets      (mode 6 reports min=1, max=3, def=1)
 *   Touch_Edge_Filter  = 0..3, def=2
 *
 * Ranges are queried dynamically from the HAL at runtime so other SM8250 devices
 * with different touch controllers remain fully compatible.
 */
object TouchFeatureManager {

    private const val TAG = "TouchFeatureManager"

    // Xiaomi TouchFeature mode IDs
    const val MODE_GAME_MODE = 0
    const val MODE_ACTIVE_MODE = 1
    const val MODE_UP_THRESHOLD = 2
    const val MODE_TOLERANCE = 3
    const val MODE_AIM_SENSITIVITY = 4
    const val MODE_TAP_STABILITY = 5
    const val MODE_EXPERT_MODE = 6
    const val MODE_EDGE_FILTER = 7
    const val MODE_PANEL_ORIENTATION = 8
    const val MODE_REPORT_RATE = 9

    val MANUAL_TUNING_MODES = listOf(
        MODE_UP_THRESHOLD,
        MODE_TOLERANCE,
        MODE_AIM_SENSITIVITY,
        MODE_TAP_STABILITY,
        MODE_EDGE_FILTER,
    )

    val DEBUG_MODES = listOf(
        "Game Mode" to MODE_GAME_MODE,
        "Active Mode" to MODE_ACTIVE_MODE,
        "Touch-up Threshold" to MODE_UP_THRESHOLD,
        "Jitter Tolerance" to MODE_TOLERANCE,
        "Aim Sensitivity" to MODE_AIM_SENSITIVITY,
        "Tap Stability" to MODE_TAP_STABILITY,
        "Expert Mode" to MODE_EXPERT_MODE,
        "Edge Filter" to MODE_EDGE_FILTER,
        "Panel Orientation" to MODE_PANEL_ORIENTATION,
        "Report Rate" to MODE_REPORT_RATE,
    )

    data class ModeRange(val min: Int, val max: Int, val def: Int)

    data class ModeQuery(
        val cur: Int?,
        val def: Int?,
        val min: Int?,
        val max: Int?,
        val values: List<Int>?,
    ) {
        val isValid: Boolean
            get() = min != null && max != null && max >= min
    }

    // Fallback ranges matching POCO F4 (munch) focaltech_3658u DTS when HAL metadata is missing
    private val FALLBACK_RANGES = mapOf(
        MODE_GAME_MODE to ModeRange(0, 1, 0),
        MODE_ACTIVE_MODE to ModeRange(0, 1, 0),
        MODE_UP_THRESHOLD to ModeRange(1, 5, 3),
        MODE_TOLERANCE to ModeRange(1, 5, 3),
        MODE_AIM_SENSITIVITY to ModeRange(1, 5, 3),
        MODE_TAP_STABILITY to ModeRange(1, 5, 3),
        MODE_EXPERT_MODE to ModeRange(1, 3, 1),
        MODE_EDGE_FILTER to ModeRange(0, 3, 2),
        MODE_PANEL_ORIENTATION to ModeRange(0, 3, 0),
    )

    @Volatile
    private var touchFeature: ITouchFeature? = null

    private val rangeCache = mutableMapOf<Int, ModeRange?>()

    private val deathRecipient = IHwBinder.DeathRecipient {
        synchronized(this) {
            Log.w(TAG, "ITouchFeature service died, clearing cached proxy")
            touchFeature = null
            rangeCache.clear()
        }
    }

    @Synchronized
    private fun getService(): ITouchFeature? {
        touchFeature?.let { return it }
        return runCatching {
            ITouchFeature.getService(true)?.also { service ->
                runCatching { service.linkToDeath(deathRecipient, 0L) }
                touchFeature = service
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to bind ITouchFeature service", e)
        }.getOrNull()
    }

    @JvmStatic
    fun isAvailable(): Boolean = getService() != null

    @JvmStatic
    @Synchronized
    fun clearCache() {
        rangeCache.clear()
    }

    fun queryMode(mode: Int): ModeQuery {
        val service = getService()
            ?: return ModeQuery(null, null, null, null, null)

        fun <T> safeCall(block: (ITouchFeature) -> T): T? =
            runCatching { block(service) }.onFailure { e ->
                Log.w(TAG, "queryMode($mode) call failed: ${e.message}")
            }.getOrNull()

        return ModeQuery(
            cur = safeCall { it.getTouchModeCurValue(mode) },
            def = safeCall { it.getTouchModeDefValue(mode) },
            min = safeCall { it.getTouchModeMinValue(mode) },
            max = safeCall { it.getTouchModeMaxValue(mode) },
            values = safeCall { it.getModeValues(mode)?.toList() },
        )
    }

    @Synchronized
    fun getModeRange(mode: Int): ModeRange? {
        if (rangeCache.containsKey(mode)) {
            return rangeCache[mode]
        }
        val queried = queryMode(mode)
        val range = if (queried.min != null && queried.max != null && queried.max > queried.min) {
            val safeDef = (queried.def ?: queried.min).coerceIn(queried.min, queried.max)
            ModeRange(queried.min, queried.max, safeDef)
        } else {
            // Only fall back for known core modes when the HAL itself is connected
            if (isAvailable()) FALLBACK_RANGES[mode] else null
        }
        rangeCache[mode] = range
        return range
    }

    fun isModeSupported(mode: Int): Boolean {
        val queried = queryMode(mode)
        if (queried.min != null && queried.max != null) {
            return queried.max > queried.min
        }
        return mode in listOf(
            MODE_GAME_MODE,
            MODE_ACTIVE_MODE,
            MODE_UP_THRESHOLD,
            MODE_TOLERANCE,
            MODE_EDGE_FILTER,
            MODE_PANEL_ORIENTATION,
        ) && isAvailable()
    }

    fun getSupportedTuningModes(): List<Int> =
        MANUAL_TUNING_MODES.filter { mode ->
            val range = getModeRange(mode)
            range != null && range.max > range.min
        }

    fun getExpertRange(): ModeRange =
        getModeRange(MODE_EXPERT_MODE) ?: ModeRange(1, 3, 1)

    fun setTouchMode(mode: Int, value: Int): Boolean {
        val service = getService() ?: run {
            Log.w(TAG, "ITouchFeature unavailable; cannot set mode $mode=$value")
            return false
        }
        val range = getModeRange(mode)
        val clamped = if (range != null) value.coerceIn(range.min, range.max) else value
        return runCatching {
            service.setTouchMode(mode, clamped)
            true
        }.onFailure { e ->
            Log.e(TAG, "setTouchMode($mode, $clamped) failed", e)
            resetProxyOnError()
        }.getOrDefault(false)
    }

    fun setGameMode(enabled: Boolean): Boolean =
        setTouchMode(MODE_GAME_MODE, if (enabled) 1 else 0)

    fun setActiveMode(enabled: Boolean): Boolean =
        setTouchMode(MODE_ACTIVE_MODE, if (enabled) 1 else 0)

    fun setPanelOrientation(surfaceRotation: Int): Boolean {
        val touchRotation = when (surfaceRotation) {
            Surface.ROTATION_90 -> 1
            Surface.ROTATION_180 -> 2
            Surface.ROTATION_270 -> 3
            else -> 0
        }
        return setTouchMode(MODE_PANEL_ORIENTATION, touchRotation)
    }

    /**
     * Applies a full per-app TouchProfile.
     * Matches focaltech_3658u driver behavior:
     *   - Setting MODE_EXPERT_MODE sets is_expert_mode = true in kernel.
     *   - Setting modes 2..5 sets is_expert_mode = false in kernel.
     * Therefore we apply tuning values cleanly in one path (never both), then
     * enable Game Mode, Active Mode, Edge Filter, and Panel Orientation.
     */
    fun applyProfile(profile: TouchProfile, surfaceRotation: Int): Boolean {
        if (!isAvailable()) return false
        var ok = true
        ok = setTouchMode(MODE_GAME_MODE, 1) && ok
        ok = setTouchMode(MODE_ACTIVE_MODE, 1) && ok

        if (profile.expertMode && getModeRange(MODE_EXPERT_MODE) != null) {
            ok = setTouchMode(MODE_EXPERT_MODE, profile.expertPreset) && ok
        } else {
            ok = setTouchMode(MODE_UP_THRESHOLD, profile.upThreshold) && ok
            ok = setTouchMode(MODE_TOLERANCE, profile.tolerance) && ok
            if (getModeRange(MODE_AIM_SENSITIVITY) != null) {
                ok = setTouchMode(MODE_AIM_SENSITIVITY, profile.aimSensitivity) && ok
            }
            if (getModeRange(MODE_TAP_STABILITY) != null) {
                ok = setTouchMode(MODE_TAP_STABILITY, profile.tapStability) && ok
            }
        }

        ok = setTouchMode(MODE_EDGE_FILTER, profile.edgeFilter) && ok
        ok = setPanelOrientation(surfaceRotation) && ok
        return ok
    }

    /**
     * Resets all touch modes back to kernel defaults.
     * On focaltech_3658u, resetTouchMode(MODE_GAME_MODE) resets modes 0..8
     * (preserving Touch_Panel_Orientation) and clears gamemode/expert flags.
     */
    fun resetModes(): Boolean {
        val service = getService() ?: return false
        return runCatching {
            service.resetTouchMode(MODE_GAME_MODE)
            service.resetTouchMode(MODE_PANEL_ORIENTATION)
            true
        }.onFailure { e ->
            Log.e(TAG, "resetModes() failed", e)
            resetProxyOnError()
        }.getOrDefault(false)
    }

    @Synchronized
    private fun resetProxyOnError() {
        touchFeature = null
        rangeCache.clear()
    }
}
