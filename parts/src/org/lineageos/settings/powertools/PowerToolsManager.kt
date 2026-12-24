/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.powertools

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemProperties
import androidx.preference.PreferenceManager
import java.io.File
import java.util.Locale
import org.lineageos.settings.charge.ChargeController
import org.lineageos.settings.utils.FileUtils

/**
 * Hardware tuning and live telemetry manager adapted for POCO F4 (munch / SM8250 4.19).
 *
 * Uses root init property triggers (sys.parts.*) declared in rootdir/etc/init.xiaomi.rc
 * so XiaomiParts stays SELinux-clean without needing direct write access to CPU/GPU/ZRAM/procfs.
 */
object PowerToolsManager {

    // Cluster policy IDs on SM8250
    const val POLICY_LITTLE = 0
    const val POLICY_BIG = 4
    const val POLICY_PRIME = 7

    // Power presets
    const val PRESET_STOCK = "stock"
    const val PRESET_BATTERY = "battery"
    const val PRESET_BALANCED = "balanced"
    const val PRESET_PERFORMANCE = "performance"

    // SharedPreferences keys
    const val PREF_PRESET = "pt_preset"
    const val PREF_APPLY_ON_BOOT = "pt_apply_on_boot"
    const val PREF_AUTO_BATTERY = "pt_auto_battery"
    const val PREF_AUTO_BATTERY_LEVEL = "pt_auto_battery_level"

    const val PREF_HUD_ENABLED = "pt_hud_enabled"
    const val PREF_HUD_INTERVAL_MS = "pt_hud_interval_ms"
    const val PREF_HUD_SHOW_CPU = "pt_hud_show_cpu"
    const val PREF_HUD_SHOW_GPU = "pt_hud_show_gpu"
    const val PREF_HUD_SHOW_TEMP = "pt_hud_show_temp"
    const val PREF_HUD_SHOW_POWER = "pt_hud_show_power"
    const val PREF_HUD_SHOW_RAM = "pt_hud_show_ram"

    const val PREF_CPU_SCHEDUTIL_PROFILE = "pt_cpu_schedutil"
    const val PREF_GPU_IDLE_TIMER = "pt_gpu_idle_timer"
    const val PREF_GPU_THROTTLING = "pt_gpu_throttling"
    const val PREF_GPU_BUS_SPLIT = "pt_gpu_bus_split"
    const val PREF_GPU_NO_NAP = "pt_gpu_no_nap"

    const val PREF_ZRAM_SIZE_MB = "pt_zram_size_mb"
    const val PREF_ZRAM_ALGO = "pt_zram_algo"
    const val PREF_VM_SWAPPINESS = "pt_vm_swappiness"
    const val PREF_VM_VFS_CACHE = "pt_vm_vfs_cache"
    const val PREF_VM_PAGE_CLUSTER = "pt_vm_page_cluster"

    const val PREF_IO_SCHEDULER = "pt_io_scheduler"
    const val PREF_IO_READ_AHEAD = "pt_io_read_ahead"
    const val PREF_NET_TCP = "pt_net_tcp"
    const val PREF_NET_FASTOPEN = "pt_net_fastopen"

    // Sysfs paths
    private const val KGSL = "/sys/class/kgsl/kgsl-3d0"
    private const val GPU_AVAIL_FREQS = "$KGSL/gpu_available_frequencies"
    private const val GPU_AVAIL_GOVS = "$KGSL/devfreq/available_governors"
    private const val GPU_CUR_GOV = "$KGSL/devfreq/governor"
    private const val GPU_MIN_FREQ = "$KGSL/devfreq/min_freq"
    private const val GPU_MAX_FREQ = "$KGSL/devfreq/max_freq"
    private const val GPU_CUR_CLK = "$KGSL/gpuclk"
    private const val GPU_BUSY = "$KGSL/gpu_busy_percentage"
    private const val GPU_IDLE_TIMER = "$KGSL/idle_timer"

    private const val ZRAM_DISKSIZE = "/sys/block/zram0/disksize"
    private const val ZRAM_ALGO = "/sys/block/zram0/comp_algorithm"
    private const val ZRAM_MM_STAT = "/sys/block/zram0/mm_stat"
    private const val VM_SWAPPINESS = "/proc/sys/vm/swappiness"
    private const val VM_VFS = "/proc/sys/vm/vfs_cache_pressure"
    private const val VM_PAGE_CLUSTER = "/proc/sys/vm/page-cluster"

