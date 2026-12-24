/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.pocket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DoNotDisturbOnTotalSilence
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.lineageos.settings.R
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.theme.TouchControlTheme
import org.lineageos.settings.utils.TileUtils

class PocketModeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var amoledBlack by remember { mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this)) }
            TouchControlTheme(amoledBlack = amoledBlack) {
                PocketModeScreen(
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
private fun PocketModeScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val available = remember { PocketModePrefs.hasProximitySensor(context) }
    val sensorName = remember { PocketModePrefs.getProximitySensorName(context) }

    var enabled by remember { mutableStateOf(PocketModePrefs.isEnabled(context)) }
    var debounceEnabled by remember { mutableStateOf(PocketModePrefs.isDebounceEnabled(context)) }
    var debounceMs by remember { mutableIntStateOf(PocketModePrefs.getDebounceMs(context)) }
    var callGuard by remember { mutableStateOf(PocketModePrefs.isCallGuardEnabled(context)) }
    var alarmGuard by remember { mutableStateOf(PocketModePrefs.isAlarmGuardEnabled(context)) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pocket_mode_title)) },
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
                            tint = if (amoledBlack) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TouchStatusPill(
                label = when {
                    !available -> stringResource(R.string.pocket_mode_unavailable_short)
                    enabled -> stringResource(R.string.pocket_mode_status_active)
                    else -> stringResource(R.string.tile_off)
                },
                active = available && enabled,
            )

            TouchSectionCard(
                title = stringResource(R.string.pocket_mode_title),
                subtitle = stringResource(R.string.pocket_mode_summary),
                icon = Icons.Rounded.DoNotDisturbOnTotalSilence,
            ) {
                TouchSwitchRow(
                    title = stringResource(R.string.pocket_mode_enable_title),
                    summary = if (available) {
                        stringResource(R.string.pocket_mode_enable_summary)
                    } else {
                        stringResource(R.string.pocket_mode_unavailable)
                    },
                    checked = enabled,
                    enabled = available,
                    onCheckedChange = {
                        enabled = it
                        PocketModePrefs.setEnabled(context, it)
                    },
                )
            }

            TouchSectionCard(
                title = stringResource(R.string.pocket_mode_sensor_title),
                subtitle = stringResource(R.string.pocket_mode_sensor_summary),
                icon = Icons.Rounded.Sensors,
            ) {
                TouchSwitchRow(
                    title = stringResource(R.string.pocket_mode_debounce_title),
                    summary = stringResource(R.string.pocket_mode_debounce_summary),
                    checked = debounceEnabled,
                    enabled = available && enabled,
                    onCheckedChange = {
                        debounceEnabled = it
                        PocketModePrefs.setDebounceEnabled(context, it)
                    },
                )
                if (debounceEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.pocket_mode_debounce_delay),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "${debounceMs} ms",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = debounceMs.toFloat(),
                            onValueChange = {
                                val snapped = ((it / 50f).roundToInt() * 50)
                                    .coerceIn(PocketModePrefs.MIN_DEBOUNCE_MS, PocketModePrefs.MAX_DEBOUNCE_MS)
                                debounceMs = snapped
                            },
                            onValueChangeFinished = {
                                PocketModePrefs.setDebounceMs(context, debounceMs)
                            },
                            valueRange = PocketModePrefs.MIN_DEBOUNCE_MS.toFloat()..PocketModePrefs.MAX_DEBOUNCE_MS.toFloat(),
                            enabled = available && enabled,
                        )
                    }
                }
            }

            TouchSectionCard(
                title = stringResource(R.string.pocket_mode_guards_title),
                subtitle = stringResource(R.string.pocket_mode_guards_summary),
                icon = Icons.Rounded.Shield,
            ) {
                TouchSwitchRow(
                    title = stringResource(R.string.pocket_mode_call_guard_title),
                    summary = stringResource(R.string.pocket_mode_call_guard_summary),
                    checked = callGuard,
                    enabled = available && enabled,
                    onCheckedChange = {
                        callGuard = it
                        PocketModePrefs.setCallGuardEnabled(context, it)
                    },
                )
                TouchSwitchRow(
                    title = stringResource(R.string.pocket_mode_alarm_guard_title),
                    summary = stringResource(R.string.pocket_mode_alarm_guard_summary),
                    checked = alarmGuard,
                    enabled = available && enabled,
                    onCheckedChange = {
                        alarmGuard = it
                        PocketModePrefs.setAlarmGuardEnabled(context, it)
                    },
                )
            }

            OutlinedButton(
                onClick = {
                    TileUtils.requestAddTileService(
                        context,
                        PocketModeTileService::class.java,
                        R.string.pocket_mode_title,
                        R.drawable.ic_pocket_mode,
                    )
                },
                enabled = available,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.tile_add))
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = buildString {
                            append(stringResource(R.string.pocket_mode_info))
                            if (!sensorName.isNullOrBlank()) {
                                append("\n\nSensor: $sensorName")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}
