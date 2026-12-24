/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Dynamically decrypts and parses Xiaomi's /vendor/etc/thermal-map.conf and
 * per-profile thermal-*.conf files (AES-128-CBC, key & IV = "thermalopenssl.h").
 *
 * Ensures POCO F4 (munch) and other SM8250 devices always use the exact sconfig
 * codes declared by their vendor blobs instead of guessing hardcoded integers.
 */
object ThermalMapResolver {

    private const val TAG = "ThermalMapResolver"
    private const val VENDOR_ETC = "/vendor/etc"
    private const val SCONFIG_PATH = "/sys/class/thermal/thermal_message/sconfig"
    private const val BOARD_TEMP_PATH = "/sys/class/thermal/thermal_message/board_sensor_temp"
    private const val CPUFREQ_DIR = "/sys/devices/system/cpu/cpufreq"
    private const val CIPHER_TRANSFORM = "AES/CBC/PKCS5Padding"
    private val KEY_BYTES = "thermalopenssl.h".toByteArray(StandardCharsets.UTF_8)
    private val ENTRY_PATTERN = Pattern.compile("^\\[(\\d+):([^\\]]+)\\]$")

    private val GPU_FREQS_PATHS = listOf(
        "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies",
        "/sys/class/kgsl/kgsl-3d0/devfreq/available_frequencies",
    )

    data class ThermalStep(val tempC: String, val value: String)

    data class CpuClusterLimit(
        val policyId: Int,
        val maxMhz: Int,
        val steps: List<ThermalStep>,
    )

    data class ThermalProfileDetails(
        val configFile: String,
        val sconfigCode: String,
        val sensor: String,
        val cpuClusters: List<CpuClusterLimit>,
        val gpuSteps: List<ThermalStep>,
        val hotplugLimits: List<ThermalStep>,
        val brightnessSteps: List<ThermalStep>,
        val hbmDisableTemp: String?,
        val wiredChargeRange: String?,
        val wirelessChargeRange: String?,
        val modemLimitTemp: String?,
        val rawSectionCount: Int,
    )

    @Volatile
    private var initialized = false

    private var mapEntries: Map<Int, String> = emptyMap()
    private var resolvedCodes: Map<Int, String?> = emptyMap()
    private val detailsCache = ConcurrentHashMap<String, ThermalProfileDetails>()
    private var cachedGpuFreqsMhz: IntArray? = null
    private var cachedCpuMaxMhz: Map<Int, Int>? = null

    @JvmStatic
    @Synchronized
    fun ensureLoaded() {
        if (initialized) return
        initialized = true
        mapEntries = loadThermalMap()
        val codes = mutableMapOf<Int, String?>()

        // Core modes (with safe SM8250 fallbacks when thermal-map.conf is unavailable)
        codes[ThermalUtils.STATE_DEFAULT] = resolveCode("0", listOf("normal"), allowVideoChat = false)
        codes[ThermalUtils.STATE_BENCHMARK] = resolveCode("10", listOf("nolimits", "benchmark"), allowVideoChat = false)
        codes[ThermalUtils.STATE_BROWSER] = resolveCode("11", listOf("class0", "browser"), allowVideoChat = false)
        codes[ThermalUtils.STATE_CAMERA] = resolveCode("12", listOf("camera"), allowVideoChat = false)
        codes[ThermalUtils.STATE_DIALER] = resolveCode("8", listOf("phone", "incall", "dialer"), allowVideoChat = false)
        codes[ThermalUtils.STATE_GAMING] = resolveCode("9", listOf("mgame", "game"), allowVideoChat = false)
        codes[ThermalUtils.STATE_STREAMING] = resolveCode("14", listOf("youtube", "stream", "video"), allowVideoChat = false)

        // Extended modes auto-detected from POCO F4 (munch) vendor/etc/thermal-*.conf
        codes[ThermalUtils.STATE_HEAVY_GAMING] = resolveOptional(listOf("tgame"), allowVideoChat = false)
        codes[ThermalUtils.STATE_PERFORMANCE] = resolveOptional(listOf("hp-mgame", "hp-normal", "per-normal"), allowVideoChat = false)
        codes[ThermalUtils.STATE_NAVIGATION] = resolveOptional(listOf("navigation"), allowVideoChat = false)
        codes[ThermalUtils.STATE_VIDEO] = resolveOptional(listOf("-video.conf"), allowVideoChat = false)
        codes[ThermalUtils.STATE_VIDEO_CALL] = resolveOptional(listOf("videochat"), allowVideoChat = true)
        codes[ThermalUtils.STATE_4K_RECORDING] = resolveOptional(listOf("4k", "8k"), allowVideoChat = false)
        codes[ThermalUtils.STATE_COOL] = resolveOptional(listOf("huanji", "powersave", "lowpower"), allowVideoChat = false)

        resolvedCodes = codes
        Log.i(TAG, "Loaded ${mapEntries.size} entries from thermal-map.conf; resolved=$codes")
    }

