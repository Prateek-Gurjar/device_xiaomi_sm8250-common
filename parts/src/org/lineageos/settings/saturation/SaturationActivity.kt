/*
 * SPDX-FileCopyrightText: 2024-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.saturation

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.settings.R
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSliderRow
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.theme.TouchControlTheme
import org.lineageos.settings.utils.TileUtils

class SaturationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var amoledBlack by remember { mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this)) }
            TouchControlTheme(amoledBlack = amoledBlack) {
                SaturationScreen(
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

private data class SatAppEntry(val pkg: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaturationScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var value by remember { mutableIntStateOf(SaturationController.getSavedValue(context)) }
    var perAppEnabled by remember { mutableStateOf(SaturationController.isPerAppEnabled(context)) }
    var disabledApps by remember { mutableStateOf(SaturationController.getDisabledApps(context)) }

    val apps = remember {
        val pm = context.packageManager
        pm.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { SatAppEntry(it.packageName, it.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.saturation_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            value = SaturationController.DEFAULT_VALUE
                            SaturationController.setSavedValue(context, value)
                        },
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset")
                    }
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
            // Color Spectrum Preview Bar
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFE53935),
                                    Color(0xFFFB8C00),
                                    Color(0xFFFDD835),
                                    Color(0xFF43A047),
                                    Color(0xFF1E88E5),
                                    Color(0xFF8E24AA),
                                ),
                            ),
                        ),
                )
            }

            item {
                TouchSectionCard(
                    title = "Display Saturation",
                    subtitle = "Current: $value%  (100% = stock)",
                    icon = Icons.Rounded.Palette,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SaturationController.PRESETS.forEach { (presetVal, label) ->
                            FilterChip(
                                selected = value == presetVal,
                                onClick = {
                                    value = presetVal
                                    SaturationController.setSavedValue(context, presetVal)
                                },
                                label = { Text("$label $presetVal%") },
                            )
                        }
                    }
                    TouchSliderRow(
                        title = "Saturation level",
                        summary = "Adjust SurfaceFlinger color matrix intensity ($value%)",
                        value = value,
                        min = 50,
                        max = 200,
                        defaultValue = SaturationController.DEFAULT_VALUE,
                        onValueChange = {
                            value = it
                            SaturationController.setSavedValue(context, it)
                        },
                    )
                    OutlinedButton(
                        onClick = {
                            TileUtils.requestAddTileService(
                                context,
                                SaturationTileService::class.java,
                                R.string.saturation_title,
                                R.drawable.ic_saturation_tile,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Add Saturation QS Tile")
                    }
                }
            }

            item {
                TouchSectionCard(
                    title = "Per-app neutral bypass",
                    subtitle = "Restore 100% saturation automatically for selected apps (e.g. Camera)",
                    icon = Icons.Rounded.Apps,
                ) {
                    TouchSwitchRow(
                        title = "Enable per-app bypass",
                        summary = "${disabledApps.size} app(s) excluded",
                        checked = perAppEnabled,
                        onCheckedChange = {
                            perAppEnabled = it
                            SaturationController.setPerAppEnabled(context, it)
                        },
                    )
                }
            }

            if (perAppEnabled) {
                items(apps, key = { it.pkg }) { entry ->
                    val checked = entry.pkg in disabledApps
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.pkg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                SaturationController.setAppDisabled(context, entry.pkg, it)
                                disabledApps = SaturationController.getDisabledApps(context)
                            },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }
}
