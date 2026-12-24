/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.UserHandle
import android.util.Log
import android.view.Display
import android.view.Surface

/**
 * Single coordinator for HTSR (bump_sample_rate) and Xiaomi TouchFeature HAL.
 *
 * Ensures correct ordering on focaltech_3658u / xiaomi_touch:
 *   1. bump_sample_rate=1 writes hardcoded driver values for modes 0, 1, 2, 3, 7.
 *   2. bump_sample_rate=0 calls resetMode(0), wiping all active tuning modes.
 *
 * Therefore, whenever an app Game Mode profile is active AND HTSR is wanted,
 * we ALWAYS write bump_sample_rate=1 FIRST, then apply ITouchFeature tuning values
 * SECOND so the user's custom values win and never get overwritten.
 */
object TouchControlCoordinator {

    private const val TAG = "TouchControlCoordinator"

    @Volatile
    private var lastHtsrActive = false

    @Volatile
    private var lastGameModeActive = false

    @Volatile
    private var lastActivePackage: String? = null

    @Volatile
    var lastStatusSummary: String = "Idle"
        private set

    fun shouldRunService(context: Context): Boolean {
        val htsrAvailable = TouchSamplingUtils.isSupported()
        val halAvailable = TouchFeatureManager.isAvailable()
        val needHtsr = htsrAvailable && (
            TouchPrefs.isHtsrGlobalEnabled(context) ||
                TouchPrefs.isHtsrAutoEnabled(context)
            )
        val needGameMode = (halAvailable || htsrAvailable) &&
            TouchPrefs.isGameModeAutoEnabled(context) &&
            (TouchPrefs.hasAnyEnabledGameProfile(context) || TouchPrefs.isGyroBoostEnabled(context))
        return needHtsr || needGameMode
    }

    @JvmStatic
    fun syncService(context: Context) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, TouchControlService::class.java)
        if (shouldRunService(appContext)) {
            runCatching {
                appContext.startServiceAsUser(intent, UserHandle.CURRENT)
            }.onFailure { e ->
                Log.w(TAG, "Failed to start TouchControlService", e)
            }
        } else {
            runCatching { appContext.stopService(intent) }
            applyState(appContext, null, screenOn = true)
        }
    }

    @JvmStatic
    @Synchronized
    fun applyState(
        context: Context,
        foregroundPackage: String?,
        screenOn: Boolean = true,
    ) {
        val rotation = currentRotation(context)

        if (!screenOn) {
            if (lastHtsrActive || TouchSamplingUtils.readHardwareState()) {
                TouchSamplingUtils.writeState(false)
            }
            if (lastGameModeActive) {
                TouchFeatureManager.resetModes()
            }
            lastHtsrActive = false
            lastGameModeActive = false
            lastActivePackage = null
            lastStatusSummary = "Screen off (default)"
            return
        }

        val profile = if (
            foregroundPackage != null &&
            TouchPrefs.isGameModeAutoEnabled(context) &&
            TouchPrefs.hasConfiguredProfile(context, foregroundPackage)
        ) {
            TouchPrefs.getProfile(context, foregroundPackage)
        } else {
            null
        }

        val wantGameMode = profile?.enabled == true && TouchFeatureManager.isAvailable()
        val wantAutoHtsr = TouchPrefs.isHtsrAutoEnabled(context) &&
            foregroundPackage != null &&
            TouchPrefs.getHtsrAutoApps(context).contains(foregroundPackage)
        val wantProfileHtsr = profile?.enabled == true && profile.boostHtsr
        val wantHtsr = TouchSamplingUtils.isSupported() && (
            TouchPrefs.isHtsrGlobalEnabled(context) || wantAutoHtsr || wantProfileHtsr
            )

        // Step 1: Handle HTSR transition FIRST (because writing "0" resets all modes,
        // and writing "1" overwrites modes 0, 1, 2, 3, 7 in xiaomi_touch.c).
        val htsrChanged = wantHtsr != lastHtsrActive
        if (!wantHtsr && lastHtsrActive) {
            TouchSamplingUtils.writeState(false)
            lastHtsrActive = false
            // Driver resetMode(0) just wiped Game Mode too
            lastGameModeActive = false
        } else if (wantHtsr && (!lastHtsrActive || !TouchSamplingUtils.readHardwareState())) {
            TouchSamplingUtils.writeState(true)
            lastHtsrActive = true
        }

        // Step 2: Apply or reset TouchFeature Game Mode tuning AFTER HTSR.
        if (wantGameMode && profile != null) {
            val needReapply = !lastGameModeActive || htsrChanged || lastActivePackage != foregroundPackage
            if (needReapply) {
                TouchFeatureManager.applyProfile(profile, rotation)
                lastGameModeActive = true
                lastActivePackage = foregroundPackage
            } else {
                TouchFeatureManager.setPanelOrientation(rotation)
            }
        } else if (lastGameModeActive) {
            TouchFeatureManager.resetModes()
            lastGameModeActive = false
            lastActivePackage = null
            // Re-assert HTSR if global/auto HTSR is still desired after resetting Game Mode
            if (wantHtsr) {
                TouchSamplingUtils.writeState(true)
                lastHtsrActive = true
            }
        } else if (wantHtsr) {
            TouchFeatureManager.setPanelOrientation(rotation)
        }

        lastStatusSummary = buildString {
            when {
                wantGameMode && wantHtsr -> append("Game Mode + HTSR ($foregroundPackage)")
                wantGameMode -> append("Game Mode ($foregroundPackage)")
                wantHtsr && TouchPrefs.isHtsrGlobalEnabled(context) -> append("HTSR active (global)")
                wantHtsr -> append("HTSR active ($foregroundPackage)")
                else -> append("Standard")
            }
        }
    }

    @JvmStatic
    fun updateOrientation(context: Context) {
        if (TouchControlService.manualOverride) return
        if (!lastGameModeActive && !lastHtsrActive) return
        TouchFeatureManager.setPanelOrientation(currentRotation(context))
    }

    @JvmStatic
    fun resetHardwareState() {
        lastHtsrActive = false
        lastGameModeActive = false
        lastActivePackage = null
        if (TouchSamplingUtils.isSupported()) {
            TouchSamplingUtils.writeState(false)
        }
        TouchFeatureManager.resetModes()
        lastStatusSummary = "Reset"
    }

    fun isHtsrCurrentlyActive(): Boolean = lastHtsrActive

    fun isGameModeCurrentlyActive(): Boolean = lastGameModeActive

    fun activePackage(): String? = lastActivePackage

    private fun currentRotation(context: Context): Int {
        val displayManager = context.getSystemService(DisplayManager::class.java)
        return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    }
}
