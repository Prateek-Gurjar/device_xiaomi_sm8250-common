/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.settings.R
import org.lineageos.settings.touch.TouchControlCoordinator
import org.lineageos.settings.touch.TouchFeatureManager
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.TouchProfile
import org.lineageos.settings.touch.TouchSamplingUtils
import org.lineageos.settings.touch.ui.components.AppIconView
import org.lineageos.settings.touch.ui.components.PresetSelectCard
import org.lineageos.settings.touch.ui.components.SegmentedTabBar
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSliderRow
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow

private data class TuningModeMeta(
    val mode: Int,
    val titleRes: Int,
    val summaryRes: Int,
    val range: TouchFeatureManager.ModeRange,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TouchAppConfigScreen(
    packageName: String,
    initialAppName: String? = null,
    isCustomRemovable: Boolean = false,
    onBack: () -> Unit,
    onRemoved: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pm = context.packageManager

    var appLabel by remember(packageName) { mutableStateOf(initialAppName ?: packageName) }
    var appIcon by remember(packageName) { mutableStateOf<Drawable?>(null) }
    var profile by remember(packageName) { mutableStateOf(TouchPrefs.getProfile(context, packageName)) }
    var htsrSupported by remember { mutableStateOf(TouchSamplingUtils.isSupported()) }
    var halAvailable by remember { mutableStateOf(TouchFeatureManager.isAvailable()) }
    var tuningModes by remember { mutableStateOf<List<TuningModeMeta>>(emptyList()) }
    var expertRange by remember { mutableStateOf(TouchFeatureManager.ModeRange(1, 3, 1)) }
    var expertSupported by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(packageName) {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val loadedLabel = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(initialAppName ?: packageName)
            val loadedIcon = runCatching {
                pm.getApplicationIcon(packageName)
            }.getOrNull()

            val htsrOk = TouchSamplingUtils.isSupported()
            val halOk = TouchFeatureManager.isAvailable()
            val supported = if (halOk) TouchFeatureManager.getSupportedTuningModes() else emptyList()
            val metas = supported.mapNotNull { mode ->
                val range = TouchFeatureManager.getModeRange(mode) ?: return@mapNotNull null
                val (titleRes, summaryRes) = when (mode) {
                    TouchFeatureManager.MODE_UP_THRESHOLD ->
                        R.string.touch_up_threshold_title to R.string.touch_up_threshold_summary
                    TouchFeatureManager.MODE_TOLERANCE ->
                        R.string.touch_tolerance_title to R.string.touch_tolerance_summary
                    TouchFeatureManager.MODE_AIM_SENSITIVITY ->
                        R.string.touch_aim_sensitivity_title to R.string.touch_aim_sensitivity_summary
                    TouchFeatureManager.MODE_TAP_STABILITY ->
                        R.string.touch_tap_stability_title to R.string.touch_tap_stability_summary
                    TouchFeatureManager.MODE_EDGE_FILTER ->
                        R.string.touch_edge_filter_title to R.string.touch_edge_filter_summary
                    else -> return@mapNotNull null
                }
                TuningModeMeta(mode, titleRes, summaryRes, range)
            }
            val expRange = TouchFeatureManager.getModeRange(TouchFeatureManager.MODE_EXPERT_MODE)
            val expOk = halOk && expRange != null && expRange.max > expRange.min

            mainHandler.post {
                appLabel = loadedLabel
                appIcon = loadedIcon
                htsrSupported = htsrOk
                halAvailable = halOk
                tuningModes = metas
                if (expRange != null) expertRange = expRange
                expertSupported = expOk
            }
        }.start()
    }

    fun updateProfile(updated: TouchProfile) {
        profile = updated
        TouchPrefs.setProfile(context, packageName, updated)
        TouchControlCoordinator.syncService(context)
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.touch_reset_title)) },
            text = { Text(stringResource(R.string.touch_reset_message, appLabel)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        TouchPrefs.resetProfile(context, packageName)
                        profile = TouchPrefs.defaultProfile()
                        TouchControlCoordinator.syncService(context)
                    }
                ) {
                    Text(stringResource(R.string.touch_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text(stringResource(R.string.touch_remove_app_title)) },
            text = { Text(stringResource(R.string.touch_remove_app_message, appLabel)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveDialog = false
                        TouchPrefs.removeCustomPackage(context, packageName)
                        TouchControlCoordinator.syncService(context)
                        onRemoved?.invoke() ?: onBack()
                    }
                ) {
                    Text(stringResource(R.string.touch_remove_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.touch_app_config_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.touch_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showResetDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.touch_reset_title),
                        )
                    }
                    if (isCustomRemovable) {
                        IconButton(onClick = { showRemoveDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.touch_remove_app_title),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // App Hero Card
            item {
                TouchSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        AppIconView(drawable = appIcon, contentDescription = appLabel, size = 54.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appLabel,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TouchStatusPill(
                                label = if (profile.enabled) {
                                    if (profile.expertMode && expertSupported) {
                                        "Active • Expert ${profile.expertPreset}"
                                    } else {
                                        "Active • Manual"
                                    }
                                } else {
                                    "Profile Off"
                                },
                                active = profile.enabled,
                            )
                        }
                    }
                }
            }

            // Master Toggles Card
            item {
                TouchSectionCard(
                    title = stringResource(R.string.touch_profile_controls_title),
                    subtitle = stringResource(R.string.touch_profile_controls_summary),
                    icon = Icons.Rounded.SportsEsports,
                ) {
                    TouchSwitchRow(
                        title = stringResource(R.string.touch_app_enable_game_mode),
                        summary = stringResource(R.string.touch_app_enable_game_mode_summary),
                        checked = profile.enabled,
                        enabled = halAvailable || htsrSupported,
                        onCheckedChange = { enabled ->
                            updateProfile(profile.copy(enabled = enabled))
                        },
                    )
                    if (htsrSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        TouchSwitchRow(
                            title = stringResource(R.string.touch_app_boost_htsr),
                            summary = stringResource(R.string.touch_app_boost_htsr_summary),
                            checked = profile.boostHtsr,
                            enabled = profile.enabled,
                            icon = Icons.Rounded.Bolt,
                            onCheckedChange = { boost ->
                                updateProfile(profile.copy(boostHtsr = boost))
                            },
                        )
                    }
                }
            }

            // Tuning Section
            if (halAvailable) {
                item {
                    TouchSectionCard(
                        title = stringResource(R.string.touch_tuning_title),
                        subtitle = stringResource(R.string.touch_tuning_summary),
                        icon = Icons.Rounded.Tune,
                    ) {
                        if (expertSupported) {
                            SegmentedTabBar(
                                tabs = listOf(
                                    stringResource(R.string.touch_mode_manual),
                                    stringResource(R.string.touch_mode_expert),
                                ),
                                selectedIndex = if (profile.expertMode) 1 else 0,
                                onSelect = { idx ->
                                    if (profile.enabled) {
                                        updateProfile(profile.copy(expertMode = idx == 1))
                                    }
                                },
                            )
                        }

                        AnimatedContent(
                            targetState = profile.expertMode && expertSupported,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "tuning_mode_content",
                        ) { isExpert ->
                            if (isExpert) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = stringResource(R.string.touch_expert_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    for (preset in expertRange.min..expertRange.max) {
                                        val (label, desc) = when (preset) {
                                            1 -> stringResource(R.string.touch_expert_preset_1) to stringResource(R.string.touch_expert_preset_1_desc)
                                            2 -> stringResource(R.string.touch_expert_preset_2) to stringResource(R.string.touch_expert_preset_2_desc)
                                            3 -> stringResource(R.string.touch_expert_preset_3) to stringResource(R.string.touch_expert_preset_3_desc)
                                            else -> "Preset $preset" to "Built-in firmware preset #$preset"
                                        }
                                        PresetSelectCard(
                                            title = label,
                                            subtitle = desc,
                                            selected = profile.expertPreset == preset,
                                            enabled = profile.enabled,
                                            onClick = {
                                                updateProfile(profile.copy(expertPreset = preset))
                                            },
                                        )
                                    }
                                    // Edge filter remains independently configurable even in expert mode
                                    val edgeMeta = tuningModes.firstOrNull {
                                        it.mode == TouchFeatureManager.MODE_EDGE_FILTER
                                    }
                                    if (edgeMeta != null) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                        Spacer(modifier = Modifier.height(4.dp))
                                        TouchSliderRow(
                                            title = stringResource(edgeMeta.titleRes),
                                            summary = stringResource(edgeMeta.summaryRes),
                                            value = profile.edgeFilter,
                                            min = edgeMeta.range.min,
                                            max = edgeMeta.range.max,
                                            defaultValue = edgeMeta.range.def,
                                            enabled = profile.enabled,
                                            onValueChange = { v ->
                                                updateProfile(profile.copy(edgeFilter = v))
                                            },
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (tuningModes.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.touch_tuning_unavailable),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        tuningModes.forEachIndexed { index, meta ->
                                            if (index > 0) {
                                                HorizontalDivider(
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                                )
                                            }
                                            val currentVal = when (meta.mode) {
                                                TouchFeatureManager.MODE_UP_THRESHOLD -> profile.upThreshold
                                                TouchFeatureManager.MODE_TOLERANCE -> profile.tolerance
                                                TouchFeatureManager.MODE_AIM_SENSITIVITY -> profile.aimSensitivity
                                                TouchFeatureManager.MODE_TAP_STABILITY -> profile.tapStability
                                                TouchFeatureManager.MODE_EDGE_FILTER -> profile.edgeFilter
                                                else -> meta.range.def
                                            }
                                            TouchSliderRow(
                                                title = stringResource(meta.titleRes),
                                                summary = stringResource(meta.summaryRes),
                                                value = currentVal,
                                                min = meta.range.min,
                                                max = meta.range.max,
                                                defaultValue = meta.range.def,
                                                enabled = profile.enabled,
                                                onValueChange = { v ->
                                                    val updated = when (meta.mode) {
                                                        TouchFeatureManager.MODE_UP_THRESHOLD -> profile.copy(upThreshold = v)
                                                        TouchFeatureManager.MODE_TOLERANCE -> profile.copy(tolerance = v)
                                                        TouchFeatureManager.MODE_AIM_SENSITIVITY -> profile.copy(aimSensitivity = v)
                                                        TouchFeatureManager.MODE_TAP_STABILITY -> profile.copy(tapStability = v)
                                                        TouchFeatureManager.MODE_EDGE_FILTER -> profile.copy(edgeFilter = v)
                                                        else -> profile
                                                    }
                                                    updateProfile(updated)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.touch_hal_unavailable_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
