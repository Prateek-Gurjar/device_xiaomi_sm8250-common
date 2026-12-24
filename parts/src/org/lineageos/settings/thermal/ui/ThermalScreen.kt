/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import org.lineageos.settings.R
import org.lineageos.settings.thermal.ThermalMapResolver
import org.lineageos.settings.thermal.ThermalUtils
import org.lineageos.settings.touch.TouchControlActivity
import org.lineageos.settings.touch.ui.components.AppIconView
import org.lineageos.settings.touch.ui.components.SegmentedTabBar
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.components.expressiveBounce

private data class ThermalAppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isGame: Boolean,
    val manualState: Int?,
    val autoState: Int,
) {
    val effectiveState: Int
        get() = manualState ?: autoState
}

private fun profileIcon(state: Int): ImageVector = when (state) {
    ThermalUtils.STATE_BENCHMARK -> Icons.Rounded.Speed
    ThermalUtils.STATE_BROWSER -> Icons.Rounded.Public
    ThermalUtils.STATE_CAMERA -> Icons.Rounded.CameraAlt
    ThermalUtils.STATE_DIALER -> Icons.Rounded.Phone
    ThermalUtils.STATE_GAMING -> Icons.Rounded.SportsEsports
    ThermalUtils.STATE_HEAVY_GAMING -> Icons.Rounded.LocalFireDepartment
    ThermalUtils.STATE_PERFORMANCE -> Icons.Rounded.Bolt
    ThermalUtils.STATE_NAVIGATION -> Icons.Rounded.Navigation
    ThermalUtils.STATE_STREAMING -> Icons.Rounded.PlayCircle
    ThermalUtils.STATE_VIDEO -> Icons.Rounded.PlayCircle
    ThermalUtils.STATE_VIDEO_CALL -> Icons.Rounded.VideoCall
    ThermalUtils.STATE_4K_RECORDING -> Icons.Rounded.Videocam
    ThermalUtils.STATE_COOL -> Icons.Rounded.AcUnit
    else -> Icons.Rounded.Thermostat
}

