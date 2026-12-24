/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.app.ActivityTaskManager
import android.app.Service
import android.app.TaskStackListener
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log

/**
 * Unified event-driven background service managing HTSR and per-app TouchFeature
 * profiles via TaskStackListener (zero polling overhead).
 */
class TouchControlService : Service() {

    private lateinit var prefs: SharedPreferences
    private lateinit var workerThread: HandlerThread
    private lateinit var workerHandler: Handler

    private var taskListenerRegistered = false
    private var receiverRegistered = false

    private var gyroThread: HandlerThread? = null
    private var gyroHandler: Handler? = null
    private var gyroBoosted = false

    private val gyroListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {}
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    @Volatile
    private var screenOn = true

    @Volatile
    private var currentApp: String? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        scheduleRefresh(force = true)
    }

    private val taskListener = object : TaskStackListener() {
        override fun onTaskStackChanged() {
            val topPkg = runCatching {
                ActivityTaskManager.getService().focusedRootTaskInfo?.topActivity?.packageName
            }.getOrNull()
            if (topPkg != null && topPkg != currentApp) {
                currentApp = topPkg
                currentForegroundPackage = topPkg
                scheduleRefresh(force = false)
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    setGyroBoost(false)
                    scheduleRefresh(force = true)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    screenOn = true
                    taskListener.onTaskStackChanged()
                    scheduleRefresh(force = true)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread(TAG).apply { start() }
        workerHandler = Handler(workerThread.looper)
        prefs = TouchPrefs.getSharedPreferences(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        Log.i(TAG, "TouchControlService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!TouchControlCoordinator.shouldRunService(this)) {
            TouchControlCoordinator.applyState(this, null, screenOn = true)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!taskListenerRegistered) {
            taskListenerRegistered = runCatching {
                ActivityTaskManager.getService().registerTaskStackListener(taskListener)
            }.onFailure { e ->
                Log.w(TAG, "Failed to register TaskStackListener", e)
            }.isSuccess
        }

        if (!receiverRegistered) {
            receiverRegistered = runCatching {
                registerReceiver(
                    screenReceiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_SCREEN_ON)
                        addAction(Intent.ACTION_USER_PRESENT)
                    },
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }.isSuccess
        }

        workerHandler.post {
            val topPkg = runCatching {
                ActivityTaskManager.getService().focusedRootTaskInfo?.topActivity?.packageName
            }.getOrNull()
            if (topPkg != null) {
                currentApp = topPkg
                currentForegroundPackage = topPkg
            }
            refreshInternal()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!manualOverride && screenOn) {
            workerHandler.post {
                TouchControlCoordinator.updateOrientation(this)
            }
        }
    }

    override fun onDestroy() {
        setGyroBoost(false)
        if (::prefs.isInitialized) {
            prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        if (taskListenerRegistered) {
            runCatching { ActivityTaskManager.getService().unregisterTaskStackListener(taskListener) }
            taskListenerRegistered = false
        }
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
        }
        Log.i(TAG, "TouchControlService destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun scheduleRefresh(force: Boolean) {
        if (!::workerHandler.isInitialized) return
        if (force) {
            workerHandler.removeCallbacks(refreshRunnable)
        }
        workerHandler.post(refreshRunnable)
    }

    private val refreshRunnable = Runnable { refreshInternal() }

    private fun isGamePackage(pkg: String?): Boolean {
        if (pkg.isNullOrEmpty()) return false
        @Suppress("DEPRECATION")
        return runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            ai.category == ApplicationInfo.CATEGORY_GAME ||
                (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        }.getOrDefault(false)
    }

    @Synchronized
    private fun setGyroBoost(enable: Boolean) {
        if (enable == gyroBoosted) return
        val sm = getSystemService(SensorManager::class.java) ?: return
        if (enable) {
            val thread = gyroThread?.takeIf { it.isAlive }
                ?: HandlerThread("GyroBoostThread").also {
                    it.start()
                    gyroThread = it
                    gyroHandler = Handler(it.looper)
                }
            val handler = gyroHandler ?: Handler(thread.looper).also { gyroHandler = it }
            val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            val gameRv = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            var registered = false
            if (gyro != null) {
                registered = sm.registerListener(gyroListener, gyro, 2500, 0, handler) || registered
            }
            if (gameRv != null) {
                registered = sm.registerListener(gyroListener, gameRv, 5000, 0, handler) || registered
            }
            if (registered) {
                gyroBoosted = true
            } else {
                thread.quitSafely()
                gyroThread = null
                gyroHandler = null
            }
        } else {
            runCatching { sm.unregisterListener(gyroListener) }
            gyroThread?.quitSafely()
            gyroThread = null
            gyroHandler = null
            gyroBoosted = false
        }
    }

    private fun refreshInternal() {
        if (manualOverride) return
        if (!TouchControlCoordinator.shouldRunService(this)) {
            setGyroBoost(false)
            TouchControlCoordinator.applyState(this, null, screenOn = true)
            stopSelf()
            return
        }
        TouchControlCoordinator.applyState(this, currentApp, screenOn = screenOn)
        val wantGyro = screenOn &&
            TouchPrefs.isGameModeAutoEnabled(this) &&
            TouchPrefs.isGyroBoostEnabled(this) &&
            (isGamePackage(currentApp) || TouchControlCoordinator.isGameModeCurrentlyActive())
        setGyroBoost(wantGyro)
    }

    companion object {
        private const val TAG = "TouchControlService"

        @Volatile
        var manualOverride: Boolean = false

        @Volatile
        var currentForegroundPackage: String? = null
            private set
    }
}
