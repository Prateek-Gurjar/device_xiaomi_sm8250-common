/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hbm

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import org.lineageos.settings.R
import org.lineageos.settings.display.DcDimmingTileService
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSliderRow
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.theme.TouchControlTheme
import org.lineageos.settings.utils.FileUtils
import org.lineageos.settings.utils.TileUtils

class HBMActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var amoledBlack by remember { mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this)) }
            TouchControlTheme(amoledBlack = amoledBlack) {
                HBMScreen(
                    amoledBlack = amoledBlack,
                    onToggleAmoled = {
                        amoledBlack = it
                        TouchPrefs.setAmoledBlackEnabled(this, it)
                    },
                    onBack = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HBMScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val supported = remember { HBMModeSwitch.getHBM() != null }

    var hbmEnabled by remember { mutableStateOf(prefs.getBoolean(HBMModeSwitch.HBM_KEY, false)) }
    var autoHbm by remember { mutableStateOf(prefs.getBoolean(HBMFragment.KEY_AUTO_HBM_SWITCH, false)) }
    var dcDimming by remember { mutableStateOf(prefs.getBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false)) }
    var luxThreshold by remember {
        mutableIntStateOf(
            prefs.getString(HBMFragment.KEY_AUTO_HBM_THRESHOLD, "7000")?.toIntOrNull()?.coerceIn(2000, 30000) ?: 7000,
        )
    }
    var disableDelaySec by remember {
        mutableIntStateOf(
            prefs.getString(HBMFragment.KEY_HBM_DISABLE_TIME, "2")?.toIntOrNull()?.coerceIn(1, 30) ?: 2,
        )
    }
    var currentLux by remember { mutableFloatStateOf(AutoHBMService.getLastLux()) }

    LaunchedEffect(Unit) {
        val ticker = object : Runnable {
            override fun run() {
                currentLux = AutoHBMService.getLastLux()
                dcDimming = prefs.getBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false)
                hbmEnabled = prefs.getBoolean(HBMModeSwitch.HBM_KEY, false)
                handler.postDelayed(this, 1000L)
            }
        }
        handler.post(ticker)
    }

    DisposableEffect(Unit) {
        onDispose { handler.removeCallbacksAndMessages(null) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hbm_fragment_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleAmoled(!amoledBlack) }) {
                        Icon(
                            Icons.Rounded.Contrast,
                            contentDescription = null,
                            tint = if (amoledBlack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TouchStatusPill(label = if (hbmEnabled) "HBM Active" else "HBM Off", active = hbmEnabled)
                    if (currentLux >= 0f) {
                        TouchStatusPill(label = "${currentLux.toInt()} lux", active = false)
                    }
                }
            }

            if (dcDimming) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Text(
                                text = "Disable DC Dimming first to use High Brightness Mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            item {
                TouchSectionCard(
                    title = stringResource(R.string.hbm_mode_title),
                    subtitle = stringResource(R.string.hbm_mode_summary),
                    icon = Icons.Rounded.BrightnessHigh,
                ) {
                    TouchSwitchRow(
                        title = stringResource(R.string.hbm_mode_title),
                        summary = stringResource(R.string.hbm_mode_warning),
                        checked = hbmEnabled,
                        enabled = supported && !dcDimming,
                        onCheckedChange = { enable ->
                            if (HBMModeSwitch.setHbmEnabled(context, enable)) {
                                hbmEnabled = enable
                            }
                        },
                    )
                }
            }

            item {
                TouchSectionCard(
                    title = stringResource(R.string.auto_hbm_title),
                    subtitle = stringResource(R.string.auto_hbm_summary),
                    icon = Icons.Rounded.LightMode,
                ) {
                    TouchSwitchRow(
                        title = stringResource(R.string.auto_hbm_title),
                        summary = "Automatically engage HBM above threshold with 15% hysteresis",
                        checked = autoHbm,
                        enabled = supported,
                        onCheckedChange = { enable ->
                            autoHbm = enable
                            prefs.edit().putBoolean(HBMFragment.KEY_AUTO_HBM_SWITCH, enable).apply()
                            FileUtils.enableService(context)
                        },
                    )
                    if (autoHbm) {
                        TouchSliderRow(
                            title = "Lux threshold",
                            summary = "Enable HBM at $luxThreshold lux (off below ${(luxThreshold * 0.85f).toInt()} lux)",
                            value = luxThreshold,
                            min = 2000,
                            max = 30000,
                            defaultValue = 7000,
                            onValueChange = {
                                luxThreshold = it
                                prefs.edit().putString(HBMFragment.KEY_AUTO_HBM_THRESHOLD, it.toString()).apply()
                            },
                        )
                        TouchSliderRow(
                            title = "Disable delay",
                            summary = "Wait ${disableDelaySec}s in shade before turning HBM off",
                            value = disableDelaySec,
                            min = 1,
                            max = 30,
                            defaultValue = 2,
                            onValueChange = {
                                disableDelaySec = it
                                prefs.edit().putString(HBMFragment.KEY_HBM_DISABLE_TIME, it.toString()).apply()
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                TileUtils.requestAddTileService(
                                    context,
                                    HBMModeTileService::class.java,
                                    R.string.hbm_mode_title,
                                    R.drawable.ic_hbm_tile,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  HBM Tile")
                        }
                        OutlinedButton(
                            onClick = {
                                TileUtils.requestAddTileService(
                                    context,
                                    AutoHbmTileService::class.java,
                                    R.string.auto_hbm_title,
                                    R.drawable.ic_hbm_tile,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Auto Tile")
                        }
                    }
                }
            }
        }
    }
}