private fun profileAccent(state: Int): Color = when (state) {
    ThermalUtils.STATE_BENCHMARK -> Color(0xFFEF5350)
    ThermalUtils.STATE_HEAVY_GAMING -> Color(0xFFFF7043)
    ThermalUtils.STATE_PERFORMANCE -> Color(0xFFFFA726)
    ThermalUtils.STATE_GAMING -> Color(0xFFAB47BC)
    ThermalUtils.STATE_CAMERA, ThermalUtils.STATE_4K_RECORDING -> Color(0xFF26A69A)
    ThermalUtils.STATE_NAVIGATION -> Color(0xFF42A5F5)
    ThermalUtils.STATE_STREAMING, ThermalUtils.STATE_VIDEO -> Color(0xFF5C6BC0)
    ThermalUtils.STATE_VIDEO_CALL -> Color(0xFF29B6F6)
    ThermalUtils.STATE_BROWSER -> Color(0xFF66BB6A)
    ThermalUtils.STATE_DIALER -> Color(0xFF78909C)
    ThermalUtils.STATE_COOL -> Color(0xFF4FC3F7)
    else -> Color(0xFF26C6DA)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val thermalUtils = remember { ThermalUtils(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var availableStates by remember { mutableStateOf(ThermalUtils.getAvailableProfiles()) }
    var globalProfile by remember { mutableIntStateOf(thermalUtils.globalProfile) }
    var autoEnabled by remember { mutableStateOf(thermalUtils.isAutoProfilesEnabled) }
    var perAppEnabled by remember { mutableStateOf(thermalUtils.isPerAppEnabled) }
    var coolScreenOff by remember { mutableStateOf(thermalUtils.isCoolScreenOffEnabled) }

    var liveSconfig by remember { mutableStateOf("—") }
    var sconfigWritable by remember { mutableStateOf(false) }
    var liveTemp by remember { mutableStateOf<Pair<String, String>?>(null) }
    var mapEntries by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    val apps = remember { mutableStateListOf<ThermalAppEntry>() }
    var appsLoaded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0=All, 1=Manual, 2=Games, 3=Auto

    var pickingApp by remember { mutableStateOf<ThermalAppEntry?>(null) }
    var inspectingState by remember { mutableStateOf<Int?>(null) }
    var inspectingDetails by remember { mutableStateOf<ThermalMapResolver.ThermalProfileDetails?>(null) }
    var inspectLoading by remember { mutableStateOf(false) }
    var showResetAllDialog by remember { mutableStateOf(false) }

    fun refreshTelemetry() {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            ThermalMapResolver.ensureLoaded()
            val states = ThermalUtils.getAvailableProfiles()
            val sconfig = ThermalMapResolver.readCurrentSconfig()
            val writable = ThermalMapResolver.isSconfigWritable()
            val temp = ThermalMapResolver.readLiveTempCelsius(context)
            val map = ThermalMapResolver.getAllMapEntries()
            mainHandler.post {
                availableStates = states
                liveSconfig = sconfig
                sconfigWritable = writable
                liveTemp = temp
                mapEntries = map
            }
        }.start()
    }

    fun loadApps() {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val pm = context.packageManager
            val installed = runCatching {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
            }.getOrDefault(emptyList())

            val entries = installed
                .filter { info ->
                    pm.getLaunchIntentForPackage(info.packageName) != null ||
                        info.category == ApplicationInfo.CATEGORY_GAME ||
                        thermalUtils.hasManualStateForPackage(info.packageName)
                }
                .map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrDefault(info.packageName)
                    val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                    @Suppress("DEPRECATION")
                    val isGame = info.category == ApplicationInfo.CATEGORY_GAME ||
                        (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                    val manual = if (thermalUtils.hasManualStateForPackage(info.packageName)) {
                        thermalUtils.getStateForPackage(info.packageName)
                    } else {
                        null
                    }
                    val auto = thermalUtils.getAutoClassifiedState(info.packageName)
                    ThermalAppEntry(info.packageName, label, icon, isGame, manual, auto)
                }
                .sortedWith(
                    compareByDescending<ThermalAppEntry> { it.manualState != null }
                        .thenByDescending { it.isGame }
                        .thenBy { it.label.lowercase() }
                )

            mainHandler.post {
                apps.clear()
                apps.addAll(entries)
                appsLoaded = true
            }
        }.start()
    }

    fun openDetailsDialog(state: Int) {
        inspectingState = state
        inspectingDetails = null
        inspectLoading = true
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val details = ThermalMapResolver.getProfileDetails(state)
            mainHandler.post {
                inspectingDetails = details
                inspectLoading = false
            }
        }.start()
    }

    LaunchedEffect(Unit) {
        refreshTelemetry()
        loadApps()
    }

    // Reset all overrides dialog
    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            title = { Text(stringResource(R.string.thermal_reset_all_title)) },
            text = { Text(stringResource(R.string.thermal_reset_all_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetAllDialog = false
                        thermalUtils.resetAllOverrides()
                        loadApps()
                        refreshTelemetry()
                    }
                ) {
                    Text(stringResource(R.string.thermal_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    // Profile Details Inspector dialog
    inspectingState?.let { state ->
        AlertDialog(
            onDismissRequest = { inspectingState = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = profileIcon(state),
                        contentDescription = null,
                        tint = profileAccent(state),
                    )
                    Text(
                        text = stringResource(ThermalUtils.getProfileNameRes(state)),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                if (inspectLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    val d = inspectingDetails
                    if (d == null) {
                        Text(
                            text = stringResource(R.string.thermal_details_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "sconfig #${d.sconfigCode}  •  ${d.configFile}",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "Sensor: ${d.sensor}  •  ${d.rawSectionCount} rules",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            d.cpuClusters.forEach { cluster ->
                                if (cluster.steps.isNotEmpty()) {
                                    item {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "CPU policy${cluster.policyId}" +
                                                    if (cluster.maxMhz > 0) " (max ${cluster.maxMhz} MHz)" else "",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            cluster.steps.take(6).forEach { step ->
                                                Text(
                                                    text = "  ≥ ${step.tempC}  →  ${step.value}",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (d.gpuSteps.isNotEmpty()) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("GPU Limits", style = MaterialTheme.typography.titleSmall)
                                        d.gpuSteps.take(5).forEach { step ->
                                            Text(
                                                text = "  ≥ ${step.tempC}  →  ${step.value}",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            if (d.hotplugLimits.isNotEmpty()) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("CPU Hotplug Limits", style = MaterialTheme.typography.titleSmall)
                                        d.hotplugLimits.forEach { step ->
                                            Text(
                                                text = "  ≥ ${step.tempC}  →  ${step.value}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            if (d.brightnessSteps.isNotEmpty()) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Brightness Dimming Steps", style = MaterialTheme.typography.titleSmall)
                                        d.brightnessSteps.take(5).forEach { step ->
                                            Text(
                                                text = "  ≥ ${step.tempC}  →  level ${step.value}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            if (d.wiredChargeRange != null || d.wirelessChargeRange != null ||
                                d.hbmDisableTemp != null || d.modemLimitTemp != null
                            ) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Other Limits", style = MaterialTheme.typography.titleSmall)
                                        d.wiredChargeRange?.let {
                                            Text("  Wired charge throttle: $it", style = MaterialTheme.typography.bodySmall)
                                        }
                                        d.wirelessChargeRange?.let {
                                            Text("  Wireless charge throttle: $it", style = MaterialTheme.typography.bodySmall)
                                        }
                                        d.hbmDisableTemp?.let {
                                            Text("  HBM disable temp: $it", style = MaterialTheme.typography.bodySmall)
                                        }
                                        d.modemLimitTemp?.let {
                                            Text("  Modem limit temp: $it", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingState = null }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    // Per-app profile picker dialog
    pickingApp?.let { app ->
        AlertDialog(
            onDismissRequest = { pickingApp = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AppIconView(app.icon, app.label, size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item {
                        val isAutoSelected = app.manualState == null
                        PickerOptionRow(
                            title = if (autoEnabled) {
                                "Auto (${stringResource(ThermalUtils.getProfileNameRes(app.autoState))})"
                            } else {
                                "Follow global profile"
                            },
                            subtitle = stringResource(R.string.thermal_option_auto_desc),
                            icon = Icons.Rounded.AutoAwesome,
                            accent = MaterialTheme.colorScheme.primary,
                            selected = isAutoSelected,
                            onClick = {
                                thermalUtils.clearPackageOverride(app.packageName)
                                val idx = apps.indexOfFirst { it.packageName == app.packageName }
                                if (idx != -1) apps[idx] = app.copy(manualState = null)
                                pickingApp = null
                            },
                        )
                    }
                    items(availableStates, key = { "pick_$it" }) { state ->
                        val selected = app.manualState == state
                        val code = ThermalUtils.getProfileCode(state)
                        PickerOptionRow(
                            title = "${stringResource(ThermalUtils.getProfileNameRes(state))}  #$code",
                            subtitle = stringResource(ThermalUtils.getProfileDescRes(state)),
                            icon = profileIcon(state),
                            accent = profileAccent(state),
                            selected = selected,
                            onClick = {
                                thermalUtils.writePackage(app.packageName, state)
                                val idx = apps.indexOfFirst { it.packageName == app.packageName }
                                if (idx != -1) apps[idx] = app.copy(manualState = state)
                                pickingApp = null
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingApp = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val manualCount = apps.count { it.manualState != null }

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
                            text = stringResource(R.string.thermal_title),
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
                    IconButton(onClick = { refreshTelemetry() }) {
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
            // Heading
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.thermal_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.thermal_hub_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Animated Thermal Hero Card
            item {
                ThermalHeroCard(
                    activeState = globalProfile,
                    activeCode = ThermalUtils.getProfileCode(globalProfile),
                    tempLabel = liveTemp?.let { "${it.first} (${it.second})" },
                    subtitle = if (perAppEnabled) {
                        "$manualCount manual overrides  •  Auto ${if (autoEnabled) "on" else "off"}"
                    } else {
                        "Global profile locked"
                    },
                )
            }

            // Segmented Tabs
            item {
                SegmentedTabBar(
                    tabs = listOf(
                        stringResource(R.string.thermal_tab_profiles),
                        stringResource(R.string.thermal_tab_apps),
                        stringResource(R.string.thermal_tab_inspector),
                    ),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            when (selectedTab) {
                // --------------- TAB 0: PROFILES ---------------
                0 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.thermal_automation_title),
                            subtitle = stringResource(R.string.thermal_automation_summary),
                            icon = Icons.Rounded.AutoAwesome,
                        ) {
                            TouchSwitchRow(
                                title = stringResource(R.string.thermal_per_app_title),
                                summary = stringResource(R.string.thermal_per_app_summary),
                                checked = perAppEnabled,
                                onCheckedChange = { enabled ->
                                    perAppEnabled = enabled
                                    thermalUtils.isPerAppEnabled = enabled
                                    refreshTelemetry()
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            TouchSwitchRow(
                                title = stringResource(R.string.thermal_auto_classify_title),
                                summary = stringResource(R.string.thermal_auto_classify_summary),
                                checked = autoEnabled,
                                enabled = perAppEnabled,
                                onCheckedChange = { enabled ->
                                    autoEnabled = enabled
                                    thermalUtils.isAutoProfilesEnabled = enabled
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            TouchSwitchRow(
                                title = stringResource(R.string.thermal_cool_screen_off_title),
                                summary = stringResource(R.string.thermal_cool_screen_off_summary),
                                checked = coolScreenOff,
                                onCheckedChange = { enabled ->
                                    coolScreenOff = enabled
                                    thermalUtils.isCoolScreenOffEnabled = enabled
                                },
                            )
                        }
                    }

                    item {
                        Text(
                            text = stringResource(R.string.thermal_global_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    items(availableStates, key = { "global_$it" }) { state ->
                        val selected = state == globalProfile
                        val accent = profileAccent(state)
                        val code = ThermalUtils.getProfileCode(state)
                        val confFile = ThermalMapResolver.getConfigFileForState(state)

                        var pendingHotProfile by remember { mutableStateOf<Int?>(null) }
                        if (pendingHotProfile != null) {
                            val targetState = pendingHotProfile!!
                            val targetName = stringResource(ThermalUtils.getProfileNameRes(targetState))
                            AlertDialog(
                                onDismissRequest = { pendingHotProfile = null },
                                title = { Text("Apply $targetName globally?") },
                                text = {
                                    Text(
                                        "This raises thermal limits for the entire system (driven by board & battery skin sensors) and can noticeably increase heat and battery drain.",
                                    )
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            pendingHotProfile = null
                                            globalProfile = targetState
                                            thermalUtils.globalProfile = targetState
                                            refreshTelemetry()
                                        },
                                    ) { Text("Apply") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { pendingHotProfile = null }) { Text("Cancel") }
                                },
                            )
                        }
                        val isHotProfile = state == ThermalUtils.STATE_BENCHMARK ||
                            state == ThermalUtils.STATE_HEAVY_GAMING ||
                            state == ThermalUtils.STATE_PERFORMANCE
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveBounce(0.98f)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    if (isHotProfile && globalProfile != state) {
                                        pendingHotProfile = state
                                    } else {
                                        globalProfile = state
                                        thermalUtils.globalProfile = state
                                        refreshTelemetry()
                                    }
                                },
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) {
                                    accent.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                            ),
                            border = if (selected) {
                                BorderStroke(1.5.dp, accent.copy(alpha = 0.7f))
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            },
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(accent.copy(alpha = if (selected) 0.28f else 0.15f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = profileIcon(state),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(ThermalUtils.getProfileNameRes(state)),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Text(
                                                text = "#$code",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(ThermalUtils.getProfileDescRes(state)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (confFile != null) {
                                    IconButton(
                                        onClick = { openDetailsDialog(state) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = "Inspect profile limits",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // --------------- TAB 1: APPS ---------------
                1 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.thermal_apps_title),
                            subtitle = stringResource(R.string.thermal_apps_summary),
                            icon = Icons.Rounded.Thermostat,
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.touch_search_apps)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = null)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("All", "Manual ($manualCount)", "Games", "Auto").forEachIndexed { idx, label ->
                                    FilterChip(
                                        selected = filterMode == idx,
                                        onClick = { filterMode = idx },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }

                    if (!appsLoaded) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    } else {
                        val filtered = apps.filter { app ->
                            val matchesFilter = when (filterMode) {
                                1 -> app.manualState != null
                                2 -> app.isGame
                                3 -> app.manualState == null && app.autoState != ThermalUtils.STATE_DEFAULT
                                else -> true
                            }
                            val matchesQuery = searchQuery.isBlank() ||
                                app.label.contains(searchQuery.trim(), ignoreCase = true) ||
                                app.packageName.contains(searchQuery.trim(), ignoreCase = true)
                            matchesFilter && matchesQuery
                        }

                        items(filtered, key = { "app_${it.packageName}" }) { app ->
                            val effState = app.effectiveState
                            val accent = profileAccent(effState)
                            val isManual = app.manualState != null
                            val showTouchButton = ThermalUtils.isTouchTunableProfile(effState)
                            val badgeLabel = when {
                                isManual -> stringResource(ThermalUtils.getProfileNameRes(effState))
                                autoEnabled && app.autoState != ThermalUtils.STATE_DEFAULT ->
                                    "Auto • ${stringResource(ThermalUtils.getProfileNameRes(app.autoState))}"
                                else -> "Default"
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .expressiveBounce(0.98f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { pickingApp = app },
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isManual) {
                                        accent.copy(alpha = 0.12f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AppIconView(app.icon, app.label, size = 40.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (showTouchButton) {
                                        IconButton(
                                            onClick = {
                                                val intent = Intent(context, TouchControlActivity::class.java).apply {
                                                    putExtra(TouchControlActivity.EXTRA_PACKAGE_NAME, app.packageName)
                                                    putExtra(TouchControlActivity.EXTRA_APP_NAME, app.label)
                                                }
                                                context.startActivity(intent)
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.TouchApp,
                                                contentDescription = "Touch tuning",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = if (effState != ThermalUtils.STATE_DEFAULT) {
                                            accent.copy(alpha = 0.22f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (effState != ThermalUtils.STATE_DEFAULT) {
                                                accent
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // --------------- TAB 2: INSPECTOR ---------------
                2 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.thermal_telemetry_title),
                            subtitle = stringResource(R.string.thermal_telemetry_summary),
                            icon = Icons.Rounded.DeveloperBoard,
                            trailing = {
                                IconButton(onClick = { refreshTelemetry() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.touch_refresh),
                                    )
                                }
                            },
                        ) {
                            TelemetryLine("sconfig path", ThermalUtils.THERMAL_SCONFIG)
                            TelemetryLine("sconfig live value", "$liveSconfig  (writable=$sconfigWritable)")
                            TelemetryLine(
                                "Active state",
                                "${stringResource(ThermalUtils.getProfileNameRes(ThermalUtils.getActiveState()))}" +
                                    (ThermalUtils.getActivePackage()?.let { " • $it" } ?: " • global"),
                            )
                            TelemetryLine(
                                "Temperature",
                                liveTemp?.let { "${it.first} (${it.second})" } ?: "unavailable",
                            )
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.thermal_map_title),
                            subtitle = stringResource(R.string.thermal_map_summary, mapEntries.size),
                            icon = Icons.Rounded.Info,
                        ) {
                            if (mapEntries.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.thermal_map_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    mapEntries.forEach { (code, fileName) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    text = "#$code",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                )
                                            }
                                            Text(
                                                text = fileName,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(start = 10.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = "Thermal Config Viewer",
                            subtitle = "Decrypt and inspect raw /vendor/etc/thermal-*.conf files",
                            icon = Icons.Rounded.DeveloperBoard,
                        ) {
                            TextButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(
                                            context,
                                            org.lineageos.settings.thermaleditor.ThermalConfigViewerActivity::class.java,
                                        )
                                    )
                                }
                            ) {
                                Text("Open Config Viewer")
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.thermal_reset_all_title),
                            subtitle = stringResource(R.string.thermal_reset_all_summary),
                            icon = Icons.Rounded.RestartAlt,
                        ) {
                            TextButton(onClick = { showResetAllDialog = true }) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.thermal_reset_all_button))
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
private fun ThermalHeroCard(
    activeState: Int,
    activeCode: String,
    tempLabel: String?,
    subtitle: String,
) {
    val accent by animateColorAsState(targetValue = profileAccent(activeState), label = "thermal_accent")
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow

    val infinite = rememberInfiniteTransition(label = "thermal_hero")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "heat_wave",
    )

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
                .height(172.dp)
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.22f), surfaceLow),
                    )
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.32f), Color.Transparent),
                        center = Offset(w * 0.84f, h * 0.34f),
                        radius = h * 0.75f,
                    ),
                    center = Offset(w * 0.84f, h * 0.34f),
                    radius = h * 0.75f,
                )
                val path = Path()
                val baseY = h * 0.80f
                val amp = h * 0.055f
                for (i in 0..64) {
                    val t = i / 64f
                    val x = w * t
                    val env = sin(t * PI).toFloat()
                    val y = baseY + sin(t * 3.2f * 2 * PI + phase).toFloat() * amp * env
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = accent.copy(alpha = 0.55f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TouchStatusPill(label = "sconfig #$activeCode", active = true)
                    if (tempLabel != null) {
                        TouchStatusPill(label = tempLabel, active = false)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(accent.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = profileIcon(activeState),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(ThermalUtils.getProfileNameRes(activeState)),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.dp, accent) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun TelemetryLine(label: String, value: String) {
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