    @JvmStatic
    fun getAllMapEntries(): Map<Int, String> {
        ensureLoaded()
        return mapEntries
    }

    @JvmStatic
    fun getCodeForState(state: Int): String {
        ensureLoaded()
        val fallback = resolvedCodes[ThermalUtils.STATE_DEFAULT] ?: "0"
        return resolvedCodes[state] ?: when (state) {
            ThermalUtils.STATE_HEAVY_GAMING -> resolvedCodes[ThermalUtils.STATE_GAMING] ?: fallback
            ThermalUtils.STATE_PERFORMANCE -> resolvedCodes[ThermalUtils.STATE_BENCHMARK] ?: fallback
            ThermalUtils.STATE_VIDEO -> resolvedCodes[ThermalUtils.STATE_STREAMING] ?: fallback
            ThermalUtils.STATE_4K_RECORDING -> resolvedCodes[ThermalUtils.STATE_CAMERA] ?: fallback
            else -> fallback
        }
    }

    @JvmStatic
    fun getConfigFileForState(state: Int): String? {
        ensureLoaded()
        val codeStr = resolvedCodes[state] ?: return null
        val code = codeStr.toIntOrNull() ?: return null
        return mapEntries[code]
    }

    @JvmStatic
    fun isProfileAvailable(state: Int): Boolean {
        ensureLoaded()
        return when (state) {
            ThermalUtils.STATE_DEFAULT,
            ThermalUtils.STATE_BENCHMARK,
            ThermalUtils.STATE_BROWSER,
            ThermalUtils.STATE_CAMERA,
            ThermalUtils.STATE_DIALER,
            ThermalUtils.STATE_GAMING,
            ThermalUtils.STATE_STREAMING -> true
            else -> resolvedCodes[state] != null
        }
    }

    @JvmStatic
    fun getAvailableStates(): List<Int> {
        ensureLoaded()
        return (0 until ThermalUtils.PROFILE_COUNT).filter { isProfileAvailable(it) }
    }

    @JvmStatic
    fun getDefaultCode(): String = getCodeForState(ThermalUtils.STATE_DEFAULT)

    @JvmStatic
    fun getScreenOffCoolCode(): String {
        ensureLoaded()
        return resolvedCodes[ThermalUtils.STATE_COOL]
            ?: resolveOptional(listOf("chg-only"), allowVideoChat = false)
            ?: getDefaultCode()
    }

    fun readCurrentSconfig(): String =
        readSmallSysfs(File(SCONFIG_PATH))?.trim() ?: "unavailable"

    fun isSconfigWritable(): Boolean {
        val f = File(SCONFIG_PATH)
        return f.exists() && f.canWrite()
    }

    fun readLiveTempCelsius(context: Context): Pair<String, String>? {
        val boardRaw = readSmallSysfs(File(BOARD_TEMP_PATH))?.trim()?.toLongOrNull()
        if (boardRaw != null && boardRaw > 0) {
            val c = if (boardRaw > 1000) boardRaw / 1000f else boardRaw.toFloat()
            if (c in 5f..110f) {
                return String.format(Locale.US, "%.1f°C", c) to "Board"
            }
        }
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        if (tenths > 0) {
            return String.format(Locale.US, "%.1f°C", tenths / 10f) to "Battery"
        }
        return null
    }

