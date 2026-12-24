/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.battery.ui

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.lineageos.settings.R
import org.lineageos.settings.battery.BatteryHealthSnapshot
import org.lineageos.settings.battery.BatteryHealthUtils
import org.lineageos.settings.charge.ChargeActivity
import org.lineageos.settings.touch.ui.components.TouchSectionCard
import org.lineageos.settings.touch.ui.components.TouchStatusPill
import org.lineageos.settings.touch.ui.components.expressiveBounce

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryHealthScreen(
    amoledBlack: Boolean,
    onToggleAmoled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }

    var snap by remember { mutableStateOf(BatteryHealthUtils.readSnapshot(context)) }

    fun refresh() {
        Thread {
            val s = BatteryHealthUtils.readSnapshot(context)
            mainHandler.post { snap = s }
        }.start()
    }

    LaunchedEffect(Unit) {
        val ticker = object : Runnable {
            override fun run() {
                refresh()
                mainHandler.postDelayed(this, 2000L)
            }
        }
        mainHandler.post(ticker)
    }

    DisposableEffect(Unit) {
        onDispose { mainHandler.removeCallbacksAndMessages(null) }
    }

    val unavail = stringResource(R.string.battery_health_unavailable)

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
                            text = stringResource(R.string.battery_health_title),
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
                    IconButton(onClick = { refresh() }) {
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
                        text = stringResource(R.string.battery_health_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.battery_health_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Animated Health Hero Card
            item {
                BatteryHealthHeroCard(snap = snap)
            }

            // Health & Wear Card
            item {
                TouchSectionCard(
                    title = stringResource(R.string.battery_health_wear_title),
                    subtitle = stringResource(R.string.battery_health_wear_summary),
                    icon = Icons.Rounded.Favorite,
                ) {
                    if (snap.chargeFullMah > 0 && snap.chargeDesignMah > 0) {
                        val ratio = (snap.chargeFullMah.toFloat() / snap.chargeDesignMah.toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Full / Design Capacity", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${snap.chargeFullMah} / ${snap.chargeDesignMah} mAh",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                    StatRow(
                        "Fuel-gauge SOH (BQ27Z561)",
                        if (snap.hwSohPercent > 0) "${snap.hwSohPercent}%" else unavail,
                    )
                    StatRow(
                        "Estimated health",
                        if (snap.estimatedHealthPercent > 0) "${snap.estimatedHealthPercent}%" else unavail,
                    )
                    StatRow(
                        "Cycle count",
                        if (snap.cycleCount >= 0) "${snap.cycleCount} cycles" else unavail,
                    )
                    StatRow(
                        "Internal resistance",
                        if (snap.resistanceMohm > 0) "${snap.resistanceMohm} mΩ" else unavail,
                    )
                }
            }

            // Live Power Telemetry Card
            item {
                TouchSectionCard(
                    title = stringResource(R.string.battery_live_power_title),
                    subtitle = stringResource(R.string.battery_live_power_summary),
                    icon = Icons.Rounded.Bolt,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MiniMetricTile(
                            label = "Power",
                            value = if (snap.powerWatts > 0f) String.format(Locale.US, "%.1f W", snap.powerWatts) else "—",
                            modifier = Modifier.weight(1f),
                        )
                        MiniMetricTile(
                            label = "Current",
                            value = if (snap.currentMa != Int.MIN_VALUE) "${snap.currentMa} mA" else "—",
                            modifier = Modifier.weight(1f),
                        )
                        MiniMetricTile(
                            label = "Voltage",
                            value = if (snap.voltageVolts > 0f) String.format(Locale.US, "%.2f V", snap.voltageVolts) else "—",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    StatRow("Status", snap.statusLabel)
                    StatRow("Charger type", snap.chargerType)
                    StatRow("Temperature", String.format(Locale.US, "%.1f °C", snap.tempCelsius))
                    StatRow(
                        "Remaining charge",
                        if (snap.chargeCounterMah > 0) "${snap.chargeCounterMah} mAh" else unavail,
                    )
                    if (snap.timeToFullSec > 0) {
                        StatRow("Est. time to full", BatteryHealthUtils.formatDuration(snap.timeToFullSec))
                    } else if (snap.timeToEmptySec > 0) {
                        StatRow("Est. time remaining", BatteryHealthUtils.formatDuration(snap.timeToEmptySec))
                    }
                }
            }

            // Specs & Shortcut to Charging Control
            item {
                TouchSectionCard(
                    title = stringResource(R.string.battery_specs_title),
                    icon = Icons.Rounded.Info,
                ) {
                    StatRow("Technology", snap.technology)
                    StatRow("Health rating", snap.healthRating)
                    StatRow("Bypass charging", if (snap.bypassActive) "Active" else "Off")
                }
            }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveBounce(0.98f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable {
                            context.startActivity(Intent(context, ChargeActivity::class.java))
                        },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.charge_hub_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = stringResource(R.string.battery_open_charge_control),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun BatteryHealthHeroCard(snap: BatteryHealthSnapshot) {
    val pct = snap.bestHealthPercent
    val targetColor = when {
        pct >= 90 -> Color(0xFF4CAF50)
        pct >= 80 -> Color(0xFF26C6DA)
        pct >= 70 -> Color(0xFFFFA726)
        pct > 0 -> Color(0xFFEF5350)
        else -> MaterialTheme.colorScheme.primary
    }
    val accent by animateColorAsState(targetValue = targetColor, label = "health_color")
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = surfaceLow),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.20f), surfaceLow))),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val ring = 104.dp.toPx()
                val topLeft = Offset(size.width - ring - 24.dp.toPx(), (size.height - ring) / 2f)
                drawArc(
                    color = accent.copy(alpha = 0.18f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(ring, ring),
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round),
                )
                val sweep = if (pct > 0) (pct / 100f) * 360f else (snap.levelPercent / 100f) * 360f
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(ring, ring),
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
                    .size(104.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (pct > 0) "$pct%" else "${snap.levelPercent}%",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (pct > 0) "HEALTH" else "LEVEL",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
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
                    TouchStatusPill(label = snap.healthRating, active = snap.healthRating == "Good")
                    TouchStatusPill(
                        label = String.format(Locale.US, "%.1f°C", snap.tempCelsius),
                        active = false,
                        warning = snap.tempCelsius >= 44f,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${snap.levelPercent}% • ${snap.statusLabel}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (snap.cycleCount >= 0) "${snap.cycleCount} charge cycles" else snap.chargerType,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
