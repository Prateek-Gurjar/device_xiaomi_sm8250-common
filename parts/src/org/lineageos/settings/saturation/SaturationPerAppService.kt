/*
 * SPDX-FileCopyrightText: 2025 GuidixX
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.saturation

import android.app.ActivityTaskManager
import android.app.IActivityTaskManager
import android.app.Service
import android.app.TaskStackListener
import android.content.Intent
import android.os.IBinder

/**
 * Automatically resets display saturation to neutral (100%) when an excluded
 * app (e.g., Camera or photo editor) is in the foreground.
 */
class SaturationPerAppService : Service() {

    private var atm: IActivityTaskManager? = null
    private var lastPkg: String = ""

    private val taskListener = object : TaskStackListener() {
        override fun onTaskStackChanged() {
            applyForForeground()
        }
    }

    private fun applyForForeground() {
        val focused = runCatching { atm?.focusedRootTaskInfo }.getOrNull()
        val pkg = focused?.topActivity?.packageName ?: return
        if (pkg == lastPkg) return
        lastPkg = pkg
        if (!SaturationController.isPerAppEnabled(this)) return
        val disabled = SaturationController.getDisabledApps(this)
        if (pkg in disabled) {
            SaturationController.applyValue(SaturationController.DEFAULT_VALUE)
        } else {
            SaturationController.applyValue(SaturationController.getSavedValue(this))
        }
    }

    override fun onCreate() {
        super.onCreate()
        atm = runCatching { ActivityTaskManager.getService() }.getOrNull()
        runCatching { atm?.registerTaskStackListener(taskListener) }
        applyForForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!SaturationController.isPerAppEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        applyForForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { atm?.unregisterTaskStackListener(taskListener) }
        SaturationController.applyValue(SaturationController.getSavedValue(this))
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
