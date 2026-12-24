/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.resolution

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.settings.touch.TouchPrefs
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.theme.TouchControlTheme

class SmartResolutionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val bounds = windowManager.maximumWindowMetrics.bounds
        val nativeW = bounds.width().coerceAtLeast(1)
        val nativeH = bounds.height().coerceAtLeast(1)
        setContent {
            var amoledBlack by remember { mutableStateOf(TouchPrefs.isAmoledBlackEnabled(this)) }
            TouchControlTheme(amoledBlack = amoledBlack) {
                SmartResolutionScreen(
                    nativeW = nativeW,
                    nativeH = nativeH,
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

private data class ResAppEntry(
    val pkg: String,
    val label: String,
    val isGame: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartResolutionScreen(
    nativeW: Int,
    nativeH: Int,
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0=All, 1=Games, 2=Scaled
    var scaledMap by remember { mutableStateOf(SmartResolutionUtils.getScaledApps(context)) }
    var selectedApp by remember { mutableStateOf<ResAppEntry?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    // Exclude installed keyboard (IME) apps so users cannot accidentally downscale them
    val apps = remember {
        val pm = context.packageManager
        val imePackages = SmartResolutionUtils.getImePackages(context)
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val unique = linkedMapOf<String, ResAppEntry>()
        for (ri in pm.queryIntentActivities(mainIntent, 0)) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || pkg in unique || pkg in imePackages) continue
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg)
            val game = SmartResolutionUtils.isGame(context, appInfo, pkg)
            unique[pkg] = ResAppEntry(pkg = pkg, label = label, isGame = game)
        }
        unique.values.sortedWith(compareByDescending<ResAppEntry> { it.isGame }.thenBy { it.label.lowercase() })
    }

    val filtered = remember(apps, search, filterMode, scaledMap) {
        val q = search.trim().lowercase()
        apps.filter { entry ->
            val matchFilter = when (filterMode) {
                1 -> entry.isGame
                2 -> entry.pkg in scaledMap
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                entry.label.lowercase().contains(q) ||
                entry.pkg.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    fun formatRes(scale: String): String {
        val pct = scale.toIntOrNull() ?: 100
        return "${nativeW * pct / 100}×${nativeH * pct / 100}"
    }

    if (selectedApp != null) {
        val app = selectedApp!!
        val currentScale = scaledMap[app.pkg] ?: SmartResolutionUtils.SCALE_NATIVE
        AlertDialog(
            onDismissRequest = { selectedApp = null },
            icon = { Icon(Icons.Rounded.AspectRatio, contentDescription = null) },
            title = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Applies via AOSP PlatformCompat. The app and active keyboard will restart automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    SmartResolutionUtils.ALL_SCALES.forEach { scale ->
                        val selected = scale == currentScale
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val ok = SmartResolutionUtils.setAppScale(context, app.pkg, scale)
                                    if (ok) {
                                        scaledMap = SmartResolutionUtils.getScaledApps(context)
                                        Toast.makeText(
                                            context,
                                            "${app.label}: ${formatRes(scale)} ($scale%)",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Failed to update resolution scale",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    selectedApp = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = SmartResolutionUtils.getScaleLabel(scale),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = formatRes(scale),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = SmartResolutionUtils.getScaleDescription(scale),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedApp = null }) { Text("Close") }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            title = { Text("Reset all apps to native?") },
            text = { Text("Restores all ${scaledMap.size} downscaled app(s) back to 100% ($nativeW×$nativeH) and restarts them.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        val count = SmartResolutionUtils.resetAll(context)
                        scaledMap = SmartResolutionUtils.getScaledApps(context)
                        Toast.makeText(context, "Reset $count app(s) to native", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("Reset all") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Smart Resolution") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (scaledMap.isNotEmpty()) {
                        IconButton(onClick = { showResetDialog = true }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset all")
                        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val primary = MaterialTheme.colorScheme.primary
                val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = surfaceLow),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.35f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.16f), surfaceLow)))
                            .padding(20.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TouchStatusPill(label = "$nativeW×$nativeH Native", active = true)
                                TouchStatusPill(label = "${scaledMap.size} Scaled", active = scaledMap.isNotEmpty())
                            }
                            Text(
                                text = "Per-app PlatformCompat downscaling",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "Lower rendering resolution for individual games or heavy apps to boost FPS, battery life, and thermals without affecting SystemUI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Keyboards (IMEs) are automatically excluded and refreshed when leaving scaled apps to prevent cropped layouts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search apps…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filterMode == 0,
                        onClick = { filterMode = 0 },
                        label = { Text("All (${apps.size})") },
                    )
                    FilterChip(
                        selected = filterMode == 1,
                        onClick = { filterMode = 1 },
                        leadingIcon = { Icon(Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Games (${apps.count { it.isGame }})") },
                    )
                    FilterChip(
                        selected = filterMode == 2,
                        onClick = { filterMode = 2 },
                        label = { Text("Scaled (${scaledMap.size})") },
                    )
                }
            }

            items(filtered, key = { it.pkg }) { entry ->
                val scale = scaledMap[entry.pkg] ?: SmartResolutionUtils.SCALE_NATIVE
                val isScaled = scale != SmartResolutionUtils.SCALE_NATIVE
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isScaled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedApp = entry },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.isGame) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                    ) {
                                        Text(
                                            text = "Game",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = entry.pkg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TouchStatusPill(
                            label = if (isScaled) "$scale% (${formatRes(scale)})" else "Native",
                            active = isScaled,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f))
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
