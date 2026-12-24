/*
 * Copyright (C) 2015-2016 The CyanogenMod Project
 *               2017-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touchsampling;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import org.lineageos.settings.touch.TouchControlActivity;

/**
 * Compatibility entry point that redirects to the unified Compose [TouchControlActivity].
 */
public class TouchSamplingSettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = new Intent(this, TouchControlActivity.class);
        intent.putExtra(TouchControlActivity.EXTRA_INITIAL_TAB, TouchControlActivity.TAB_HTSR);
        startActivity(intent);
        finish();
    }
}
