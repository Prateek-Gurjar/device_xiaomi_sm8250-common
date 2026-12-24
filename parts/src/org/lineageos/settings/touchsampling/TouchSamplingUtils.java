/*
 * Copyright (C) 2015 The CyanogenMod Project
 *               2017-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touchsampling;

import android.content.Context;

import org.lineageos.settings.touch.TouchControlCoordinator;

public final class TouchSamplingUtils {

    public static final String HTSR_FILE = org.lineageos.settings.touch.TouchSamplingUtils.HTSR_FILE;

    private TouchSamplingUtils() {}

    public static void restoreSamplingValue(Context context) {
        TouchControlCoordinator.syncService(context);
    }
}
