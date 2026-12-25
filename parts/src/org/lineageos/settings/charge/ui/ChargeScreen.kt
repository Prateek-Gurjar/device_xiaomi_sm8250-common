/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.lineageos.settings.R
import org.lineageos.settings.charge.ChargeController
import org.lineageos.settings.charge.ChargerReader
import org.lineageos.settings.charge.ChargerSnapshot
import org.lineageos.settings.touch.ui.components.SegmentedTabBar
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSliderRow
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.components.expressiveBounce

private data class SpeedPreset(
    val level: Int,
    val titleRes: Int,
    val summaryRes: Int,
    val badge: String,
    val icon: ImageVector,
    val accent: Color,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChargeScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var selectedTab by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var limitSupported by remember { mutableStateOf(ChargeController.isChargeLimitSupported()) }
    var bypassSupported by remember { mutableStateOf(ChargeController.isBypassSupported()) }
    var boostSupported by remember { mutableStateOf(ChargeController.isChargeBoostSupported()) }
    var boostEnabled by remember { mutableStateOf(ChargeController.isChargeBoostEnabled(context)) }
    var boostForceAuth by remember { mutableStateOf(ChargeController.isBoostForceAuthEnabled(context)) }
    var limitEnabled by remember { mutableStateOf(ChargeController.isLimitEnabled(context)) }
    var limitLevel by remember { mutableIntStateOf(ChargeController.getLimitLevel(context)) }
    var maxLevel by remember { mutableIntStateOf(ChargeController.getMaxLimitLevel()) }

    var bypassWanted by remember { mutableStateOf(ChargeController.isBypassWanted(context)) }
    var bypassAutoLimit by remember { mutableStateOf(ChargeController.isBypassAutoLimitEnabled(context)) }
    var bypassLimitPct by remember { mutableIntStateOf(ChargeController.getBypassLimitPercent(context)) }
    var bypassAutoGames by remember { mutableStateOf(ChargeController.isBypassAutoGamesEnabled(context)) }
    var bypassMaxTemp by remember { mutableIntStateOf(ChargeController.getBypassMaxTempC(context)) }
    var bypassMinLevel by remember { mutableIntStateOf(ChargeController.getBypassMinLevel(context)) }
    var safetyStatus by remember { mutableStateOf(ChargeController.checkBypassSafety(context)) }

    var snapshot by remember { mutableStateOf(ChargerReader.read(context)) }
    var showBypassWarning by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    fun refreshSnapshot() {
        Thread {
            val lSup = ChargeController.isChargeLimitSupported()
            val bSup = ChargeController.isBypassSupported()
            val snap = ChargerReader.read(context)
            val safe = ChargeController.checkBypassSafety(context)
            val max = if (lSup) ChargeController.getMaxLimitLevel() else ChargeController.DEFAULT_MAX_LEVEL
            mainHandler.post {
                limitSupported = lSup
                bypassSupported = bSup
                snapshot = snap
                safetyStatus = safe
                maxLevel = max
                bypassWanted = ChargeController.isBypassWanted(context)
            }
        }.start()
    }

    // Periodic live telemetry refresh while screen is open
    LaunchedEffect(Unit) {
        val ticker = object : Runnable {
            override fun run() {
                refreshSnapshot()
                mainHandler.postDelayed(this, 2000L)
            }
        }
        mainHandler.post(ticker)
    }

    // React immediately to plug/unplug/battery updates
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                refreshSnapshot()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            mainHandler.removeCallbacksAndMessages(null)
        }
    }

    if (showBypassWarning) {
        AlertDialog(
            onDismissRequest = { showBypassWarning = false },
            title = { Text(stringResource(R.string.charge_bypass_title)) },
            text = { Text(stringResource(R.string.charge_bypass_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBypassWarning = false
                        bypassWanted = true
                        ChargeController.setBypassEnabled(context, true)
                        refreshSnapshot()
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBypassWarning = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.charge_reset_title)) },
            text = { Text(stringResource(R.string.charge_reset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        ChargeController.resetToStock(context)
                        limitEnabled = false
                        limitLevel = ChargeController.LEVEL_TURBO_67W
                        bypassWanted = false
                        refreshSnapshot()
                    }
                ) {
                    Text(stringResource(R.string.charge_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val presets = remember(maxLevel) {
        listOf(
            SpeedPreset(
                level = ChargeController.LEVEL_COOL_18W.coerceAtMost(maxLevel),
                titleRes = R.string.charge_preset_cool_title,
                summaryRes = R.string.charge_preset_cool_summary,
                badge = "4.1 A • L8",
                icon = Icons.Rounded.AcUnit,
                accent = Color(0xFF29B6F6),
            ),
            SpeedPreset(
                level = ChargeController.LEVEL_BALANCED_33W.coerceAtMost(maxLevel),
                titleRes = R.string.charge_preset_balanced_title,
                summaryRes = R.string.charge_preset_balanced_summary,
                badge = "8.0 A • L3",
                icon = Icons.Rounded.BatterySaver,
                accent = Color(0xFF66BB6A),
            ),
            SpeedPreset(
                level = ChargeController.LEVEL_TURBO_67W,
                titleRes = R.string.charge_preset_turbo_title,
                summaryRes = R.string.charge_preset_turbo_summary,
                badge = "12.4 A • L0",
                icon = Icons.Rounded.Bolt,
                accent = Color(0xFFFFA726),
            ),
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(
                        visible = showCollapsedTitle,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Text(
                            text = stringResource(R.string.charge_hub_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
                    IconButton(onClick = { refreshSnapshot() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.touch_refresh),
                        )
                    }
                    IconButton(onClick = { onToggleAmoled(!amoledBlack) }) {
                        Icon(
                            imageVector = Icons.Rounded.Contrast,
                            contentDescription = stringResource(R.string.touch_toggle_amoled),
                            tint = if (amoledBlack) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.charge_hub_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.charge_hub_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Animated Charging Hero Card
            item {
                ChargingHeroCard(snapshot = snapshot)
            }

            // Segmented Tabs
            item {
                SegmentedTabBar(
                    tabs = listOf(
                        stringResource(R.string.charge_tab_speed),
                        stringResource(R.string.charge_tab_bypass),
                        stringResource(R.string.charge_tab_status),
                    ),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            when (selectedTab) {
                // --------------- TAB 0: SPEED LIMIT ---------------
                0 -> {
                    if (!limitSupported) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = stringResource(R.string.charge_speed_unavailable),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_speed_title),
                            subtitle = stringResource(R.string.charge_speed_summary),
                            icon = Icons.Rounded.Speed,
                        ) {
                            TouchSwitchRow(
                                title = stringResource(R.string.charge_speed_enable_title),
                                summary = stringResource(R.string.charge_speed_enable_summary),
                                checked = limitEnabled,
                                enabled = limitSupported,
                                onCheckedChange = { enabled ->
                                    limitEnabled = enabled
                                    ChargeController.setLimitEnabled(context, enabled)
                                    refreshSnapshot()
                                },
                            )
                            if (boostSupported) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                TouchSwitchRow(
                                    title = "Charge Boost (Fast Mode)",
                                    summary = if (ChargeController.isBoostHotGated()) {
                                        "Paused — battery above 42°C (resumes at 40°C)"
                                    } else {
                                        "Enable wired fastcharge_mode with 42°C thermal guard"
                                    },
                                    checked = boostEnabled,
                                    icon = Icons.Rounded.Bolt,
                                    onCheckedChange = { enabled ->
                                        boostEnabled = enabled
                                        ChargeController.setChargeBoostEnabled(context, enabled)
                                        refreshSnapshot()
                                    },
                                )
                                if (boostEnabled) {
                                    TouchSwitchRow(
                                        title = "Force charger verification",
                                        summary = "Write pd_authentication=1 if fastcharge_mode stays inactive (use with caution)",
                                        checked = boostForceAuth,
                                        onCheckedChange = { enabled ->
                                            boostForceAuth = enabled
                                            ChargeController.setBoostForceAuthEnabled(context, enabled)
                                            refreshSnapshot()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Curated preset cards for POCO F4 (munch)
                    item {
                        Text(
                            text = stringResource(R.string.charge_presets_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    presets.forEach { preset ->
                        item(key = "preset_${preset.level}") {
                            val selected = limitEnabled && limitLevel == preset.level
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .expressiveBounce(0.98f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable(enabled = limitSupported && limitEnabled) {
                                        limitLevel = preset.level
                                        ChargeController.setLimitLevel(context, preset.level)
                                        refreshSnapshot()
                                    },
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        preset.accent.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                ),
                                border = if (selected) {
                                    BorderStroke(1.5.dp, preset.accent.copy(alpha = 0.75f))
                                } else {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                },
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                preset.accent.copy(
                                                    alpha = if (limitEnabled) 0.22f else 0.10f
                                                )
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = preset.icon,
                                            contentDescription = null,
                                            tint = preset.accent.copy(alpha = if (limitEnabled) 1f else 0.5f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(preset.titleRes),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = if (limitEnabled) 1f else 0.55f
                                                ),
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            ) {
                                                Text(
                                                    text = preset.badge,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = stringResource(preset.summaryRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (limitEnabled) 1f else 0.55f
                                            ),
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = preset.accent,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Fine-grained level slider (0..max)
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_custom_level_title),
                            subtitle = stringResource(
                                R.string.charge_custom_level_summary,
                                ChargeController.estimateWattLabel(limitLevel),
                                ChargeController.estimateCurrentLabel(limitLevel),
                            ),
                            icon = Icons.Rounded.Tune,
                        ) {
                            TouchSliderRow(
                                title = "Level $limitLevel  •  ${ChargeController.estimateWattLabel(limitLevel)}",
                                summary = "PPS max current: ${ChargeController.estimateCurrentLabel(limitLevel)} (lower level = faster)",
                                value = limitLevel,
                                min = 0,
                                max = maxLevel,
                                defaultValue = 0,
                                enabled = limitSupported && limitEnabled,
                                onValueChange = { v ->
                                    limitLevel = v
                                    ChargeController.setLimitLevel(context, v)
                                    refreshSnapshot()
                                },
                            )
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.charge_speed_footer_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // --------------- TAB 1: BYPASS CHARGING ---------------
                1 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_bypass_title),
                            subtitle = stringResource(R.string.charge_bypass_summary),
                            icon = Icons.Rounded.Power,
                        ) {
                            TouchSwitchRow(
                                title = stringResource(R.string.charge_bypass_enable_title),
                                summary = if (bypassSupported) {
                                    stringResource(R.string.charge_bypass_summary)
                                } else {
                                    stringResource(R.string.charge_bypass_unavailable)
                                },
                                checked = bypassWanted,
                                enabled = bypassSupported,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        val check = ChargeController.checkBypassSafety(context)
                                        safetyStatus = check
                                        if (!check.safe) {
                                            return@TouchSwitchRow
                                        }
                                        showBypassWarning = true
                                    } else {
                                        bypassWanted = false
                                        ChargeController.setBypassEnabled(context, false)
                                        refreshSnapshot()
                                    }
                                },
                            )
                        }
                    }

                    // Safety Gates Card
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_safety_title),
                            subtitle = safetyStatus.reason,
                            icon = Icons.Rounded.Shield,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TouchStatusPill(
                                    label = if (safetyStatus.plugged) "Charger OK" else "Unplugged",
                                    active = safetyStatus.plugged,
                                    warning = !safetyStatus.plugged,
                                )
                                TouchStatusPill(
                                    label = String.format(Locale.US, "%.1f°C / %d°C", safetyStatus.tempC, safetyStatus.maxTempC),
                                    active = safetyStatus.tempC < safetyStatus.maxTempC,
                                    warning = safetyStatus.tempC >= safetyStatus.maxTempC,
                                )
                                TouchStatusPill(
                                    label = "${safetyStatus.capacity}% / ${safetyStatus.minCapacity}%",
                                    active = safetyStatus.capacity >= safetyStatus.minCapacity,
                                    warning = safetyStatus.capacity < safetyStatus.minCapacity,
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSwitchRow(
                                title = "Auto-bypass at charge limit",
                                summary = "Stop charging at $bypassLimitPct% and hold with 5% hysteresis",
                                checked = bypassAutoLimit,
                                enabled = bypassSupported,
                                onCheckedChange = {
                                    bypassAutoLimit = it
                                    ChargeController.setBypassAutoLimitEnabled(context, it)
                                    refreshSnapshot()
                                },
                            )
                            if (bypassAutoLimit) {
                                TouchSliderRow(
                                    title = "Target charge limit",
                                    summary = "Engage bypass at $bypassLimitPct%, resume below ${bypassLimitPct - 5}%",
                                    value = bypassLimitPct,
                                    min = 60,
                                    max = 95,
                                    defaultValue = ChargeController.DEFAULT_AUTO_LIMIT_PCT,
                                    enabled = bypassSupported,
                                    onValueChange = { v ->
                                        bypassLimitPct = v
                                        ChargeController.setBypassLimitPercent(context, v)
                                        refreshSnapshot()
                                    },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSwitchRow(
                                title = "Auto-bypass in games",
                                summary = "Reduce heat by bypassing battery while a game is in foreground",
                                checked = bypassAutoGames,
                                enabled = bypassSupported,
                                onCheckedChange = {
                                    bypassAutoGames = it
                                    ChargeController.setBypassAutoGamesEnabled(context, it)
                                    refreshSnapshot()
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            var perAppBypass by remember { mutableStateOf(ChargeController.isBypassPerAppEnabled(context)) }
                            var bypassApps by remember { mutableStateOf(ChargeController.getBypassApps(context)) }
                            var showBypassAppPicker by remember { mutableStateOf(false) }
                            TouchSwitchRow(
                                title = "Per-app bypass charging",
                                summary = "${bypassApps.size} app(s) selected (tap button below to choose)",
                                checked = perAppBypass,
                                enabled = bypassSupported,
                                onCheckedChange = {
                                    perAppBypass = it
                                    ChargeController.setBypassPerAppEnabled(context, it)
                                    refreshSnapshot()
                                },
                            )
                            if (perAppBypass) {
                                TextButton(onClick = { showBypassAppPicker = true }) {
                                    Text("Select apps (${bypassApps.size})")
                                }
                            }
                            if (showBypassAppPicker) {
                                val installableApps = remember {
                                    val pm = context.packageManager
                                    pm.getInstalledApplications(0)
                                        .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || pm.getLaunchIntentForPackage(it.packageName) != null }
                                        .map { it.packageName to it.loadLabel(pm).toString() }
                                        .sortedBy { it.second.lowercase(Locale.US) }
                                }
                                AlertDialog(
                                    onDismissRequest = { showBypassAppPicker = false },
                                    title = { Text("Per-app bypass apps") },
                                    text = {
                                        LazyColumn(modifier = Modifier.height(340.dp)) {
                                            items(installableApps.size) { idx ->
                                                val (pkg, label) = installableApps[idx]
                                                val checked = pkg in bypassApps
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            ChargeController.setBypassAppSelected(context, pkg, !checked)
                                                            bypassApps = ChargeController.getBypassApps(context)
                                                        }
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    Checkbox(
                                                        checked = checked,
                                                        onCheckedChange = {
                                                            ChargeController.setBypassAppSelected(context, pkg, it)
                                                            bypassApps = ChargeController.getBypassApps(context)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { showBypassAppPicker = false }) { Text("Done") }
                                    },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSliderRow(
                                title = stringResource(R.string.charge_bypass_max_temp_title),
                                summary = stringResource(R.string.charge_bypass_max_temp_summary),
                                value = bypassMaxTemp,
                                min = 38,
                                max = 50,
                                defaultValue = ChargeController.DEFAULT_MAX_BYPASS_TEMP_C,
                                enabled = bypassSupported,
                                onValueChange = { v ->
                                    bypassMaxTemp = v
                                    ChargeController.setBypassMaxTempC(context, v)
                                    refreshSnapshot()
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSliderRow(
                                title = stringResource(R.string.charge_bypass_min_level_title),
                                summary = stringResource(R.string.charge_bypass_min_level_summary),
                                value = bypassMinLevel,
                                min = 10,
                                max = 80,
                                defaultValue = ChargeController.DEFAULT_MIN_BYPASS_LEVEL,
                                enabled = bypassSupported,
                                onValueChange = { v ->
                                    bypassMinLevel = v
                                    ChargeController.setBypassMinLevel(context, v)
                                    refreshSnapshot()
                                },
                            )
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = Color(0xFFFFA726),
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.charge_bypass_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // --------------- TAB 2: STATUS & TELEMETRY ---------------
                2 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_status_title),
                            subtitle = stringResource(R.string.charge_status_summary),
                            icon = Icons.Rounded.DeveloperBoard,
                            trailing = {
                                IconButton(onClick = { refreshSnapshot() }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.touch_refresh))
                                }
                            },
                        ) {
                            StatusLine("Charger type", snapshot.chargerType)
                            StatusLine(
                                "Input power",
                                if (snapshot.watts > 0f) {
                                    String.format(
                                        Locale.US,
                                        "%.1f W  (%.2f V • %.2f A)",
                                        snapshot.watts,
                                        snapshot.volts,
                                        snapshot.amps,
                                    )
                                } else {
                                    "—"
                                },
                            )
                            StatusLine(
                                "Charge pump",
                                if (snapshot.pumpActive) {
                                    "${snapshot.pumpName}" + (snapshot.pumpTempC?.let { " • die ${it}°C" } ?: "")
                                } else {
                                    "Inactive / Direct SMB5"
                                },
                            )
                            StatusLine("Battery", "${snapshot.batteryPercent}%  •  ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}")
                            StatusLine(
                                "charge_control_limit",
                                if (limitSupported) {
                                    "${snapshot.currentLimitLevel} / ${snapshot.maxLimitLevel} (${ChargeController.estimateCurrentLabel(snapshot.currentLimitLevel)})"
                                } else {
                                    "unavailable"
                                },
                            )
                            StatusLine(
                                "input_suspend (bypass)",
                                if (bypassSupported) {
                                    if (snapshot.bypassActive) "1 (active)" else "0 (normal)"
                                } else {
                                    "unavailable"
                                },
                            )
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.charge_reset_title),
                            subtitle = stringResource(R.string.charge_reset_summary),
                            icon = Icons.Rounded.RestartAlt,
                        ) {
                            TextButton(onClick = { showResetDialog = true }) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.charge_reset_button))
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ChargingHeroCard(snapshot: ChargerSnapshot) {
    val targetAccent = when {
        snapshot.bypassActive -> Color(0xFFFFA726)
        snapshot.pumpActive -> Color(0xFF4FC3F7)
        snapshot.charging -> Color(0xFF66BB6A)
        else -> MaterialTheme.colorScheme.outline
    }
    val accent by animateColorAsState(targetValue = targetAccent, label = "charge_accent")
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow

    val infinite = rememberInfiniteTransition(label = "charge_hero")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (snapshot.pumpActive) 1300 else 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse",
    )

    val statusTitle = when {
        snapshot.bypassActive -> "Bypass Active"
        snapshot.pumpActive -> "Turbo Charging"
        snapshot.charging -> "Charging"
        snapshot.plugged -> "Connected"
        else -> "Not Charging"
    }
    val metricLine = when {
        snapshot.bypassActive -> "Power routed directly to system"
        snapshot.watts > 0f -> String.format(
            Locale.US,
            "%.1f W  •  %.2f V  •  %.2f A",
            snapshot.watts,
            snapshot.volts,
            snapshot.amps,
        )
        else -> "${snapshot.batteryPercent}%  •  ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = surfaceLow),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.20f), surfaceLow),
                    )
                ),
        ) {
            // Animated circular battery progress ring on right side
            Canvas(modifier = Modifier.fillMaxSize()) {
                val ringSize = 104.dp.toPx()
                val topLeft = Offset(size.width - ringSize - 24.dp.toPx(), (size.height - ringSize) / 2f)
                val center = Offset(topLeft.x + ringSize / 2f, topLeft.y + ringSize / 2f)

                if (snapshot.charging || snapshot.bypassActive) {
                    val r = ringSize / 2f + pulse * 18.dp.toPx()
                    drawCircle(
                        color = accent.copy(alpha = (1f - pulse) * 0.35f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }

                drawArc(
                    color = accent.copy(alpha = 0.18f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(ringSize, ringSize),
                    style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = (snapshot.batteryPercent.coerceIn(0, 100) / 100f) * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(ringSize, ringSize),
                    style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Battery % text centered in the ring
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
                    .size(104.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = when {
                            snapshot.bypassActive -> Icons.Rounded.Power
                            snapshot.charging -> Icons.Rounded.BatteryChargingFull
                            else -> Icons.Rounded.BatteryStd
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "${snapshot.batteryPercent}%",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 20.dp, top = 20.dp, bottom = 20.dp, end = 140.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TouchStatusPill(
                        label = snapshot.chargerType,
                        active = snapshot.plugged,
                    )
                    TouchStatusPill(
                        label = String.format(Locale.US, "%.1f°C", snapshot.batteryTempC),
                        active = false,
                        warning = snapshot.batteryTempC >= 44f,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metricLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
