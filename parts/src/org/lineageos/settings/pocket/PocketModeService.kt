/*
 * SPDX-FileCopyrightText: 2021 Trần Mạnh Cường <maytinhdibo>
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.pocket

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import kotlin.math.abs

/**
 * Battery-friendly Pocket Mode service.
 *
 * Registers the proximity sensor only while the screen is on and locked,
 * applies optional NEAR debounce to avoid spurious sleeps from transient
 * virtual-proximity readings, and respects active calls and upcoming alarms.
 */
class PocketModeService : Service() {

    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var powerManager: PowerManager? = null
    private var keyguardManager: KeyguardManager? = null
    private var telephonyManager: TelephonyManager? = null

    private val handler = Handler(Looper.getMainLooper())
    private var isSensorRunning = false
    private var isReceiverRegistered = false

    private var inCall = false
    private var nextAlarmMs = -1L
    private var lastBlockMs = -1L
    private var isFirstChange = false

    private val sleepRunnable = Runnable { attemptSleep() }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    syncCallState()
                    updateNextAlarm()
                    if (isLockedAndInteractive()) {
                        enableSensor()
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    cancelPendingSleep()
                    disableSensor()
                    updateNextAlarm()
                }
                Intent.ACTION_USER_PRESENT -> {
                    cancelPendingSleep()
                    disableSensor()
                    lastBlockMs = -1L
                }
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED,
                Intent.ACTION_TIME_CHANGED -> {
                    updateNextAlarm()
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    inCall = state == TelephonyManager.EXTRA_STATE_RINGING ||
                        state == TelephonyManager.EXTRA_STATE_OFFHOOK
                    if (inCall) {
                        cancelPendingSleep()
                    }
                }
            }
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onSensorChanged(event: SensorEvent?) {
            if (event?.sensor?.type != Sensor.TYPE_PROXIMITY) return
            val values = event.values ?: return
            if (values.isEmpty()) return

            val isNear = values[0] == 0f
            if (isNear) {
                if (!isLockedAndInteractive()) {
                    cancelPendingSleep()
                    disableSensor()
                    return
                }
                if (PocketModePrefs.isDebounceEnabled(this@PocketModeService)) {
                    handler.removeCallbacks(sleepRunnable)
                    val delayMs = PocketModePrefs.getDebounceMs(this@PocketModeService).toLong()
                    handler.postDelayed(sleepRunnable, delayMs)
                } else {
                    attemptSleep()
                }
            } else {
                if (DEBUG) Log.d(TAG, "FAR")
                cancelPendingSleep()
                isFirstChange = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (DEBUG) Log.d(TAG, "Creating PocketModeService")

        sensorManager = getSystemService(SensorManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        telephonyManager = getSystemService(TelephonyManager::class.java)

        proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensorManager == null || proximitySensor == null) {
            Log.w(TAG, "Proximity sensor unavailable; stopping Pocket Mode")
            stopSelf()
            return
        }

        syncCallState()
        updateNextAlarm()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        }
        registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        isReceiverRegistered = true

        // Handle sticky restarts while the display is already awake and locked.
        if (isLockedAndInteractive()) {
            enableSensor()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (proximitySensor == null || !PocketModePrefs.isEnabled(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (isLockedAndInteractive()) {
            enableSensor()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (DEBUG) Log.d(TAG, "Destroying PocketModeService")
        cancelPendingSleep()
        disableSensor()
        if (isReceiverRegistered) {
            unregisterReceiver(stateReceiver)
            isReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isLockedAndInteractive(): Boolean {
        val pm = powerManager ?: return false
        val km = keyguardManager ?: return false
        return pm.isInteractive && km.isKeyguardLocked
    }

    private fun cancelPendingSleep() {
        handler.removeCallbacks(sleepRunnable)
    }

    private fun attemptSleep() {
        if (!PocketModePrefs.isEnabled(this)) {
            stopSelf()
            return
        }
        if (!isLockedAndInteractive()) {
            disableSensor()
            return
        }

        if (PocketModePrefs.isCallGuardEnabled(this)) {
            syncCallState()
            if (inCall) {
                if (DEBUG) Log.d(TAG, "Skipping sleep: call active")
                return
            }
        }

        val now = System.currentTimeMillis()
        if (PocketModePrefs.isAlarmGuardEnabled(this) &&
            nextAlarmMs != -1L && abs(now - nextAlarmMs) <= ALARM_GUARD_WINDOW_MS
        ) {
            if (DEBUG) Log.d(TAG, "Skipping sleep: alarm imminent")
            return
        }

        // Prevent a stuck proximity sensor from locking the user out for >15 s.
        if (isFirstChange && lastBlockMs != -1L && now - lastBlockMs < STUCK_SENSOR_COOLDOWN_MS) {
            if (DEBUG) Log.d(TAG, "Skipping sleep: within cooldown")
            isFirstChange = false
            return
        }

        if (DEBUG) Log.d(TAG, "NEAR confirmed; turning screen off")
        isFirstChange = false
        disableSensor()
        powerManager?.let { pm ->
            pm.goToSleep(SystemClock.uptimeMillis())
            lastBlockMs = now
        }
    }

    private fun updateNextAlarm() {
        val am = getSystemService(AlarmManager::class.java)
        nextAlarmMs = try {
            am?.nextAlarmClock?.triggerTime ?: -1L
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to read next alarm", e)
            -1L
        }
    }

    @Suppress("DEPRECATION")
    private fun syncCallState() {
        val tm = telephonyManager ?: return
        try {
            inCall = tm.callState != TelephonyManager.CALL_STATE_IDLE
        } catch (e: SecurityException) {
            if (DEBUG) Log.w(TAG, "READ_PHONE_STATE unavailable; relying on cached state", e)
        }
    }

    private fun enableSensor() {
        if (isSensorRunning) return
        val sm = sensorManager ?: return
        val sensor = proximitySensor ?: return
        if (DEBUG) Log.d(TAG, "Enable proximity sensor")
        isSensorRunning = sm.registerListener(
            sensorListener,
            sensor,
            SensorManager.SENSOR_DELAY_NORMAL,
        )
        if (!isSensorRunning) {
            Log.w(TAG, "Failed to register proximity sensor listener")
        }
    }

    private fun disableSensor() {
        if (!isSensorRunning) return
        if (DEBUG) Log.d(TAG, "Disable proximity sensor")
        sensorManager?.unregisterListener(sensorListener)
        isFirstChange = true
        isSensorRunning = false
    }

    companion object {
        private const val TAG = "PocketMode"
        private const val DEBUG = false
        private const val ALARM_GUARD_WINDOW_MS = 60_000L
        private const val STUCK_SENSOR_COOLDOWN_MS = 15_000L
    }
}