    private const val IO_SCHED = "/sys/block/sda/queue/scheduler"
    private const val IO_READ_AHEAD = "/sys/block/sda/queue/read_ahead_kb"
    private const val TCP_AVAIL = "/proc/sys/net/ipv4/tcp_available_congestion_control"
    private const val TCP_CUR = "/proc/sys/net/ipv4/tcp_congestion_control"
    private const val TCP_FASTOPEN = "/proc/sys/net/ipv4/tcp_fastopen"

    data class LiveMetrics(
        val littleMhz: Int,
        val littleMaxMhz: Int,
        val bigMhz: Int,
        val bigMaxMhz: Int,
        val primeMhz: Int,
        val primeMaxMhz: Int,
        val gpuMhz: Int,
        val gpuMaxMhz: Int,
        val gpuBusyPct: Int,
        val ramUsedMb: Int,
        val ramTotalMb: Int,
        val zramUsedMb: Int,
        val zramTotalMb: Int,
        val batteryTempC: Float,
        val boardTempC: Float?,
        val currentMa: Int,
        val watts: Float,
    )

    fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    private fun policyPath(cpu: Int, node: String) = "/sys/devices/system/cpu/cpufreq/policy$cpu/$node"

    fun getCpuFrequenciesKhz(policyCpu: Int): List<Long> {
        val raw = FileUtils.readOneLine(policyPath(policyCpu, "scaling_available_frequencies")) ?: return emptyList()
        return raw.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.filter { it > 0 }.distinct().sorted()
    }

    fun getCpuGovernors(policyCpu: Int): List<String> {
        val raw = FileUtils.readOneLine(policyPath(policyCpu, "scaling_available_governors")) ?: return emptyList()
        return raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
    }

    fun getCpuCurrentGov(policyCpu: Int): String =
        FileUtils.readOneLine(policyPath(policyCpu, "scaling_governor"))?.trim().orEmpty()

    fun getCpuMinKhz(policyCpu: Int): Long =
        FileUtils.readOneLine(policyPath(policyCpu, "scaling_min_freq"))?.trim()?.toLongOrNull() ?: 0L

    fun getCpuMaxKhz(policyCpu: Int): Long =
        FileUtils.readOneLine(policyPath(policyCpu, "scaling_max_freq"))?.trim()?.toLongOrNull() ?: 0L

    fun getCpuCurMhz(policyCpu: Int): Int {
        val khz = FileUtils.readOneLine(policyPath(policyCpu, "scaling_cur_freq"))?.trim()?.toLongOrNull() ?: return 0
        return (khz / 1000L).toInt()
    }

    fun getCpuInfoMaxMhz(policyCpu: Int): Int {
        val khz = FileUtils.readOneLine(policyPath(policyCpu, "cpuinfo_max_freq"))?.trim()?.toLongOrNull() ?: return 0
        return (khz / 1000L).toInt()
    }

    fun setCpuCluster(cluster: String, minKhz: Long?, maxKhz: Long?, gov: String?) {
        val prefix = "sys.parts.cpu.$cluster"
        minKhz?.let { runCatching { SystemProperties.set("$prefix.min_frequency", it.toString()) } }
        maxKhz?.let { runCatching { SystemProperties.set("$prefix.max_frequency", it.toString()) } }
        gov?.takeIf { it.isNotBlank() }?.let { runCatching { SystemProperties.set("$prefix.governor", it) } }
    }

    fun setSchedutilProfile(context: Context, profile: String) {
        prefs(context).edit().putString(PREF_CPU_SCHEDUTIL_PROFILE, profile).apply()
        runCatching { SystemProperties.set("sys.parts.cpu.schedutil_profile", profile) }
    }

    // GPU (Adreno 650)
    fun getGpuFrequenciesHz(): List<Long> {
        val raw = FileUtils.readOneLine(GPU_AVAIL_FREQS) ?: return emptyList()
        return raw.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.filter { it > 0 }.distinct().sorted()
    }

