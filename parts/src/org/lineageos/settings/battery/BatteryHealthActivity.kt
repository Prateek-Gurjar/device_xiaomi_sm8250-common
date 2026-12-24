/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.battery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.lineageos.settings.battery.ui.BatteryHealthScreen
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.theme.TouchControlTheme

class BatteryHealthActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var amoledBlack by remember { mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this)) }
            TouchControlTheme(amoledBlack = amoledBlack) {
                BatteryHealthScreen(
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
