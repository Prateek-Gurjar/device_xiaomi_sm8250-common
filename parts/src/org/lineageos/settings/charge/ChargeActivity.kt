/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.lineageos.settings.charge.ui.ChargeScreen
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.theme.TouchControlTheme

/**
 * Modern unified Jetpack Compose host for Charge Speed Limit (Turbo Charging),
 * Bypass Charging with safety gates, and live charging telemetry.
 */
class ChargeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ChargeController.syncService(this)

        setContent {
            var amoledBlack by remember {
                mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this))
            }
            TouchControlTheme(amoledBlack = amoledBlack) {
                ChargeScreen(
                    amoledBlack = amoledBlack,
                    onToggleAmoled = { enabled ->
                        amoledBlack = enabled
                        TouchPrefs.setAmoledBlackEnabled(this, enabled)
                    },
                    onBack = { finish() },
                )
            }
        }
    }
}