    fun getGpuGovernors(): List<String> {
        val raw = FileUtils.readOneLine(GPU_AVAIL_GOVS) ?: return emptyList()
        return raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
    }

    fun getGpuCurrentGov(): String = FileUtils.readOneLine(GPU_CUR_GOV)?.trim().orEmpty()
    fun getGpuMinHz(): Long = FileUtils.readOneLine(GPU_MIN_FREQ)?.trim()?.toLongOrNull() ?: 0L
    fun getGpuMaxHz(): Long = FileUtils.readOneLine(GPU_MAX_FREQ)?.trim()?.toLongOrNull() ?: 0L
    fun getGpuCurMhz(): Int {
        val hz = FileUtils.readOneLine(GPU_CUR_CLK)?.trim()?.toLongOrNull() ?: return 0
        return (if (hz >= 1_000_000L) hz / 1_000_000L else hz).toInt()
    }

    fun getGpuBusyPercent(): Int {
        val raw = FileUtils.readOneLine(GPU_BUSY)?.trim()?.replace("%", "")?.trim() ?: return 0
        return raw.toIntOrNull()?.coerceIn(0, 100) ?: 0
    }

    fun getGpuIdleTimer(): Int = FileUtils.readOneLine(GPU_IDLE_TIMER)?.trim()?.toIntOrNull() ?: 80

    fun setGpuMinHz(hz: Long) = runCatching { SystemProperties.set("sys.parts.gpu.min_frequency", hz.toString()) }
    fun setGpuMaxHz(hz: Long) = runCatching { SystemProperties.set("sys.parts.gpu.max_frequency", hz.toString()) }
    fun setGpuGov(gov: String) = runCatching { SystemProperties.set("sys.parts.gpu.governor", gov) }
    fun setGpuIdleTimer(context: Context, ms: Int) {
        prefs(context).edit().putInt(PREF_GPU_IDLE_TIMER, ms).apply()
        runCatching { SystemProperties.set("sys.parts.gpu.idle_timer", ms.toString()) }
    }

    fun setGpuFlag(context: Context, prefKey: String, propName: String, enabled: Boolean) {
        prefs(context).edit().putBoolean(prefKey, enabled).apply()
        runCatching { SystemProperties.set("sys.parts.gpu.$propName", if (enabled) "1" else "0") }
    }

    // ZRAM & VM
    fun getZramAlgorithms(): List<String> {
        val raw = FileUtils.readOneLine(ZRAM_ALGO) ?: return listOf("lz4", "zstd")
        val list = raw.trim().split(Regex("\\s+")).map { it.replace("[", "").replace("]", "") }.filter { it.isNotBlank() }
        return if (list.isEmpty()) listOf("lz4", "zstd") else list.distinct()
    }

    fun getCurrentZramAlgo(): String {
        val raw = FileUtils.readOneLine(ZRAM_ALGO) ?: return "lz4"
        val active = raw.trim().split(Regex("\\s+")).firstOrNull { it.startsWith("[") && it.endsWith("]") }
        return active?.removeSurrounding("[", "]") ?: "lz4"
    }

    fun getZramSizeMb(): Int {
        val bytes = FileUtils.readOneLine(ZRAM_DISKSIZE)?.trim()?.toLongOrNull() ?: return 0
        return (bytes / (1024L * 1024L)).toInt()
    }

    fun getZramUsedMb(): Int {
        val stat = FileUtils.readOneLine(ZRAM_MM_STAT)?.trim() ?: return 0
        val first = stat.split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: return 0
        return (first / (1024L * 1024L)).toInt()
    }

    fun applyZram(context: Context, sizeMb: Int, algo: String) {
        prefs(context).edit()
            .putInt(PREF_ZRAM_SIZE_MB, sizeMb)
            .putString(PREF_ZRAM_ALGO, algo)
            .apply()
        runCatching {
            SystemProperties.set("sys.parts.zram.size_mb", sizeMb.toString())
            SystemProperties.set("sys.parts.zram.algorithm", algo)
            SystemProperties.set("sys.parts.zram.apply", "1")
        }
    }

