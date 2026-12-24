/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.lineageos.settings.touch.ui.TouchAppConfigScreen
import org.lineageos.settings.touch.ui.TouchControlScreen
import org.lineageos.settings.touch.ui.theme.TouchControlTheme

/**
 * Modern unified Jetpack Compose host for HTSR, TouchFeature Game Mode tuning,
 * and Touch HAL diagnostics.
 *
 * Supported Intent extras:
 *   - [EXTRA_INITIAL_TAB]: 0 = HTSR, 1 = Game Mode, 2 = Tools & Diagnostics
 *   - [EXTRA_PACKAGE_NAME]: directly open per-app tuning for a specific package
 *   - [EXTRA_APP_NAME]: optional display label when opening per-app tuning
 */
class TouchControlActivity : ComponentActivity() {

    private data class AppRoute(
        val packageName: String,
        val label: String?,
        val isCustom: Boolean,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, TAB_HTSR) ?: TAB_HTSR
        val directPkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME)
        val directLabel = intent?.getStringExtra(EXTRA_APP_NAME)
        val isDirectLaunch = !directPkg.isNullOrBlank()

        setContent {
            var amoledBlack by remember {
                mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this))
            }
            var route by remember {
                mutableStateOf(
                    if (isDirectLaunch) {
                        AppRoute(
                            packageName = directPkg!!,
                            label = directLabel,
                            isCustom = TouchPrefs.getCustomPackages(this).contains(directPkg),
                        )
                    } else {
                        null
                    }
                )
            }
            var refreshNonce by remember { mutableIntStateOf(0) }

            TouchControlTheme(amoledBlack = amoledBlack) {
                AnimatedContent(
                    targetState = route,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "touch_control_route",
                ) { activeRoute ->
                    if (activeRoute != null) {
                        TouchAppConfigScreen(
                            packageName = activeRoute.packageName,
                            initialAppName = activeRoute.label,
                            isCustomRemovable = activeRoute.isCustom,
                            onBack = {
                                if (isDirectLaunch) {
                                    finish()
                                } else {
                                    route = null
                                    refreshNonce++
                                }
                            },
                            onRemoved = {
                                if (isDirectLaunch) {
                                    finish()
                                } else {
                                    route = null
                                    refreshNonce++
                                }
                            },
                        )
                    } else {
                        TouchControlScreen(
                            initialTab = initialTab,
                            amoledBlack = amoledBlack,
                            onToggleAmoled = { enabled ->
                                amoledBlack = enabled
                                TouchPrefs.setAmoledBlackEnabled(this@TouchControlActivity, enabled)
                            },
                            onOpenAppConfig = { pkg, label, isCustom ->
                                route = AppRoute(pkg, label, isCustom)
                            },
                            onBack = { finish() },
                            refreshNonce = refreshNonce,
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val TAB_HTSR = 0
        const val TAB_GAME_MODE = 1
        const val TAB_TOOLS = 2

        const val EXTRA_INITIAL_TAB = "initial_tab"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_APP_NAME = "app_name"
    }
}
