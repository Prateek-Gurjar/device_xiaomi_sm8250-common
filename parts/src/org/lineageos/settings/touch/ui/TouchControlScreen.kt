/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.settings.R
import org.lineageos.settings.touch.TouchControlCoordinator
import org.lineageos.settings.touch.TouchControlService
import org.lineageos.settings.touch.TouchFeatureManager
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.TouchProfile
import org.lineageos.settings.touch.TouchSamplingUtils
import org.lineageos.settings.touch.TouchTestActivity
import org.lineageos.settings.touch.ui.components.AppIconView
import org.lineageos.settings.touch.ui.components.SegmentedTabBar
import org.lineageos.settings.touch.ui.components.TouchActionTile
import org.lineageos.settings.touch.ui.components.TouchHeroWaveCard
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.components.expressiveBounce

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isGame: Boolean,
)

private data class DebugModeRow(
    val label: String,
    val mode: Int,
    val query: TouchFeatureManager.ModeQuery,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TouchControlScreen(
    initialTab: Int = 0,
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onOpenAppConfig: (packageName: String, label: String, isCustom: Boolean) -> Unit,
    onBack: () -> Unit,
    refreshNonce: Int = 0,
) {
    val context = LocalContext.current
    val pm = context.packageManager

    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var htsrSupported by remember { mutableStateOf(TouchSamplingUtils.isSupported()) }
    var htsrWritable by remember { mutableStateOf(TouchSamplingUtils.isWritable()) }
    var htsrGlobal by remember { mutableStateOf(TouchPrefs.isHtsrGlobalEnabled(context)) }
    var htsrAuto by remember { mutableStateOf(TouchPrefs.isHtsrAutoEnabled(context)) }
    var htsrApps by remember { mutableStateOf(TouchPrefs.getHtsrAutoApps(context)) }
    var htsrNodeRaw by remember { mutableStateOf("—") }

    var halAvailable by remember { mutableStateOf(TouchFeatureManager.isAvailable()) }
    var gameModeAuto by remember { mutableStateOf(TouchPrefs.isGameModeAutoEnabled(context)) }
    var gyroBoost by remember { mutableStateOf(TouchPrefs.isGyroBoostEnabled(context)) }
    var customPackages by remember { mutableStateOf(TouchPrefs.getCustomPackages(context)) }
    var profilesMap by remember { mutableStateOf<Map<String, TouchProfile>>(emptyMap()) }

    val allApps = remember { mutableStateListOf<InstalledAppEntry>() }
    var appsLoaded by remember { mutableStateOf(false) }
    var htsrSearch by remember { mutableStateOf("") }
    var showAppPicker by remember { mutableStateOf(false) }
    var pickerSearch by remember { mutableStateOf("") }

    val debugRows = remember { mutableStateListOf<DebugModeRow>() }
    var debugLoading by remember { mutableStateOf(false) }

    fun reloadState() {
        htsrSupported = TouchSamplingUtils.isSupported()
        htsrWritable = TouchSamplingUtils.isWritable()
        htsrGlobal = TouchPrefs.isHtsrGlobalEnabled(context)
        htsrAuto = TouchPrefs.isHtsrAutoEnabled(context)
        htsrApps = TouchPrefs.getHtsrAutoApps(context)
        htsrNodeRaw = if (htsrSupported) TouchSamplingUtils.readHardwareRaw() else "missing"
        halAvailable = TouchFeatureManager.isAvailable()
        gameModeAuto = TouchPrefs.isGameModeAutoEnabled(context)
        customPackages = TouchPrefs.getCustomPackages(context)

        val map = mutableMapOf<String, TouchProfile>()
        allApps.forEach { entry ->
            if (TouchPrefs.hasConfiguredProfile(context, entry.packageName)) {
                map[entry.packageName] = TouchPrefs.getProfile(context, entry.packageName)
            }
        }
        customPackages.forEach { pkg ->
            if (TouchPrefs.hasConfiguredProfile(context, pkg)) {
                map[pkg] = TouchPrefs.getProfile(context, pkg)
            }
        }
        profilesMap = map
    }

    fun refreshDebug() {
        debugLoading = true
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val htsrRaw = if (TouchSamplingUtils.isSupported()) {
                TouchSamplingUtils.readHardwareRaw()
            } else {
                "missing"
            }
            val halOk = TouchFeatureManager.isAvailable()
            val rows = if (halOk) {
                TouchFeatureManager.DEBUG_MODES.map { (name, mode) ->
                    DebugModeRow(name, mode, TouchFeatureManager.queryMode(mode))
                }
            } else {
                emptyList()
            }
            mainHandler.post {
                htsrNodeRaw = htsrRaw
                halAvailable = halOk
                debugRows.clear()
                debugRows.addAll(rows)
                debugLoading = false
            }
        }.start()
    }

    // Load installed apps off the main thread
    LaunchedEffect(Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val installed = runCatching {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
            }.getOrDefault(emptyList())

            val entries = installed
                .filter { info ->
                    val hasLaunch = pm.getLaunchIntentForPackage(info.packageName) != null
                    hasLaunch || info.category == ApplicationInfo.CATEGORY_GAME ||
                        info.packageName in TouchPrefs.getCustomPackages(context)
                }
                .map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrDefault(info.packageName)
                    val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                    InstalledAppEntry(
                        packageName = info.packageName,
                        label = label,
                        icon = icon,
                        isGame = info.category == ApplicationInfo.CATEGORY_GAME,
                    )
                }
                .sortedWith(compareByDescending<InstalledAppEntry> { it.isGame }.thenBy { it.label.lowercase() })

            mainHandler.post {
                allApps.clear()
                allApps.addAll(entries)
                appsLoaded = true
                reloadState()
            }
        }.start()
    }

    LaunchedEffect(refreshNonce) {
        reloadState()
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2 && debugRows.isEmpty()) {
            refreshDebug()
        }
    }

    fun syncNow() {
        TouchControlCoordinator.syncService(context)
        htsrNodeRaw = if (htsrSupported) TouchSamplingUtils.readHardwareRaw() else "missing"
    }

    if (showAppPicker) {
        val candidates = allApps.filter { app ->
            app.packageName !in customPackages && !app.isGame &&
                (pickerSearch.isBlank() ||
                    app.label.contains(pickerSearch.trim(), ignoreCase = true) ||
                    app.packageName.contains(pickerSearch.trim(), ignoreCase = true))
        }
        AlertDialog(
            onDismissRequest = {
                showAppPicker = false
                pickerSearch = ""
            },
            title = { Text(stringResource(R.string.touch_add_app_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pickerSearch,
                        onValueChange = { pickerSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.touch_search_apps)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        shape = RoundedCornerShape(16.dp),
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(candidates, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        TouchPrefs.addCustomPackage(context, app.packageName)
                                        customPackages = TouchPrefs.getCustomPackages(context)
                                        showAppPicker = false
                                        pickerSearch = ""
                                        onOpenAppConfig(app.packageName, app.label, true)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AppIconView(app.icon, app.label, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleSmall,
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
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAppPicker = false
                        pickerSearch = ""
                    }
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val effectiveHtsrActive = htsrSupported && (htsrGlobal || TouchControlCoordinator.isHtsrCurrentlyActive())
    val heroHtsrLabel = when {
        !htsrSupported -> "HTSR Unavailable"
        htsrGlobal -> "HTSR On"
        htsrAuto -> "HTSR Auto (${htsrApps.size})"
        else -> "HTSR Off"
    }
    val heroHalLabel = if (halAvailable) "TouchFeature Ready" else "HAL Unavailable"
    val heroStatusLine = when {
        !htsrSupported && !halAvailable -> stringResource(R.string.touch_nothing_supported)
        else -> TouchControlCoordinator.lastStatusSummary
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
                            text = stringResource(R.string.touch_hub_title),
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
                    IconButton(
                        onClick = {
                            context.startActivity(Intent(context, TouchTestActivity::class.java))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = stringResource(R.string.touch_test_title),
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
            // Large expressive heading
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touch_hub_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.touch_hub_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Animated Hero Card
            item {
                TouchHeroWaveCard(
                    htsrLabel = heroHtsrLabel,
                    htsrActive = effectiveHtsrActive,
                    htsrSupported = htsrSupported,
                    halLabel = heroHalLabel,
                    halAvailable = halAvailable,
                    statusLine = heroStatusLine,
                )
            }

            // Unified 3-tab Segmented Bar
            item {
                SegmentedTabBar(
                    tabs = listOf(
                        stringResource(R.string.touch_tab_htsr),
                        stringResource(R.string.touch_tab_gamemode),
                        stringResource(R.string.touch_tab_tools),
                    ),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            when (selectedTab) {
                // ---------------- TAB 0: HTSR ----------------
                0 -> {
                    if (!htsrSupported) {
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
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = stringResource(R.string.htsr_enable_summary_not_supported),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.htsr_title),
                            subtitle = stringResource(R.string.htsr_card_subtitle),
                            icon = Icons.Rounded.Bolt,
                        ) {
                            TouchSwitchRow(
                                title = stringResource(R.string.htsr_global_title),
                                summary = stringResource(R.string.htsr_global_summary),
                                checked = htsrGlobal,
                                enabled = htsrSupported,
                                onCheckedChange = { checked ->
                                    htsrGlobal = checked
                                    TouchPrefs.setHtsrGlobalEnabled(context, checked)
                                    syncNow()
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            TouchSwitchRow(
                                title = stringResource(R.string.htsr_auto_title),
                                summary = stringResource(R.string.htsr_auto_summary),
                                checked = htsrAuto,
                                enabled = htsrSupported && !htsrGlobal,
                                onCheckedChange = { checked ->
                                    htsrAuto = checked
                                    TouchPrefs.setHtsrAutoEnabled(context, checked)
                                    syncNow()
                                },
                            )
                        }
                    }

                    // Quick Action Cards
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TouchActionTile(
                                title = stringResource(R.string.touch_test_title),
                                subtitle = stringResource(R.string.touch_test_short_summary),
                                icon = Icons.Rounded.Speed,
                                onClick = {
                                    context.startActivity(Intent(context, TouchTestActivity::class.java))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TouchActionTile(
                                title = stringResource(R.string.touch_debug_title),
                                subtitle = stringResource(R.string.touch_debug_short_summary),
                                icon = Icons.Rounded.DeveloperBoard,
                                onClick = { selectedTab = 2 },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Info banner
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
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.htsr_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Per-app HTSR list
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.htsr_per_app_title),
                            subtitle = stringResource(R.string.htsr_per_app_summary),
                            icon = Icons.Rounded.TouchApp,
                        ) {
                            OutlinedTextField(
                                value = htsrSearch,
                                onValueChange = { htsrSearch = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.touch_search_apps)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (htsrSearch.isNotEmpty()) {
                                        IconButton(onClick = { htsrSearch = "" }) {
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
                        val filtered = allApps.filter { app ->
                            htsrSearch.isBlank() ||
                                app.label.contains(htsrSearch.trim(), ignoreCase = true) ||
                                app.packageName.contains(htsrSearch.trim(), ignoreCase = true)
                        }
                        items(filtered, key = { "htsr_${it.packageName}" }) { app ->
                            val enabledForApp = htsrApps.contains(app.packageName)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AppIconView(app.icon, app.label, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (app.isGame) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                                ) {
                                                    Text(
                                                        text = "GAME",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Switch(
                                        checked = enabledForApp,
                                        enabled = htsrSupported,
                                        onCheckedChange = { checked ->
                                            TouchPrefs.setHtsrAppEnabled(context, app.packageName, checked)
                                            htsrApps = TouchPrefs.getHtsrAutoApps(context)
                                            syncNow()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // ---------------- TAB 1: GAME MODE / TOUCHFEATURE ----------------
                1 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.touch_gamemode_section_title),
                            subtitle = stringResource(R.string.touch_gamemode_section_summary),
                            icon = Icons.Rounded.SportsEsports,
                        ) {
                            TouchSwitchRow(
                                title = stringResource(R.string.touch_gamemode_auto_title),
                                summary = stringResource(R.string.touch_gamemode_auto_summary),
                                checked = gameModeAuto,
                                enabled = halAvailable || htsrSupported,
                                onCheckedChange = { enabled ->
                                    gameModeAuto = enabled
                                    TouchPrefs.setGameModeAutoEnabled(context, enabled)
                                    syncNow()
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            TouchSwitchRow(
                                title = "High-rate gyro boost in games",
                                summary = "Keep gyroscope (400 Hz) & rotation vector (200 Hz) active while gaming",
                                checked = gyroBoost,
                                enabled = gameModeAuto,
                                onCheckedChange = { enabled ->
                                    gyroBoost = enabled
                                    TouchPrefs.setGyroBoostEnabled(context, enabled)
                                    syncNow()
                                },
                            )
                        }
                    }

                    // Detected Games
                    val games = allApps.filter { it.isGame && it.packageName !in customPackages }
                    item {
                        Text(
                            text = stringResource(R.string.touch_games_category),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (!appsLoaded) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (games.isEmpty()) {
                        item {
                            TouchSectionCard {
                                Text(
                                    text = stringResource(R.string.touch_no_games),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(games, key = { "game_${it.packageName}" }) { app ->
                            AppProfileRow(
                                app = app,
                                profile = profilesMap[app.packageName],
                                onClick = { onOpenAppConfig(app.packageName, app.label, false) },
                            )
                        }
                    }

                    // Custom Apps
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.touch_custom_category),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(onClick = { showAppPicker = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.touch_add_app_title))
                            }
                        }
                    }
                    val customEntries = customPackages.map { pkg ->
                        allApps.firstOrNull { it.packageName == pkg } ?: InstalledAppEntry(
                            packageName = pkg,
                            label = runCatching {
                                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                            }.getOrDefault(pkg),
                            icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull(),
                            isGame = false,
                        )
                    }.sortedBy { it.label.lowercase() }

                    if (customEntries.isEmpty()) {
                        item {
                            TouchSectionCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showAppPicker = true },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.touch_add_app_title),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = stringResource(R.string.touch_add_app_summary),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        items(customEntries, key = { "custom_${it.packageName}" }) { app ->
                            AppProfileRow(
                                app = app,
                                profile = profilesMap[app.packageName],
                                onClick = { onOpenAppConfig(app.packageName, app.label, true) },
                            )
                        }
                    }
                }

                // ---------------- TAB 2: TOOLS & DIAGNOSTICS ----------------
                2 -> {
                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.touch_test_title),
                            subtitle = stringResource(R.string.touch_test_summary),
                            icon = Icons.Rounded.Speed,
                        ) {
                            TouchActionTile(
                                title = stringResource(R.string.touch_open_tester),
                                subtitle = stringResource(R.string.touch_open_tester_summary),
                                icon = Icons.Rounded.Speed,
                                onClick = {
                                    context.startActivity(Intent(context, TouchTestActivity::class.java))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.touch_hw_status_title),
                            subtitle = stringResource(R.string.touch_hw_status_summary),
                            icon = Icons.Rounded.DeveloperBoard,
                            trailing = {
                                IconButton(onClick = { refreshDebug() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.touch_refresh),
                                    )
                                }
                            },
                        ) {
                            DiagnosticRow("HTSR sysfs node", TouchSamplingUtils.HTSR_FILE)
                            DiagnosticRow(
                                "Node state",
                                "exists=$htsrSupported  writable=$htsrWritable  raw=$htsrNodeRaw",
                            )
                            DiagnosticRow(
                                "ITouchFeature HAL",
                                if (halAvailable) "connected (V1.0)" else "unavailable",
                            )
                            DiagnosticRow(
                                "Foreground app",
                                TouchControlService.currentForegroundPackage ?: "—",
                            )
                            DiagnosticRow(
                                "Coordinator state",
                                TouchControlCoordinator.lastStatusSummary,
                            )
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.touch_debug_title),
                            subtitle = stringResource(R.string.touch_debug_summary),
                            icon = Icons.Rounded.Info,
                            trailing = {
                                IconButton(onClick = { refreshDebug() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.touch_refresh),
                                    )
                                }
                            },
                        ) {
                            AnimatedContent(
                                targetState = debugLoading,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "debug_modes_state",
                            ) { loading ->
                                if (loading) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                                    }
                                } else if (debugRows.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.touch_hal_unavailable_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        debugRows.forEachIndexed { idx, row ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                                )
                                            }
                                            val q = row.query
                                            val valuesStr = q.values?.joinToString(",", "[", "]") ?: "—"
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = "${row.label} (${row.mode})",
                                                        style = MaterialTheme.typography.titleSmall,
                                                    )
                                                    TouchStatusPill(
                                                        label = if (q.isValid) "cur=${q.cur ?: "—"}" else "N/A",
                                                        active = q.isValid,
                                                    )
                                                }
                                                Text(
                                                    text = "def=${q.def ?: "—"}  min=${q.min ?: "—"}  max=${q.max ?: "—"}  values=$valuesStr",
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
                        }
                    }

                    item {
                        TouchSectionCard(
                            title = stringResource(R.string.touch_reset_hw_title),
                            subtitle = stringResource(R.string.touch_reset_hw_summary),
                            icon = Icons.Rounded.RestartAlt,
                        ) {
                            TextButton(
                                onClick = {
                                    TouchControlCoordinator.resetHardwareState()
                                    refreshDebug()
                                }
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.touch_reset_hw_button))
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
private fun AppProfileRow(
    app: InstalledAppEntry,
    profile: TouchProfile?,
    onClick: () -> Unit,
) {
    val active = profile?.enabled == true
    val badgeText = when {
        profile == null || !profile.enabled -> "Default"
        profile.expertMode -> "Expert ${profile.expertPreset}"
        profile.boostHtsr -> "Custom + HTSR"
        else -> "Custom"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .expressiveBounce(0.98f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconView(app.icon, app.label, size = 42.dp)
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
            TouchStatusPill(label = badgeText, active = active)
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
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