    fun getVmSwappiness(): Int = FileUtils.readOneLine(VM_SWAPPINESS)?.trim()?.toIntOrNull() ?: 100
    fun getVmVfsCache(): Int = FileUtils.readOneLine(VM_VFS)?.trim()?.toIntOrNull() ?: 100
    fun getVmPageCluster(): Int = FileUtils.readOneLine(VM_PAGE_CLUSTER)?.trim()?.toIntOrNull() ?: 0

    fun setVmSwappiness(context: Context, v: Int) {
        val clamped = v.coerceIn(0, 200)
        prefs(context).edit().putInt(PREF_VM_SWAPPINESS, clamped).apply()
        runCatching { SystemProperties.set("sys.parts.vm.swappiness", clamped.toString()) }
    }

    fun setVmVfsCache(context: Context, v: Int) {
        val clamped = v.coerceIn(10, 500)
        prefs(context).edit().putInt(PREF_VM_VFS_CACHE, clamped).apply()
        runCatching { SystemProperties.set("sys.parts.vm.vfs_cache_pressure", clamped.toString()) }
    }

    fun setVmPageCluster(context: Context, v: Int) {
        val clamped = v.coerceIn(0, 3)
        prefs(context).edit().putInt(PREF_VM_PAGE_CLUSTER, clamped).apply()
        runCatching { SystemProperties.set("sys.parts.vm.page_cluster", clamped.toString()) }
    }

    // I/O & Network
    fun getIoSchedulers(): List<String> {
        val raw = FileUtils.readOneLine(IO_SCHED) ?: return listOf("cfq", "noop")
        val list = raw.trim().split(Regex("\\s+")).map { it.replace("[", "").replace("]", "") }.filter { it.isNotBlank() }
        return if (list.isEmpty()) listOf("cfq") else list.distinct()
    }

    fun getCurrentIoScheduler(): String {
        val raw = FileUtils.readOneLine(IO_SCHED) ?: return "cfq"
        return raw.trim().split(Regex("\\s+"))
            .firstOrNull { it.startsWith("[") && it.endsWith("]") }
            ?.removeSurrounding("[", "]") ?: "cfq"
    }

    fun getIoReadAheadKb(): Int = FileUtils.readOneLine(IO_READ_AHEAD)?.trim()?.toIntOrNull() ?: 128

    fun setIoScheduler(context: Context, sched: String) {
        prefs(context).edit().putString(PREF_IO_SCHEDULER, sched).apply()
        runCatching { SystemProperties.set("sys.parts.io.scheduler", sched) }
    }

    fun setIoReadAhead(context: Context, kb: Int) {
        prefs(context).edit().putInt(PREF_IO_READ_AHEAD, kb).apply()
        runCatching { SystemProperties.set("sys.parts.io.read_ahead_kb", kb.toString()) }
    }

    fun getTcpAlgorithms(): List<String> {
        val raw = FileUtils.readOneLine(TCP_AVAIL) ?: return listOf("bbr", "roccet")
        return raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
    }

    fun getCurrentTcp(): String = FileUtils.readOneLine(TCP_CUR)?.trim().orEmpty()
    fun getTcpFastOpen(): Int = FileUtils.readOneLine(TCP_FASTOPEN)?.trim()?.toIntOrNull() ?: 1

    fun setTcpAlgorithm(context: Context, algo: String) {
        prefs(context).edit().putString(PREF_NET_TCP, algo).apply()
        runCatching { SystemProperties.set("sys.parts.net.tcp_congestion", algo) }
    }

    fun setTcpFastOpen(context: Context, enabled: Boolean) {
        val v = if (enabled) 3 else 0
        prefs(context).edit().putInt(PREF_NET_FASTOPEN, v).apply()
        runCatching { SystemProperties.set("sys.parts.net.tcp_fastopen", v.toString()) }
    }

