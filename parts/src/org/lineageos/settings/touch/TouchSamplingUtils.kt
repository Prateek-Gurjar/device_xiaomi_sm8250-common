/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.content.Context
import org.lineageos.settings.utils.FileUtils
import java.io.File

/**
 * Helper for the Xiaomi touch driver HTSR sysfs node:
 *   /sys/devices/virtual/touch/touch_dev/bump_sample_rate
 *
 * NOTE (kernel_sm8250 drivers/input/touchscreen/xiaomi/xiaomi_touch.c):
 *   - Writing "1" sets bump_sample_rate=true and pushes Game/Active/Tolerance/UP_THRESHOLD/EdgeFilter.
 *   - Writing "0" sets bump_sample_rate=false and calls resetMode(0), resetting ALL tuning modes.
 *
 * Always prefer routing state transitions through [TouchControlCoordinator] so HTSR
 * and per-app TouchFeature profiles stay properly ordered and never clobber each other.
 */
object TouchSamplingUtils {

    const val HTSR_FILE = "/sys/devices/virtual/touch/touch_dev/bump_sample_rate"

    @JvmStatic
    fun isSupported(): Boolean = FileUtils.fileExists(HTSR_FILE)

    @JvmStatic
    fun isWritable(): Boolean {
        val file = File(HTSR_FILE)
        return file.exists() && file.canWrite()
    }

    @JvmStatic
    fun readHardwareState(): Boolean =
        FileUtils.readOneLine(HTSR_FILE)?.trim() == "1"

    @JvmStatic
    fun readHardwareRaw(): String =
        FileUtils.readOneLine(HTSR_FILE)?.trim() ?: "unavailable"

    @JvmStatic
    fun writeState(enabled: Boolean): Boolean {
        if (!isSupported()) return false
        return FileUtils.writeLine(HTSR_FILE, if (enabled) "1" else "0")
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean = TouchPrefs.isHtsrGlobalEnabled(context)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        TouchPrefs.setHtsrGlobalEnabled(context, enabled)
    }

    @JvmStatic
    fun isAutoEnabled(context: Context): Boolean = TouchPrefs.isHtsrAutoEnabled(context)

    @JvmStatic
    fun setAutoEnabled(context: Context, enabled: Boolean) {
        TouchPrefs.setHtsrAutoEnabled(context, enabled)
    }

    @JvmStatic
    fun getAutoApps(context: Context): Set<String> = TouchPrefs.getHtsrAutoApps(context)

    @JvmStatic
    fun setAppEnabled(context: Context, packageName: String, enabled: Boolean) {
        TouchPrefs.setHtsrAppEnabled(context, packageName, enabled)
    }
}