    fun getProfileDetails(state: Int): ThermalProfileDetails? {
        ensureLoaded()
        val codeStr = resolvedCodes[state] ?: return null
        val confName = getConfigFileForState(state) ?: return null
        detailsCache[confName]?.let { return it }
        val file = File(VENDOR_ETC, confName)
        if (!file.isFile || !file.canRead()) return null
        val parsed = runCatching { parseDetails(file, confName, codeStr) }
            .onFailure { Log.w(TAG, "Failed to parse $confName", it) }
            .getOrNull()
        if (parsed != null) detailsCache[confName] = parsed
        return parsed
    }

    private fun parseDetails(file: File, confName: String, code: String): ThermalProfileDetails {
        val text = readAndDecrypt(file)
        val lines = text.split(Regex("\\r?\\n"))
        val hwCpuMax = getCpuPolicyMaxMhz()
        val gpuFreqs = getGpuFreqsMhz()

        var sensorName = "VIRTUAL-SENSOR"
        val cpuSteps = sortedMapOf<Int, List<ThermalStep>>()
        var gpuSteps = emptyList<ThermalStep>()
        val hotplugSteps = mutableListOf<ThermalStep>()
        var brightnessSteps = emptyList<ThermalStep>()
        var hbmTemp: String? = null
        var wiredRange: String? = null
        var wirelessRange: String? = null
        var modemTemp: String? = null
        var sectionCount = 0

        val kv = mutableMapOf<String, String>()
        var inSection = false

        for (i in 0..lines.size) {
            val raw = if (i < lines.size) lines[i].trim() else ""
            val isHeader = i == lines.size || (raw.startsWith("[") && raw.endsWith("]"))
            if (isHeader) {
                if (inSection) {
                    sectionCount++
                    val sensor = kv["sensor"].orEmpty()
                    val device = kv["device"].orEmpty()
                    val trig = kv["trig"].orEmpty()
                    val target = kv["target"].orEmpty()
                    if (sensor.startsWith("VIRTUAL-SENSOR") && sensorName == "VIRTUAL-SENSOR") {
                        sensorName = sensor
                    }
                    if (sensor != "BAT_SOC" && trig.isNotEmpty() && target.isNotEmpty()) {
                        when {
                            device.startsWith("cpu") && device.length <= 5 &&
                                device.getOrNull(3)?.isDigit() == true -> {
                                val policyId = device.substring(3).toIntOrNull()
                                if (policyId != null) {
                                    val steps = parseMhzSteps(trig, target)
                                    if (steps.isNotEmpty()) cpuSteps[policyId] = steps
                                }
                            }
                            device == "gpu" -> gpuSteps = parseGpuSteps(trig, target, gpuFreqs)
                            device.contains("hotplug") -> {
                                firstTemp(trig)?.let { t -> hotplugSteps.add(ThermalStep(t, device)) }
                            }
                            device == "backlight-clone" || device == "lcd" || device == "backlight" -> {
                                val parsed = parseRawSteps(trig, target)
                                if (parsed.isNotEmpty()) brightnessSteps = parsed
                            }
                            device == "thermal-hbm-disabled" || device == "thermal_hbm_disabled" -> hbmTemp = firstTemp(trig)
                            device == "battery" -> wiredRange = tempRange(trig)
                            device == "wireless_charge" -> wirelessRange = tempRange(trig)
                            device == "modem_limit" -> modemTemp = firstTemp(trig)
                        }
                    }
                }
                kv.clear()
                inSection = i < lines.size
                continue
            }
            if (!inSection || raw.isEmpty() || raw.startsWith("#")) continue
            val parts = raw.split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) kv[parts[0].trim()] = parts[1].trim()
        }