    // One-tap Power Presets
    fun applyPreset(context: Context, preset: String) {
        prefs(context).edit().putString(PREF_PRESET, preset).apply()
        val little = getCpuFrequenciesKhz(POLICY_LITTLE)
        val big = getCpuFrequenciesKhz(POLICY_BIG)
        val prime = getCpuFrequenciesKhz(POLICY_PRIME)
        val gpu = getGpuFrequenciesHz()

        fun pick(list: List<Long>, pct: Int): Long? =
            if (list.isEmpty()) null else list[((list.size - 1) * pct / 100).coerceIn(0, list.lastIndex)]

        when (preset) {
            PRESET_BATTERY -> {
                setCpuCluster("little", pick(little, 0), pick(little, 75), "schedutil")
                setCpuCluster("big", pick(big, 0), pick(big, 65), "schedutil")
                setCpuCluster("prime", pick(prime, 0), pick(prime, 55), "schedutil")
                setSchedutilProfile(context, "battery")
                pick(gpu, 55)?.let { setGpuMaxHz(it) }
                setGpuIdleTimer(context, 40)
            }
            PRESET_PERFORMANCE -> {
                setCpuCluster("little", pick(little, 35), pick(little, 100), "schedutil")
                setCpuCluster("big", pick(big, 30), pick(big, 100), "schedutil")
                setCpuCluster("prime", pick(prime, 25), pick(prime, 100), "schedutil")
                setSchedutilProfile(context, "responsive")
                pick(gpu, 100)?.let { setGpuMaxHz(it) }
                setGpuIdleTimer(context, 120)
            }
            else -> { // stock / balanced
                setCpuCluster("little", pick(little, 0), pick(little, 100), "schedutil")
                setCpuCluster("big", pick(big, 0), pick(big, 100), "schedutil")
                setCpuCluster("prime", pick(prime, 0), pick(prime, 100), "schedutil")
                setSchedutilProfile(context, "default")
                pick(gpu, 0)?.let { setGpuMinHz(it) }
                pick(gpu, 100)?.let { setGpuMaxHz(it) }
                setGpuIdleTimer(context, 80)
            }
        }
    }

    @JvmStatic
    fun applyOnBoot(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(PREF_AUTO_BATTERY, false)) {
            PowerToolsAutoBatteryService.syncService(context)
        }
        if (p.getBoolean(PREF_HUD_ENABLED, false)) {
            PowerToolsLiveMonitorService.syncService(context)
        }
        if (p.getBoolean(PREF_APPLY_ON_BOOT, false)) {
            val preset = p.getString(PREF_PRESET, PRESET_BALANCED) ?: PRESET_BALANCED
            if (preset != PRESET_STOCK) applyPreset(context, preset)
        }
    }

    fun readLiveMetrics(context: Context): LiveMetrics {
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val ramTotal = (memInfo.totalMem / (1024L * 1024L)).toInt()
        val ramUsed = ((memInfo.totalMem - memInfo.availMem) / (1024L * 1024L)).toInt().coerceAtLeast(0)

        val gpuFreqs = getGpuFrequenciesHz()
        val gpuMaxMhz = gpuFreqs.lastOrNull()?.let { (it / 1_000_000L).toInt() } ?: 0

        val boardTemp = FileUtils.readOneLine("/sys/class/thermal/thermal_message/board_sensor_temp")
            ?.trim()?.toLongOrNull()?.let { if (it > 1000) it / 1000f else it.toFloat() }
            ?.takeIf { it in 5f..110f }

        val battTemp = ChargeController.readBatteryTempC(context)
        val bm = context.getSystemService(android.os.BatteryManager::class.java)
        val rawCur = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val ma = if (rawCur != Int.MIN_VALUE && kotlin.math.abs(rawCur) > 10_000) rawCur / 1000 else rawCur
        val watts = kotlin.math.abs(ma * 3.9f / 1000f)

        return LiveMetrics(
            littleMhz = getCpuCurMhz(POLICY_LITTLE),
            littleMaxMhz = getCpuInfoMaxMhz(POLICY_LITTLE),
            bigMhz = getCpuCurMhz(POLICY_BIG),
            bigMaxMhz = getCpuInfoMaxMhz(POLICY_BIG),
            primeMhz = getCpuCurMhz(POLICY_PRIME),
            primeMaxMhz = getCpuInfoMaxMhz(POLICY_PRIME),
            gpuMhz = getGpuCurMhz(),
            gpuMaxMhz = gpuMaxMhz,
            gpuBusyPct = getGpuBusyPercent(),
            ramUsedMb = ramUsed,
            ramTotalMb = ramTotal,
            zramUsedMb = getZramUsedMb(),
            zramTotalMb = getZramSizeMb(),
            batteryTempC = battTemp,
            boardTempC = boardTemp,
            currentMa = ma,
            watts = watts,
        )
    }
}
