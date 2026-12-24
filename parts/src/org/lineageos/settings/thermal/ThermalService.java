/*
 * Copyright (C) 2020-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal;

import android.app.ActivityTaskManager;
import android.app.ActivityTaskManager.RootTaskInfo;
import android.app.IActivityTaskManager;
import android.app.Service;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.RemoteException;

import androidx.preference.PreferenceManager;

public class ThermalService extends Service {

    private boolean mScreenOn = true;
    private String mCurrentApp = "";
    private ThermalUtils mThermalUtils;
    private SharedPreferences mPrefs;
    private IActivityTaskManager mActivityTaskManager;

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
            (sharedPreferences, key) -> {
                if (ThermalUtils.KEY_GLOBAL_PROFILE.equals(key)
                        || ThermalUtils.KEY_AUTO_PROFILES.equals(key)
                        || ThermalUtils.KEY_PER_APP_ENABLED.equals(key)
                        || ThermalUtils.KEY_COOL_SCREEN_OFF.equals(key)
                        || (key != null && key.startsWith("thermal_app_state_"))) {
                    applyCurrent();
                }
            };

    private final BroadcastReceiver mIntentReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            switch (intent.getAction()) {
                case Intent.ACTION_SCREEN_OFF:
                    mScreenOn = false;
                    applyCurrent();
                    break;
                case Intent.ACTION_SCREEN_ON:
                case Intent.ACTION_USER_PRESENT:
                    mScreenOn = true;
                    updateForegroundApp();
                    applyCurrent();
                    break;
            }
        }
    };

    private final TaskStackListener mTaskListener = new TaskStackListener() {
        @Override
        public void onTaskStackChanged() {
            updateForegroundApp();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mThermalUtils = new ThermalUtils(this);
        mPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        mPrefs.registerOnSharedPreferenceChangeListener(mPrefListener);
        try {
            mActivityTaskManager = ActivityTaskManager.getService();
            mActivityTaskManager.registerTaskStackListener(mTaskListener);
        } catch (RemoteException ignored) {
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(mIntentReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        updateForegroundApp();
        applyCurrent();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        applyCurrent();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mPrefs != null) {
            mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        }
        try {
            unregisterReceiver(mIntentReceiver);
        } catch (Exception ignored) {
        }
        try {
            if (mActivityTaskManager != null) {
                mActivityTaskManager.unregisterTaskStackListener(mTaskListener);
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void updateForegroundApp() {
        try {
            if (mActivityTaskManager == null) return;
            final RootTaskInfo info = mActivityTaskManager.getFocusedRootTaskInfo();
            if (info == null || info.topActivity == null) return;
            String foregroundApp = info.topActivity.getPackageName();
            if (foregroundApp != null && !foregroundApp.equals(mCurrentApp)
                    && !"com.android.systemui".equals(foregroundApp)) {
                mCurrentApp = foregroundApp;
                applyCurrent();
            }
        } catch (Exception ignored) {
        }
    }

    private void applyCurrent() {
        if (mThermalUtils == null) return;
        if (mScreenOn) {
            mThermalUtils.setThermalProfile(mCurrentApp);
        } else {
            mThermalUtils.setDefaultThermalProfile();
        }
    }
}