        val clusters = cpuSteps.map { (policyId, steps) ->
            CpuClusterLimit(policyId, hwCpuMax[policyId] ?: 0, steps)
        }
        return ThermalProfileDetails(
            configFile = confName,
            sconfigCode = code,
            sensor = sensorName,
            cpuClusters = clusters,
            gpuSteps = gpuSteps,
            hotplugLimits = hotplugSteps,
            brightnessSteps = brightnessSteps,
            hbmDisableTemp = hbmTemp,
            wiredChargeRange = wiredRange,
            wirelessChargeRange = wirelessRange,
            modemLimitTemp = modemTemp,
            rawSectionCount = sectionCount,
        )
    }

    private fun parseRawSteps(trigStr: String, targetStr: String): List<ThermalStep> {
        val trigs = trigStr.split(Regex("\\s+"))
        val targets = targetStr.split(Regex("\\s+"))
        val count = minOf(trigs.size, targets.size)
        val out = mutableListOf<ThermalStep>()
        var lastVal: String? = null
        for (i in 0 until count) {
            val t = formatTemp(trigs[i]) ?: continue
            val v = targets[i].trim()
            if (v.isNotEmpty() && v != lastVal) {
                lastVal = v
                out.add(ThermalStep(t, v))
            }
        }
        return out
    }

    private fun parseMhzSteps(trigStr: String, targetStr: String): List<ThermalStep> {
        val trigs = trigStr.split(Regex("\\s+"))
        val targets = targetStr.split(Regex("\\s+"))
        val count = minOf(trigs.size, targets.size)
        val out = mutableListOf<ThermalStep>()
        var lastVal: String? = null
        for (i in 0 until count) {
            val t = formatTemp(trigs[i]) ?: continue
            val raw = targets[i].toIntOrNull() ?: continue
            val mhz = if (raw > 10000) raw / 1000 else raw
            val formatted = "${mhz} MHz"
            if (formatted != lastVal) {
                lastVal = formatted
                out.add(ThermalStep(t, formatted))
            }
        }
        return out
    }

    private fun parseGpuSteps(trigStr: String, targetStr: String, freqs: IntArray): List<ThermalStep> {
        val trigs = trigStr.split(Regex("\\s+"))
        val targets = targetStr.split(Regex("\\s+"))
        val count = minOf(trigs.size, targets.size)
        val out = mutableListOf<ThermalStep>()
        var lastVal: String? = null
        for (i in 0 until count) {
            val t = formatTemp(trigs[i]) ?: continue
            val lvl = targets[i].toIntOrNull() ?: continue
            val label = if (freqs.isNotEmpty() && lvl in freqs.indices) {
                "${freqs[lvl]} MHz (L$lvl)"
            } else {
                "Level $lvl"
            }
            if (label != lastVal) {
                lastVal = label
                out.add(ThermalStep(t, label))
            }
        }
        return out
    }

    private fun formatTemp(raw: String): String? {
        val v = raw.toLongOrNull() ?: return null
        val c = if (v >= 1000) v / 1000.0 else v.toDouble()
        return if (c == c.toLong().toDouble()) "${c.toLong()}°C" else String.format(Locale.US, "%.1f°C", c)
    }

    private fun firstTemp(trigStr: String): String? =
        trigStr.split(Regex("\\s+")).firstNotNullOfOrNull { formatTemp(it) }

    private fun tempRange(trigStr: String): String? {
        val temps = trigStr.split(Regex("\\s+")).mapNotNull { formatTemp(it) }
        if (temps.isEmpty()) return null
        return if (temps.size == 1) temps.first() else "${temps.first()} – ${temps.last()}"
    }

    private fun resolveCode(fallback: String, keywords: List<String>, allowVideoChat: Boolean): String =
        resolveOptional(keywords, allowVideoChat) ?: fallback

    private fun resolveOptional(keywords: List<String>, allowVideoChat: Boolean): String? {
        if (mapEntries.isEmpty()) return null
        findMatch(keywords, 30, allowVideoChat)?.let { return it }
        return findMatch(keywords, Int.MAX_VALUE, allowVideoChat)
    }

    private fun findMatch(keywords: List<String>, maxCodeExclusive: Int, allowVideoChat: Boolean): String? {
        for (kw in keywords) {
            for ((code, rawConf) in mapEntries) {
                if (code >= maxCodeExclusive) continue
                val conf = rawConf.lowercase(Locale.ROOT)
                if (conf.contains("unfold") || conf.contains("iec")) continue
                if (!allowVideoChat && conf.contains("videochat")) continue
                if (!File(VENDOR_ETC, rawConf).isFile) continue
                if (conf.contains(kw)) return code.toString()
            }
        }
        return null
    }

    private fun loadThermalMap(): Map<Int, String> {
        val mapFile = findThermalMapFile() ?: run {
            Log.w(TAG, "No thermal-map.conf found in $VENDOR_ETC")
            return emptyMap()
        }
        return runCatching {
            val text = readAndDecrypt(mapFile)
            val result = TreeMap<Int, String>()
            for (rawLine in text.split(Regex("\\r?\\n"))) {
                val m = ENTRY_PATTERN.matcher(rawLine.trim())
                if (m.matches()) {
                    val code = m.group(1)?.toIntOrNull() ?: continue
                    val conf = m.group(2)?.trim() ?: continue
                    result[code] = conf
                }
            }
            result
        }.onFailure { e ->
            Log.w(TAG, "Failed to parse ${mapFile.absolutePath}", e)
        }.getOrDefault(emptyMap())
    }

    private fun findThermalMapFile(): File? {
        val primary = File(VENDOR_ETC, "thermal-map.conf")
        if (primary.isFile && primary.canRead()) return primary
        val candidates = File(VENDOR_ETC).listFiles { _, name ->
            name.startsWith("thermal-") && name.endsWith("-map.conf") && !name.contains("region")
        }
        return candidates?.sortedBy { it.name }?.firstOrNull()
    }

    fun listAllVendorConfigs(): List<String> {
        val files = File(VENDOR_ETC).listFiles { _, name ->
            name.startsWith("thermal") && name.endsWith(".conf")
        } ?: return emptyList()
        return files.map { it.name }.sorted()
    }

    fun decryptVendorConfig(fileName: String): Pair<String, Boolean>? {
        if (!fileName.startsWith("thermal") || !fileName.endsWith(".conf") ||
            fileName.contains("/") || fileName.contains("..")
        ) {
            return null
        }
        val file = File(VENDOR_ETC, fileName)
        if (!file.isFile || !file.canRead()) return null
        return runCatching {
            val raw = file.readBytes()
            val plain = looksLikePlainText(raw)
            val content = if (plain) String(raw, StandardCharsets.UTF_8) else decryptBytes(raw)
            content to !plain
        }.getOrNull()
    }

    private fun decryptBytes(raw: ByteArray): String {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(KEY_BYTES, "AES"),
            IvParameterSpec(KEY_BYTES),
        )
        return String(cipher.doFinal(raw), StandardCharsets.UTF_8)
    }

    private fun readAndDecrypt(file: File): String {
        val raw = file.readBytes()
        if (looksLikePlainText(raw)) {
            return String(raw, StandardCharsets.UTF_8)
        }
        return decryptBytes(raw)
    }

    private fun looksLikePlainText(data: ByteArray): Boolean {
        if (data.isEmpty()) return true
        val checkLen = minOf(data.size, 256)
        for (i in 0 until checkLen) {
            val b = data[i].toInt() and 0xFF
            if (b != 0x09 && b != 0x0A && b != 0x0D && (b < 0x20 || b > 0x7E)) {
                return false
            }
        }
        return true
    }

    private fun getCpuPolicyMaxMhz(): Map<Int, Int> {
        cachedCpuMaxMhz?.let { return it }
        val map = sortedMapOf<Int, Int>()
        val policies = File(CPUFREQ_DIR).listFiles { f -> f.isDirectory && f.name.startsWith("policy") }
        policies?.forEach { dir ->
            val id = dir.name.removePrefix("policy").toIntOrNull() ?: return@forEach
            val khz = readSmallSysfs(File(dir, "cpuinfo_max_freq"))?.trim()?.toIntOrNull() ?: return@forEach
            map[id] = khz / 1000
        }
        cachedCpuMaxMhz = map
        return map
    }

    private fun getGpuFreqsMhz(): IntArray {
        cachedGpuFreqsMhz?.let { return it }
        for (path in GPU_FREQS_PATHS) {
            val raw = readSmallSysfs(File(path))?.trim() ?: continue
            val hz = raw.split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.filter { it > 0 }.sortedDescending()
            if (hz.isNotEmpty()) {
                val arr = hz.map { freq ->
                    when {
                        freq >= 1_000_000L -> (freq / 1_000_000L).toInt()
                        freq >= 1000L -> (freq / 1000L).toInt()
                        else -> freq.toInt()
                    }
                }.toIntArray()
                cachedGpuFreqsMhz = arr
                return arr
            }
        }
        return IntArray(0).also { cachedGpuFreqsMhz = it }
    }

    private fun readSmallSysfs(file: File): String? {
        if (!file.isFile || !file.canRead()) return null
        return runCatching {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(4096)
                val n = fis.read(buf)
                if (n > 0) String(buf, 0, n, StandardCharsets.UTF_8) else null
            }
        }.getOrNull()
    }
}
