/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.powertools.ui

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.lineageos.settings.R
import org.lineageos.settings.powertools.PowerToolsAutoBatteryService
import org.lineageos.settings.powertools.PowerToolsLiveMonitorService
import org.lineageos.settings.powertools.PowerToolsManager
import org.lineageos.settings.touch.ui.components.SegmentedTabBar
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSliderRow
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.components.expressiveBounce

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerToolsScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PowerToolsManager.prefs(context) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Monitor, 1=CPU, 2=GPU, 3=Mem, 4=I/O
    var metrics by remember { mutableStateOf(PowerToolsManager.readLiveMetrics(context)) }
    val gpuHistory = remember { mutableStateListOf<Int>() }
    val cpuHistory = remember { mutableStateListOf<Int>() }

    var activePreset by remember { mutableStateOf(prefs.getString(PowerToolsManager.PREF_PRESET, PowerToolsManager.PRESET_BALANCED) ?: PowerToolsManager.PRESET_BALANCED) }
    var applyOnBoot by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_APPLY_ON_BOOT, false)) }
    var autoBattery by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_AUTO_BATTERY, false)) }
    var autoBatteryLevel by remember { mutableIntStateOf(prefs.getInt(PowerToolsManager.PREF_AUTO_BATTERY_LEVEL, 20)) }

    // Live Monitor HUD states
    var hudEnabled by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_ENABLED, false)) }
    var hudShowCpu by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_SHOW_CPU, true)) }
    var hudShowGpu by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_SHOW_GPU, true)) }
    var hudShowTemp by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_SHOW_TEMP, true)) }
    var hudShowPower by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_SHOW_POWER, true)) }
    var hudShowRam by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_HUD_SHOW_RAM, false)) }
    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    // CPU tuning state
    var schedutilProfile by remember { mutableStateOf(prefs.getString(PowerToolsManager.PREF_CPU_SCHEDUTIL_PROFILE, "default") ?: "default") }
    val littleFreqs = remember { PowerToolsManager.getCpuFrequenciesKhz(PowerToolsManager.POLICY_LITTLE) }
    val bigFreqs = remember { PowerToolsManager.getCpuFrequenciesKhz(PowerToolsManager.POLICY_BIG) }
    val primeFreqs = remember { PowerToolsManager.getCpuFrequenciesKhz(PowerToolsManager.POLICY_PRIME) }
    var littleGov by remember { mutableStateOf(PowerToolsManager.getCpuCurrentGov(PowerToolsManager.POLICY_LITTLE).ifBlank { "schedutil" }) }
    var bigGov by remember { mutableStateOf(PowerToolsManager.getCpuCurrentGov(PowerToolsManager.POLICY_BIG).ifBlank { "schedutil" }) }
    var primeGov by remember { mutableStateOf(PowerToolsManager.getCpuCurrentGov(PowerToolsManager.POLICY_PRIME).ifBlank { "schedutil" }) }
    val cpuGovs = remember { PowerToolsManager.getCpuGovernors(PowerToolsManager.POLICY_LITTLE).ifEmpty { listOf("schedutil", "performance", "powersave") } }

    // GPU tuning state
    val gpuFreqs = remember { PowerToolsManager.getGpuFrequenciesHz() }
    val gpuGovs = remember { PowerToolsManager.getGpuGovernors().ifEmpty { listOf("msm-adreno-tz", "performance", "powersave") } }
    var gpuGov by remember { mutableStateOf(PowerToolsManager.getGpuCurrentGov().ifBlank { "msm-adreno-tz" }) }
    var gpuIdleTimer by remember { mutableIntStateOf(PowerToolsManager.getGpuIdleTimer().coerceIn(20, 200)) }
    var gpuThrottling by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_GPU_THROTTLING, true)) }
    var gpuBusSplit by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_GPU_BUS_SPLIT, true)) }
    var gpuNoNap by remember { mutableStateOf(prefs.getBoolean(PowerToolsManager.PREF_GPU_NO_NAP, false)) }

    // ZRAM & VM state
    val zramAlgos = remember { PowerToolsManager.getZramAlgorithms() }
    var zramAlgo by remember { mutableStateOf(PowerToolsManager.getCurrentZramAlgo()) }
    var zramSizeMb by remember { mutableIntStateOf(PowerToolsManager.getZramSizeMb().let { if (it > 0) it else 4096 }) }
    var swappiness by remember { mutableIntStateOf(PowerToolsManager.getVmSwappiness().coerceIn(0, 200)) }
    var vfsCache by remember { mutableIntStateOf(PowerToolsManager.getVmVfsCache().coerceIn(10, 500)) }
    var pageCluster by remember { mutableIntStateOf(PowerToolsManager.getVmPageCluster().coerceIn(0, 3)) }

    // I/O & Net state
    val ioSchedulers = remember { PowerToolsManager.getIoSchedulers() }
    var ioSched by remember { mutableStateOf(PowerToolsManager.getCurrentIoScheduler()) }
    var readAheadKb by remember { mutableIntStateOf(PowerToolsManager.getIoReadAheadKb()) }
    val tcpAlgos = remember { PowerToolsManager.getTcpAlgorithms() }
    var tcpAlgo by remember { mutableStateOf(PowerToolsManager.getCurrentTcp().ifBlank { tcpAlgos.firstOrNull() ?: "bbr" }) }
    var tcpFastOpen by remember { mutableStateOf(PowerToolsManager.getTcpFastOpen() > 0) }

    fun refreshMetrics() {
        Thread {
            val m = PowerToolsManager.readLiveMetrics(context)
            val cpuPct = listOf(
                if (m.littleMaxMhz > 0) m.littleMhz * 100 / m.littleMaxMhz else 0,
                if (m.bigMaxMhz > 0) m.bigMhz * 100 / m.bigMaxMhz else 0,
                if (m.primeMaxMhz > 0) m.primeMhz * 100 / m.primeMaxMhz else 0,
            ).average().toInt().coerceIn(0, 100)
            val ov = Settings.canDrawOverlays(context)
            mainHandler.post {
                metrics = m
                canOverlay = ov
                cpuHistory.add(cpuPct)
                if (cpuHistory.size > 36) cpuHistory.removeAt(0)
                gpuHistory.add(m.gpuBusyPct)
                if (gpuHistory.size > 36) gpuHistory.removeAt(0)
            }
        }.start()
    }

    LaunchedEffect(Unit) {
        val ticker = object : Runnable {
            override fun run() {
                refreshMetrics()
                mainHandler.postDelayed(this, 1500L)
            }
        }
        mainHandler.post(ticker)
    }

    DisposableEffect(Unit) {
        onDispose { mainHandler.removeCallbacksAndMessages(null) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(visible = showCollapsedTitle, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            text = stringResource(R.string.powertools_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.touch_back))
                    }
                },
                actions = {
                    IconButton(onClick = { refreshMetrics() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.touch_refresh))
                    }
                    IconButton(onClick = { onToggleAmoled(!amoledBlack) }) {
                        Icon(
                            Icons.Rounded.Contrast,
                            contentDescription = stringResource(R.string.touch_toggle_amoled),
                            tint = if (amoledBlack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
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
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.powertools_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.powertools_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live Sparkline Hero Card
            item {
                PowerToolsHeroCard(
                    metrics = metrics,
                    preset = activePreset,
                    cpuHistory = cpuHistory,
                    gpuHistory = gpuHistory,
                )
            }

            // 5-tab bar
            item {
                SegmentedTabBar(
                    tabs = listOf("Monitor", "CPU", "GPU", "Mem", "I/O"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            when (selectedTab) {
                // ---------------- TAB 0: LIVE MONITOR & PRESETS ----------------
                0 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.powertools_presets_title),
                            subtitle = stringResource(R.string.powertools_presets_summary),
                            icon = Icons.Rounded.AutoAwesome,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    PowerToolsManager.PRESET_STOCK to "Stock",
                                    PowerToolsManager.PRESET_BATTERY to "Battery",
                                    PowerToolsManager.PRESET_BALANCED to "Balanced",
                                    PowerToolsManager.PRESET_PERFORMANCE to "Performance",
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = activePreset == key,
                                        onClick = {
                                            activePreset = key
                                            PowerToolsManager.applyPreset(context, key)
                                            refreshMetrics()
                                        },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSwitchRow(
                                title = stringResource(R.string.powertools_apply_boot_title),
                                summary = stringResource(R.string.powertools_apply_boot_summary),
                                checked = applyOnBoot,
                                onCheckedChange = {
                                    applyOnBoot = it
                                    prefs.edit().putBoolean(PowerToolsManager.PREF_APPLY_ON_BOOT, it).apply()
                                },
                            )
                            TouchSwitchRow(
                                title = stringResource(R.string.powertools_auto_battery_title),
                                summary = stringResource(R.string.powertools_auto_battery_summary, autoBatteryLevel),
                                checked = autoBattery,
                                icon = Icons.Rounded.BatterySaver,
                                onCheckedChange = {
                                    autoBattery = it
                                    prefs.edit().putBoolean(PowerToolsManager.PREF_AUTO_BATTERY, it).apply()
                                    PowerToolsAutoBatteryService.syncService(context)
                                },
                            )
                            if (autoBattery) {
                                TouchSliderRow(
                                    title = "Trigger threshold",
                                    summary = "Switch to Battery preset at or below $autoBatteryLevel%",
                                    value = autoBatteryLevel,
                                    min = 5,
                                    max = 50,
                                    defaultValue = 20,
                                    onValueChange = {
                                        autoBatteryLevel = it
                                        prefs.edit().putInt(PowerToolsManager.PREF_AUTO_BATTERY_LEVEL, it).apply()
                                    },
                                )
                            }
                        }
                    }

                    // Live CPU / GPU / RAM Gauges
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.powertools_live_gauges_title),
                            subtitle = stringResource(R.string.powertools_live_gauges_summary),
                            icon = Icons.Rounded.Speed,
                        ) {
                            ClockBar("Little (policy0)", metrics.littleMhz, metrics.littleMaxMhz, Color(0xFF4FC3F7))
                            ClockBar("Big (policy4)", metrics.bigMhz, metrics.bigMaxMhz, Color(0xFF66BB6A))
                            ClockBar("Prime (policy7)", metrics.primeMhz, metrics.primeMaxMhz, Color(0xFFFFA726))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            ClockBar("Adreno 650 GPU", metrics.gpuMhz, metrics.gpuMaxMhz, Color(0xFFAB47BC), "${metrics.gpuBusyPct}%")
                            MemoryBar("RAM", metrics.ramUsedMb, metrics.ramTotalMb, Color(0xFF26C6DA))
                            if (metrics.zramTotalMb > 0) {
                                MemoryBar("ZRAM", metrics.zramUsedMb, metrics.zramTotalMb, Color(0xFF5C6BC0))
                            }
                        }
                    }

                    // Floating Live Monitor HUD Overlay Card
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.powertools_hud_title),
                            subtitle = stringResource(R.string.powertools_hud_summary),
                            icon = Icons.Rounded.PictureInPictureAlt,
                        ) {
                            if (!canOverlay) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Overlay permission required",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                val i = Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}"),
                                                )
                                                context.startActivity(i)
                                            }
                                        ) {
                                            Text("Grant")
                                        }
                                    }
                                }
                            }
                            TouchSwitchRow(
                                title = stringResource(R.string.powertools_hud_enable),
                                summary = stringResource(R.string.powertools_hud_enable_summary),
                                checked = hudEnabled && canOverlay,
                                enabled = canOverlay,
                                onCheckedChange = { enabled ->
                                    hudEnabled = enabled
                                    prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_ENABLED, enabled).apply()
                                    PowerToolsLiveMonitorService.syncService(context)
                                },
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = hudShowCpu,
                                    onClick = {
                                        hudShowCpu = !hudShowCpu
                                        prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_SHOW_CPU, hudShowCpu).apply()
                                    },
                                    label = { Text("CPU") },
                                )
                                FilterChip(
                                    selected = hudShowGpu,
                                    onClick = {
                                        hudShowGpu = !hudShowGpu
                                        prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_SHOW_GPU, hudShowGpu).apply()
                                    },
                                    label = { Text("GPU") },
                                )
                                FilterChip(
                                    selected = hudShowTemp,
                                    onClick = {
                                        hudShowTemp = !hudShowTemp
                                        prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_SHOW_TEMP, hudShowTemp).apply()
                                    },
                                    label = { Text("Temp") },
                                )
                                FilterChip(
                                    selected = hudShowPower,
                                    onClick = {
                                        hudShowPower = !hudShowPower
                                        prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_SHOW_POWER, hudShowPower).apply()
                                    },
                                    label = { Text("Power") },
                                )
                                FilterChip(
                                    selected = hudShowRam,
                                    onClick = {
                                        hudShowRam = !hudShowRam
                                        prefs.edit().putBoolean(PowerToolsManager.PREF_HUD_SHOW_RAM, hudShowRam).apply()
                                    },
                                    label = { Text("RAM") },
                                )
                            }
                        }
                    }
                }

                // ---------------- TAB 1: CPU ----------------
                1 -> {
                    item {
                        TouchSectionCard(
                            title = "schedutil Tuning",
                            subtitle = "Rate-limit response profile for SM8250 4.19 kernel",
                            icon = Icons.Rounded.Tune,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("battery" to "Battery", "default" to "Default", "responsive" to "Responsive").forEach { (k, label) ->
                                    FilterChip(
                                        selected = schedutilProfile == k,
                                        onClick = {
                                            schedutilProfile = k
                                            PowerToolsManager.setSchedutilProfile(context, k)
                                        },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }
                    item {
                        ClusterCard("Little Cluster (policy0)", littleGov, cpuGovs, littleFreqs) { gov, maxKhz ->
                            littleGov = gov
                            PowerToolsManager.setCpuCluster("little", null, maxKhz, gov)
                        }
                    }
                    item {
                        ClusterCard("Big Cluster (policy4)", bigGov, cpuGovs, bigFreqs) { gov, maxKhz ->
                            bigGov = gov
                            PowerToolsManager.setCpuCluster("big", null, maxKhz, gov)
                        }
                    }
                    item {
                        ClusterCard("Prime Cluster (policy7)", primeGov, cpuGovs, primeFreqs) { gov, maxKhz ->
                            primeGov = gov
                            PowerToolsManager.setCpuCluster("prime", null, maxKhz, gov)
                        }
                    }
                }

                // ---------------- TAB 2: GPU ----------------
                2 -> {
                    item {
                        TouchSectionCard(
                            title = "Adreno 650 GPU",
                            subtitle = "Live clock: ${metrics.gpuMhz} MHz  •  Load: ${metrics.gpuBusyPct}%",
                            icon = Icons.Rounded.DeveloperBoard,
                        ) {
                            Text("Governor", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                gpuGovs.forEach { gov ->
                                    FilterChip(
                                        selected = gpuGov == gov,
                                        onClick = {
                                            gpuGov = gov
                                            PowerToolsManager.setGpuGov(gov)
                                        },
                                        label = { Text(gov) },
                                    )
                                }
                            }
                            if (gpuFreqs.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                Text("Max frequency cap", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    gpuFreqs.forEach { hz ->
                                        val mhz = (hz / 1_000_000L).toInt()
                                        FilterChip(
                                            selected = false,
                                            onClick = { PowerToolsManager.setGpuMaxHz(hz) },
                                            label = { Text("$mhz MHz") },
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSliderRow(
                                title = "Idle timer",
                                summary = "Delay before GPU powers down (${gpuIdleTimer} ms)",
                                value = gpuIdleTimer,
                                min = 20,
                                max = 200,
                                defaultValue = 80,
                                onValueChange = {
                                    gpuIdleTimer = it
                                    PowerToolsManager.setGpuIdleTimer(context, it)
                                },
                            )
                            TouchSwitchRow(
                                title = "GPU thermal throttling",
                                summary = "Keep stock Adreno thermal protection active",
                                checked = gpuThrottling,
                                onCheckedChange = {
                                    gpuThrottling = it
                                    PowerToolsManager.setGpuFlag(context, PowerToolsManager.PREF_GPU_THROTTLING, "throttling", it)
                                },
                            )
                            TouchSwitchRow(
                                title = "Bus split",
                                summary = "Allow independent GPU memory bus scaling",
                                checked = gpuBusSplit,
                                onCheckedChange = {
                                    gpuBusSplit = it
                                    PowerToolsManager.setGpuFlag(context, PowerToolsManager.PREF_GPU_BUS_SPLIT, "bus_split", it)
                                },
                            )
                            TouchSwitchRow(
                                title = "Force no nap",
                                summary = "Keep GPU awake longer for lower frame spikes (uses more power)",
                                checked = gpuNoNap,
                                onCheckedChange = {
                                    gpuNoNap = it
                                    PowerToolsManager.setGpuFlag(context, PowerToolsManager.PREF_GPU_NO_NAP, "force_no_nap", it)
                                },
                            )
                        }
                    }
                }

                // ---------------- TAB 3: MEMORY (ZRAM & VM) ----------------
                3 -> {
                    item {
                        TouchSectionCard(
                            title = "ZRAM Swap",
                            subtitle = "Active: ${metrics.zramUsedMb} / ${metrics.zramTotalMb} MB  •  $zramAlgo",
                            icon = Icons.Rounded.Memory,
                        ) {
                            Text("Compression algorithm", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                zramAlgos.forEach { algo ->
                                    FilterChip(
                                        selected = zramAlgo == algo,
                                        onClick = { zramAlgo = algo },
                                        label = { Text(algo.uppercase(Locale.US)) },
                                    )
                                }
                            }
                            Text("Disk size", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(0 to "Off", 2048 to "2 GB", 3072 to "3 GB", 4096 to "4 GB", 6144 to "6 GB").forEach { (mb, label) ->
                                    FilterChip(
                                        selected = zramSizeMb == mb,
                                        onClick = { zramSizeMb = mb },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    PowerToolsManager.applyZram(context, zramSizeMb, zramAlgo)
                                    refreshMetrics()
                                }
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("  Apply ZRAM configuration")
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = "VM Tuning",
                            subtitle = "Fine-tune kernel virtual memory behavior",
                            icon = Icons.Rounded.Tune,
                        ) {
                            TouchSliderRow(
                                title = "Swappiness",
                                summary = "Prefer swapping vs reclaiming file cache",
                                value = swappiness,
                                min = 0,
                                max = 200,
                                defaultValue = 100,
                                onValueChange = {
                                    swappiness = it
                                    PowerToolsManager.setVmSwappiness(context, it)
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSliderRow(
                                title = "VFS cache pressure",
                                summary = "Tendency to reclaim inode/dentry caches",
                                value = vfsCache,
                                min = 10,
                                max = 500,
                                defaultValue = 100,
                                onValueChange = {
                                    vfsCache = it
                                    PowerToolsManager.setVmVfsCache(context, it)
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSliderRow(
                                title = "Page cluster",
                                summary = "Swap read-ahead pages (2^n; 0 is best for LZ4/ZSTD)",
                                value = pageCluster,
                                min = 0,
                                max = 3,
                                defaultValue = 0,
                                onValueChange = {
                                    pageCluster = it
                                    PowerToolsManager.setVmPageCluster(context, it)
                                },
                            )
                        }
                    }
                }

                // ---------------- TAB 4: I/O & NETWORK ----------------
                4 -> {
                    item {
                        TouchSectionCard(
                            title = "UFS Storage I/O",
                            subtitle = "Active: $ioSched  •  Read-ahead: $readAheadKb KB",
                            icon = Icons.Rounded.Storage,
                        ) {
                            Text("I/O Scheduler", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ioSchedulers.forEach { s ->
                                    FilterChip(
                                        selected = ioSched == s,
                                        onClick = {
                                            ioSched = s
                                            PowerToolsManager.setIoScheduler(context, s)
                                        },
                                        label = { Text(s) },
                                    )
                                }
                            }
                            Text("Read-ahead buffer", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(128, 256, 512, 1024, 2048).forEach { kb ->
                                    FilterChip(
                                        selected = readAheadKb == kb,
                                        onClick = {
                                            readAheadKb = kb
                                            PowerToolsManager.setIoReadAhead(context, kb)
                                        },
                                        label = { Text("$kb KB") },
                                    )
                                }
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = "Network Stack",
                            subtitle = "TCP congestion control: $tcpAlgo",
                            icon = Icons.Rounded.NetworkCheck,
                        ) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                tcpAlgos.forEach { a ->
                                    FilterChip(
                                        selected = tcpAlgo == a,
                                        onClick = {
                                            tcpAlgo = a
                                            PowerToolsManager.setTcpAlgorithm(context, a)
                                        },
                                        label = { Text(a.uppercase(Locale.US)) },
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSwitchRow(
                                title = "TCP Fast Open",
                                summary = "Reduce handshake latency on repeated connections",
                                checked = tcpFastOpen,
                                onCheckedChange = {
                                    tcpFastOpen = it
                                    PowerToolsManager.setTcpFastOpen(context, it)
                                },
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun PowerToolsHeroCard(
    metrics: PowerToolsManager.LiveMetrics,
    preset: String,
    cpuHistory: List<Int>,
    gpuHistory: List<Int>,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow
    val tempVal = metrics.boardTempC ?: metrics.batteryTempC

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = surfaceLow),
        border = BorderStroke(1.dp, primary.copy(alpha = 0.38f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.16f), surfaceLow))),
        ) {
            // Dual CPU/GPU sparklines
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val topY = h * 0.48f
                val botY = h * 0.88f
                fun drawSeries(data: List<Int>, color: Color) {
                    if (data.size < 2) return
                    val path = Path()
                    val step = w / 35f
                    val startX = w - (data.size - 1) * step
                    data.forEachIndexed { idx, pct ->
                        val x = startX + idx * step
                        val y = botY - (pct.coerceIn(0, 100) / 100f) * (botY - topY)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                }
                drawSeries(cpuHistory, primary.copy(alpha = 0.70f))
                drawSeries(gpuHistory, tertiary.copy(alpha = 0.65f))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TouchStatusPill(label = preset.replaceFirstChar { it.uppercase() }, active = true)
                    TouchStatusPill(
                        label = String.format(Locale.US, "%.1f°C", tempVal),
                        active = false,
                        warning = tempVal >= 45f,
                    )
                    TouchStatusPill(label = "GPU ${metrics.gpuBusyPct}%", active = false)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${metrics.littleMhz} / ${metrics.bigMhz} / ${metrics.primeMhz} MHz",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = String.format(Locale.US, "GPU %d MHz  •  %.1f W  •  RAM %d/%d MB", metrics.gpuMhz, metrics.watts, metrics.ramUsedMb, metrics.ramTotalMb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClockBar(label: String, curMhz: Int, maxMhz: Int, color: Color, suffix: String? = null) {
    val pct = if (maxMhz > 0) (curMhz.toFloat() / maxMhz.toFloat()).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "$curMhz / $maxMhz MHz" + (suffix?.let { "  •  $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
            )
        }
        LinearProgressIndicator(
            progress = { pct },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun MemoryBar(label: String, usedMb: Int, totalMb: Int, color: Color) {
    val pct = if (totalMb > 0) (usedMb.toFloat() / totalMb.toFloat()).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "$usedMb / $totalMb MB (${(pct * 100).toInt()}%)",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
            )
        }
        LinearProgressIndicator(
            progress = { pct },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun ClusterCard(
    title: String,
    currentGov: String,
    govs: List<String>,
    freqsKhz: List<Long>,
    onApply: (gov: String, maxKhz: Long?) -> Unit,
) {
    TouchSectionCard(title = title, icon = Icons.Rounded.DeveloperBoard) {
        Text("Governor", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            govs.forEach { g ->
                FilterChip(
                    selected = currentGov == g,
                    onClick = { onApply(g, null) },
                    label = { Text(g) },
                )
            }
        }
        if (freqsKhz.isNotEmpty()) {
            Text("Max frequency cap", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                freqsKhz.forEach { khz ->
                    FilterChip(
                        selected = false,
                        onClick = { onApply(currentGov, khz) },
                        label = { Text("${khz / 1000} MHz") },
                    )
                }
            }
        }
    }
}
