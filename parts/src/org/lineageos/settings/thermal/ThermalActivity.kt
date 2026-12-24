/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.lineageos.settings.thermal.ui.ThermalScreen
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.theme.TouchControlTheme

/**
 * Modern unified Jetpack Compose host for Thermal Profiles, auto-classification,
 * per-app overrides, and decrypted thermal-map.conf inspection.
 */
class ThermalActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThermalUtils.startService(this)

        setContent {
            var amoledBlack by remember {
                mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this))
            }
            TouchControlTheme(amoledBlack = amoledBlack) {
                ThermalScreen(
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
