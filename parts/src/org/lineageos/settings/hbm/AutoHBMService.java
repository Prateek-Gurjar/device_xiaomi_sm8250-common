/*
 * SPDX-FileCopyrightText: 2016 The OmniROM Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hbm;

import android.app.KeyguardManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.display.DcDimmingTileService;
import org.lineageos.settings.utils.FileUtils;

public class AutoHBMService extends Service {
    private static final String TAG = "AutoHBMService";
    private static final String HBM = "/sys/class/drm/card0/card0-DSI-1/disp_param";
    private static final String BACKLIGHT = "/sys/class/backlight/panel0-backlight/brightness";
    private static final String SAVED_BRIGHTNESS = "hbm_saved_brightness";
    private static final String HBM_KEY = "hbm";
    private static final float HYSTERESIS_RATIO = 0.85f;

    private static volatile boolean sAutoHBMActive = false;
    private static volatile float sLastLux = -1f;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private SensorManager mSensorManager;
    private Sensor mLightSensor;
    private SharedPreferences mSharedPrefs;
    private boolean mListenerRegistered = false;
    private boolean mDisablePending = false;

    private final Runnable mDisableRunnable = () -> {
        mDisablePending = false;
        if (sAutoHBMActive) {
            sAutoHBMActive = false;
            enableHBM(false);
        }
    };

    public static float getLastLux() {
        return sLastLux;
    }

    public static boolean isAutoHbmActive() {
        return sAutoHBMActive;
    }

    public void activateLightSensorRead() {
        if (mListenerRegistered) return;
        if (mSensorManager == null) {
            mSensorManager = (SensorManager) getApplicationContext()
                    .getSystemService(Context.SENSOR_SERVICE);
        }
        if (mSensorManager == null) return;
        mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (mLightSensor == null) {
            Log.w(TAG, "No light sensor available");
            return;
        }
        mListenerRegistered = mSensorManager.registerListener(
                mSensorEventListener, mLightSensor, SensorManager.SENSOR_DELAY_NORMAL);
    }

    public void deactivateLightSensorRead() {
        mHandler.removeCallbacks(mDisableRunnable);
        mDisablePending = false;
        if (mListenerRegistered && mSensorManager != null) {
            mSensorManager.unregisterListener(mSensorEventListener);
            mListenerRegistered = false;
        }
        if (sAutoHBMActive) {
            sAutoHBMActive = false;
            enableHBM(false);
        }
    }

    private void enableHBM(boolean enable) {
        if (!FileUtils.isFileWritable(HBM)) return;
        if (enable) {
            int current = Settings.System.getInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, 255);
            if (!mSharedPrefs.contains(SAVED_BRIGHTNESS)) {
                mSharedPrefs.edit().putInt(SAVED_BRIGHTNESS, current).apply();
            }
            FileUtils.writeLine(HBM, "0x10000");
            if (FileUtils.isFileWritable(BACKLIGHT)) {
                FileUtils.writeLine(BACKLIGHT, "2047");
            }
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 255);
            mSharedPrefs.edit().putBoolean(HBM_KEY, true).apply();
        } else {
            FileUtils.writeLine(HBM, "0xF0000");
            int saved = mSharedPrefs.getInt(SAVED_BRIGHTNESS, -1);
            if (saved >= 0) {
                Settings.System.putInt(getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, saved);
                if (FileUtils.isFileWritable(BACKLIGHT)) {
                    FileUtils.writeLine(BACKLIGHT, String.valueOf(saved * 2047 / 255));
                }
                mSharedPrefs.edit().remove(SAVED_BRIGHTNESS).apply();
            }
            mSharedPrefs.edit().putBoolean(HBM_KEY, false).apply();
        }
    }

    private float parseFloatPref(String key, float fallback) {
        try {
            return Float.parseFloat(mSharedPrefs.getString(key, String.valueOf(fallback)));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private long parseLongPref(String key, long fallback) {
        try {
            return Math.max(0L, Long.parseLong(mSharedPrefs.getString(key, String.valueOf(fallback))));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private final SensorEventListener mSensorEventListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) return;
            float lux = event.values[0];
            sLastLux = lux;

            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            boolean keyguardShowing = km != null && km.isKeyguardLocked();
            boolean dcDimmingEnabled = mSharedPrefs.getBoolean(
                    DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false);
            float luxThreshold = Math.max(1000f, parseFloatPref(HBMFragment.KEY_AUTO_HBM_THRESHOLD, 7000f));
            float offThreshold = luxThreshold * HYSTERESIS_RATIO;
            long delaySec = parseLongPref(HBMFragment.KEY_HBM_DISABLE_TIME, 2L);

            if (lux >= luxThreshold && !keyguardShowing && !dcDimmingEnabled) {
                if (mDisablePending) {
                    mHandler.removeCallbacks(mDisableRunnable);
                    mDisablePending = false;
                }
                if (!sAutoHBMActive) {
                    sAutoHBMActive = true;
                    enableHBM(true);
                }
            } else if ((lux < offThreshold || dcDimmingEnabled || keyguardShowing) && sAutoHBMActive) {
                if (dcDimmingEnabled || keyguardShowing) {
                    mHandler.removeCallbacks(mDisableRunnable);
                    mDisablePending = false;
                    sAutoHBMActive = false;
                    enableHBM(false);
                } else if (!mDisablePending) {
                    mDisablePending = true;
                    mHandler.postDelayed(mDisableRunnable, delaySec * 1000L);
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // no-op
        }
    };

    private final BroadcastReceiver mScreenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                activateLightSensorRead();
            } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                deactivateLightSensorRead();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mSharedPrefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(mScreenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isInteractive()) {
            activateLightSensorRead();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!HBMFragment.isAUTOHBMEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(mScreenStateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        deactivateLightSensorRead();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
