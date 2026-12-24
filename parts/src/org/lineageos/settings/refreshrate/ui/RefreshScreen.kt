/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.refreshrate.ui

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.settings.R
import org.lineageos.settings.refreshrate.RefreshUtils
import org.lineageos.settings.touch.ui.components.AppIconView
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchSwitchRow
import org.lineageos.settings.touch.ui.components.expressiveBounce

private data class RefreshAppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isGame: Boolean,
    val rate: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val refreshUtils = remember { RefreshUtils(context) }
    val supportedRates = remember { refreshUtils.supportedRefreshRates }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var enabled by remember { mutableStateOf(refreshUtils.isEnabled) }
    val apps = remember { mutableStateListOf<RefreshAppEntry>() }
    var loaded by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0=All, 1=Custom, 2=Games
    var pickingApp by remember { mutableStateOf<RefreshAppEntry?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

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
                        refreshUtils.getRateForPackage(info.packageName) != RefreshUtils.RATE_DEFAULT
                }
                .map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                    val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                    @Suppress("DEPRECATION")
                    val isGame = info.category == ApplicationInfo.CATEGORY_GAME ||
                        (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                    RefreshAppEntry(info.packageName, label, icon, isGame, refreshUtils.getRateForPackage(info.packageName))
                }
                .sortedWith(
                    compareByDescending<RefreshAppEntry> { it.rate != RefreshUtils.RATE_DEFAULT }
                        .thenByDescending { it.isGame }
                        .thenBy { it.label.lowercase() }
                )
            mainHandler.post {
                apps.clear()
                apps.addAll(entries)
                loaded = true
            }
        }.start()
    }

    LaunchedEffect(Unit) { loadApps() }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset refresh rate rules") },
            text = { Text("Clear all per-app refresh rate overrides and return to your system setting?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        refreshUtils.resetAllOverrides()
                        loadApps()
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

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
                        Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RateOptionRow("System default", "Follow display refresh rate setting", app.rate == RefreshUtils.RATE_DEFAULT) {
                        refreshUtils.setRateForPackage(app.packageName, RefreshUtils.RATE_DEFAULT)
                        val idx = apps.indexOfFirst { it.packageName == app.packageName }
                        if (idx != -1) apps[idx] = app.copy(rate = RefreshUtils.RATE_DEFAULT)
                        pickingApp = null
                    }
                    supportedRates.forEach { hz ->
                        val desc = if (hz >= 120) "Ultra-smooth motion" else "Balanced power efficiency"
                        RateOptionRow("$hz Hz", desc, app.rate == hz) {
                            refreshUtils.setRateForPackage(app.packageName, hz)
                            val idx = apps.indexOfFirst { it.packageName == app.packageName }
                            if (idx != -1) apps[idx] = app.copy(rate = hz)
                            pickingApp = null
                        }
                    }
                    RateOptionRow(
                        "Landscape ${refreshUtils.maxSupportedRate} Hz",
                        "60 Hz in portrait, ${refreshUtils.maxSupportedRate} Hz in landscape",
                        app.rate == RefreshUtils.RATE_LANDSCAPE_MAX,
                    ) {
                        refreshUtils.setRateForPackage(app.packageName, RefreshUtils.RATE_LANDSCAPE_MAX)
                        val idx = apps.indexOfFirst { it.packageName == app.packageName }
                        if (idx != -1) apps[idx] = app.copy(rate = RefreshUtils.RATE_LANDSCAPE_MAX)
                        pickingApp = null
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingApp = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    val customCount = apps.count { it.rate != RefreshUtils.RATE_DEFAULT }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(visible = showCollapsedTitle, enter = fadeIn(), exit = fadeOut()) {
                        Text(stringResource(R.string.refresh_title), style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.touch_back))
                    }
                },
                actions = {
                    if (customCount > 0) {
                        IconButton(onClick = { showResetDialog = true }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset all")
                        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(R.string.refresh_title), style = MaterialTheme.typography.displaySmall)
                    Text(
                        "Supported modes: ${supportedRates.joinToString(" • ") { "${it} Hz" }}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                TouchSectionCard(
                    title = "Per-app Refresh Rate",
                    subtitle = "$customCount custom rules configured",
                    icon = Icons.Rounded.Speed,
                ) {
                    TouchSwitchRow(
                        title = "Enable per-app overrides",
                        summary = "Automatically switch display Hz when opening chosen apps",
                        checked = enabled,
                        onCheckedChange = {
                            enabled = it
                            refreshUtils.isEnabled = it
                        },
                    )
                }
            }

            item {
                TouchSectionCard {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.touch_search_apps)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                IconButton(onClick = { search = "" }) {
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
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("All", "Custom ($customCount)", "Games").forEachIndexed { idx, label ->
                            FilterChip(selected = filterMode == idx, onClick = { filterMode = idx }, label = { Text(label) })
                        }
                    }
                }
            }

            if (!loaded) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                val filtered = apps.filter { app ->
                    val okFilter = when (filterMode) {
                        1 -> app.rate != RefreshUtils.RATE_DEFAULT
                        2 -> app.isGame
                        else -> true
                    }
                    val okSearch = search.isBlank() ||
                        app.label.contains(search.trim(), ignoreCase = true) ||
                        app.packageName.contains(search.trim(), ignoreCase = true)
                    okFilter && okSearch
                }
                items(filtered, key = { it.packageName }) { app ->
                    val isCustom = app.rate != RefreshUtils.RATE_DEFAULT
                    val pillColor = when {
                        app.rate == RefreshUtils.RATE_LANDSCAPE_MAX -> Color(0xFFAB47BC)
                        app.rate >= 120 -> Color(0xFF4FC3F7)
                        app.rate > 0 -> Color(0xFF66BB6A)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val pillLabel = when {
                        app.rate == RefreshUtils.RATE_LANDSCAPE_MAX -> "Auto Land"
                        app.rate > 0 -> "${app.rate} Hz"
                        else -> "Default"
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressiveBounce(0.98f)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(enabled = enabled) { pickingApp = app },
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCustom) pillColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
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
                                Text(app.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isCustom) pillColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    pillLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = pillColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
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
private fun RateOptionRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}
