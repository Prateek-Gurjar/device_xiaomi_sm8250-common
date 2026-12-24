/*
 * Copyright (C) 2020-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.refreshrate;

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
import android.content.res.Configuration;
import android.os.IBinder;
import android.os.RemoteException;

import org.lineageos.settings.resolution.SmartResolutionUtils;

public class RefreshService extends Service {

    private String mCurrentApp = "";
    private boolean mIsLandscape = false;
    private RefreshUtils mRefreshUtils;
    private SharedPreferences mPrefs;
    private IActivityTaskManager mActivityTaskManager;

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
            (prefs, key) -> {
                if (RefreshUtils.KEY_ENABLED.equals(key)
                        || (key != null && key.startsWith("app_rate_"))) {
                    applyCurrent();
                }
            };

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                mRefreshUtils.restoreSystemRefreshRate();
            } else {
                updateForegroundApp();
                applyCurrent();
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
        mRefreshUtils = new RefreshUtils(this);
        mIsLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        mPrefs = getSharedPreferences(RefreshUtils.PREFS_NAME, MODE_PRIVATE);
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
        registerReceiver(mReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        updateForegroundApp();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        applyCurrent();
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (landscape != mIsLandscape) {
            mIsLandscape = landscape;
            applyCurrent();
        }
    }

    @Override
    public void onDestroy() {
        if (mPrefs != null) mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        try {
            unregisterReceiver(mReceiver);
        } catch (Exception ignored) {
        }
        try {
            if (mActivityTaskManager != null) {
                mActivityTaskManager.unregisterTaskStackListener(mTaskListener);
            }
        } catch (Exception ignored) {
        }
        if (mRefreshUtils != null) {
            mRefreshUtils.restoreSystemRefreshRate();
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
            String pkg = info.topActivity.getPackageName();
            if (pkg != null && !pkg.equals(mCurrentApp) && !"com.android.systemui".equals(pkg)) {
                String prevApp = mCurrentApp;
                mCurrentApp = pkg;
                SmartResolutionUtils.onForegroundAppChanged(this, prevApp, pkg);
                applyCurrent();
            }
        } catch (Exception ignored) {
        }
    }

    private void applyCurrent() {
        if (mRefreshUtils != null) {
            mRefreshUtils.applyForPackage(mCurrentApp, mIsLandscape);
        }
    }
}
