/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.lineageos.settings.R

/**
 * Fullscreen live touch polling-rate tester with floating HTSR & Game Mode toggles.
 * Sets [TouchControlService.manualOverride] while visible so background automation
 * never fights manual A/B testing.
 */
class TouchTestActivity : Activity() {

    private lateinit var testView: TouchTestView
    private var htsrSwitch: Switch? = null
    private var gameModeSwitch: Switch? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()
        val smallPad = (10 * d).toInt()

        val root = FrameLayout(this)
        testView = TouchTestView(this)
        root.addView(testView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24 * d
            setColor(Color.parseColor("#CC181C24"))
            setStroke((1 * d).toInt(), Color.parseColor("#33FFFFFF"))
        }

        val controlBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            setPadding(pad, smallPad, pad, smallPad)
        }

        val backBtn = Button(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            minWidth = 0
            minimumWidth = 0
            setPadding(smallPad / 2, 0, smallPad, 0)
            setOnClickListener { finish() }
        }
        controlBar.addView(backBtn)

        if (TouchSamplingUtils.isSupported()) {
            htsrSwitch = Switch(this).apply {
                text = getString(R.string.touch_test_htsr) + "  "
                setTextColor(Color.WHITE)
                isChecked = TouchSamplingUtils.readHardwareState()
                setOnCheckedChangeListener { _, checked ->
                    TouchSamplingUtils.writeState(checked)
                    if (!checked && gameModeSwitch?.isChecked == true) {
                        // bump_sample_rate=0 resets Game Mode in xiaomi_touch.c
                        TouchFeatureManager.setGameMode(true)
                        TouchFeatureManager.setActiveMode(true)
                    } else if (checked && gameModeSwitch?.isChecked == false) {
                        gameModeSwitch?.isChecked = true
                    }
                }
            }
            controlBar.addView(htsrSwitch)
        }

        if (TouchFeatureManager.isAvailable()) {
            gameModeSwitch = Switch(this).apply {
                text = getString(R.string.touch_test_game_mode) + "  "
                setTextColor(Color.WHITE)
                setOnCheckedChangeListener { _, checked ->
                    TouchFeatureManager.setGameMode(checked)
                    TouchFeatureManager.setActiveMode(checked)
                }
            }
            controlBar.addView(gameModeSwitch)
        }

        val resetBtn = Button(this).apply {
            text = getString(R.string.touch_reset_peak)
            setTextColor(Color.parseColor("#4FC3F7"))
            setBackgroundColor(Color.TRANSPARENT)
            minWidth = 0
            minimumWidth = 0
            setPadding(smallPad, 0, smallPad / 2, 0)
            setOnClickListener { testView.resetPeak() }
        }
        controlBar.addView(resetBtn)

        val barParams = FrameLayout.LayoutParams(
            WRAP_CONTENT,
            WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ).apply {
            topMargin = (20 * d).toInt()
        }
        root.addView(controlBar, barParams)

        ViewCompat.setOnApplyWindowInsetsListener(controlBar) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            (v.layoutParams as FrameLayout.LayoutParams).topMargin = top + (12 * d).toInt()
            v.requestLayout()
            insets
        }

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        TouchControlService.manualOverride = true
    }

    override fun onPause() {
        super.onPause()
        TouchControlService.manualOverride = false
        // Restore user's configured state cleanly when leaving test screen
        TouchControlCoordinator.applyState(
            applicationContext,
            TouchControlService.currentForegroundPackage,
            screenOn = true,
        )
    }
}
