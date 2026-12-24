/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Automatically classifies installed apps into the best matching Xiaomi thermal profile
 * using ApplicationInfo category, declared intents, and known package patterns.
 */
class ThermalAutoClassifier(context: Context) {

    private val appContext = context.applicationContext
    private val cache = ConcurrentHashMap<String, Int>()

    @Volatile private var cameraPackages: Set<String>? = null
    @Volatile private var dialerPackages: Set<String>? = null
    @Volatile private var browserPackages: Set<String>? = null

    fun clearCache() {
        cache.clear()
        cameraPackages = null
        dialerPackages = null
        browserPackages = null
    }

    fun classify(packageName: String?): Int {
        if (packageName.isNullOrBlank()) return ThermalUtils.STATE_DEFAULT
        return cache.getOrPut(packageName) { detectProfile(packageName) }
    }

    private fun detectProfile(packageName: String): Int {
        val pkg = packageName.lowercase(Locale.ROOT)

        // 1. Benchmarks
        if (matchesAny(pkg, BENCHMARK_KEYWORDS)) {
            return ThermalUtils.STATE_BENCHMARK
        }

        // 2. Heavy / demanding 3D games
        if (matchesAny(pkg, HEAVY_GAME_KEYWORDS)) {
            return pickAvailable(ThermalUtils.STATE_HEAVY_GAMING, ThermalUtils.STATE_GAMING)
        }

        // 3. Android ApplicationInfo category & legacy game flag
        val pm = appContext.packageManager
        runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()?.let { ai ->
            @Suppress("DEPRECATION")
            val isGame = ai.category == ApplicationInfo.CATEGORY_GAME ||
                (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            if (isGame) return ThermalUtils.STATE_GAMING
            if (ai.category == ApplicationInfo.CATEGORY_MAPS) {
                return pickAvailable(ThermalUtils.STATE_NAVIGATION, ThermalUtils.STATE_DEFAULT)
            }
            if (ai.category == ApplicationInfo.CATEGORY_VIDEO) {
                return if (matchesAny(pkg, VIDEO_PLAYER_KEYWORDS)) {
                    pickAvailable(ThermalUtils.STATE_VIDEO, ThermalUtils.STATE_STREAMING)
                } else {
                    ThermalUtils.STATE_STREAMING
                }
            }
        }

        // 4. Camera apps
        if (packageName in getCameraPackages(pm) || matchesAny(pkg, CAMERA_KEYWORDS)) {
            return ThermalUtils.STATE_CAMERA
        }

        // 5. Dialer apps
        if (packageName in getDialerPackages(pm) || matchesAny(pkg, DIALER_KEYWORDS)) {
            return ThermalUtils.STATE_DIALER
        }

        // 6. Navigation apps
        if (matchesAny(pkg, NAVIGATION_KEYWORDS)) {
            return pickAvailable(ThermalUtils.STATE_NAVIGATION, ThermalUtils.STATE_DEFAULT)
        }

        // 7. Video calls
        if (matchesAny(pkg, VIDEO_CALL_KEYWORDS)) {
            return pickAvailable(ThermalUtils.STATE_VIDEO_CALL, ThermalUtils.STATE_DEFAULT)
        }

        // 8. Streaming & local video players
        if (matchesAny(pkg, STREAMING_KEYWORDS)) {
            return ThermalUtils.STATE_STREAMING
        }
        if (matchesAny(pkg, VIDEO_PLAYER_KEYWORDS)) {
            return pickAvailable(ThermalUtils.STATE_VIDEO, ThermalUtils.STATE_STREAMING)
        }

        // 9. Browsers
        if (packageName in getBrowserPackages(pm) || matchesAny(pkg, BROWSER_KEYWORDS)) {
            return ThermalUtils.STATE_BROWSER
        }

        return ThermalUtils.STATE_DEFAULT
    }

    private fun getCameraPackages(pm: PackageManager): Set<String> =
        cameraPackages ?: queryIntentPackages(pm, Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            .also { cameraPackages = it }

    private fun getDialerPackages(pm: PackageManager): Set<String> =
        dialerPackages ?: queryIntentPackages(pm, Intent(Intent.ACTION_DIAL))
            .also { dialerPackages = it }

    private fun getBrowserPackages(pm: PackageManager): Set<String> =
        browserPackages ?: queryIntentPackages(
            pm,
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            },
        ).also { browserPackages = it }

    private fun queryIntentPackages(pm: PackageManager, intent: Intent): Set<String> {
        val list = runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }
            .getOrDefault(emptyList())
        return list.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private fun matchesAny(pkg: String, keywords: Array<String>): Boolean =
        keywords.any { pkg.contains(it) }

    private fun pickAvailable(vararg candidates: Int): Int =
        candidates.firstOrNull { ThermalMapResolver.isProfileAvailable(it) } ?: ThermalUtils.STATE_DEFAULT

    companion object {
        private val BENCHMARK_KEYWORDS = arrayOf(
            "antutu", "geekbench", "3dmark", "pcmark", "gfxbench",
            "throttling", "burnout", "aida64", "benchmark", "wildlife",
        )
        private val HEAVY_GAME_KEYWORDS = arrayOf(
            "genshin", "wutheringwaves", "honkai", "hkrpg", "zenless",
            "nap.global", "warzone", "fortnite", "arkmobile", "carx",
            "pubg", "ig.pubg", "codm", "callofduty", "wildrift",
            "mobile.legends", "mlbb", "freefire", "apexlegends",
            "blackdesert", "asphalt", "diablo", "minecraft", "roblox",
            "ea.gp.fifa", "efootball",
        )
        private val STREAMING_KEYWORDS = arrayOf(
            "youtube", "netflix", "twitch", "disney", "primevideo", "avod",
            "hbomax", "wbd.stream", "crunchyroll", "globoplay", "paramount",
            "starplus", "tiktok", "musically", "kick.mobile", "hotstar",
        )
        private val VIDEO_CALL_KEYWORDS = arrayOf(
            "zoom.us", "videomeetings", "teams", "tachyon", "meetings",
            "skype", "discord", "webex", "whatsapp", "telegram",
        )
        private val NAVIGATION_KEYWORDS = arrayOf(
            "apps.maps", "waze", "osmand", "here.app.maps", "tomtom", "sygic",
        )
        private val VIDEO_PLAYER_KEYWORDS = arrayOf(
            "videolan.vlc", "mxtech.videoplayer", "novavideoplayer", "mpv.android",
        )
        private val CAMERA_KEYWORDS = arrayOf(
            "camera", "gcam", "opencamera", "com.agc.", "com.lmc.", "bsg.",
        )
        private val DIALER_KEYWORDS = arrayOf(
            "dialer", "incallui", "android.phone", "truecaller",
        )
        private val BROWSER_KEYWORDS = arrayOf(
            "chrome", "firefox", "fenix", "brave", "emmx", "opera",
            "vivaldi", "duckduckgo", "kiwibrowser", "mark.via", "browser",
        )
    }
}
