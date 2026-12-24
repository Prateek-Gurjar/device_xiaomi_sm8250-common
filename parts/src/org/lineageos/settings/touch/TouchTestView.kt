/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * Fullscreen live touch polling-rate analyzer with rolling waveform graph.
 * Tracks instant Hz (smoothed), peak Hz, 1-second average Hz, and raw sample count.
 */
class TouchTestView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density

    private val bgPaint = Paint().apply { color = Color.parseColor("#0B0D12") }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1AFFFFFF")
        strokeWidth = 1f * density
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#554FC3F7")
        strokeWidth = 1.5f * density
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#994FC3F7")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val graphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ratePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 54f * density
        isFakeBoldText = true
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B8C4D4")
        textSize = 15f * density
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#88A0B8")
        textSize = 14f * density
        textAlign = Paint.Align.CENTER
    }
    private val graphPath = Path()

    private val windowSamples = ArrayDeque<Long>()
    private val recentDeltas = ArrayDeque<Long>()
    private val rateHistory = ArrayDeque<Int>()

    private var lastSampleTime = 0L
    private var instantRate = 0
    private var avgRate = 0
    private var peakRate = 0
    private var totalSamples = 0L
    private var touchX = -1f
    private var touchY = -1f
    private var tracking = false

    fun resetPeak() {
        peakRate = 0
        totalSamples = 0L
        rateHistory.clear()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                windowSamples.clear()
                recentDeltas.clear()
                lastSampleTime = 0L
                consume(event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.historySize) {
                    consume(event.getHistoricalEventTime(i))
                }
                consume(event.eventTime)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> tracking = false
        }
        touchX = event.x
        touchY = event.y
        recompute(event.eventTime)
        invalidate()
        return true
    }

    private fun consume(time: Long) {
        totalSamples++
        if (lastSampleTime in 1 until time) {
            val delta = time - lastSampleTime
            if (delta in MIN_DELTA_MS..MAX_DELTA_MS) {
                recentDeltas.addLast(delta)
                while (recentDeltas.size > SMOOTH_SAMPLES) recentDeltas.removeFirst()
            }
        }
        lastSampleTime = time
        windowSamples.addLast(time)
    }

    private fun recompute(now: Long) {
        while (windowSamples.isNotEmpty() && now - windowSamples.first() > WINDOW_MS) {
            windowSamples.removeFirst()
        }
        avgRate = windowSamples.size
        val deltaSum = recentDeltas.sum()
        instantRate = if (deltaSum > 0) (1000L * recentDeltas.size / deltaSum).toInt() else 0
        if (tracking && instantRate > peakRate) {
            peakRate = instantRate
        }
        if (tracking && instantRate > 0) {
            rateHistory.addLast(instantRate)
            while (rateHistory.size > MAX_HISTORY) rateHistory.removeFirst()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Subtle grid lines
        val step = 56f * density
        var gx = step
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = step
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }

        // Crosshair & touch ring
        if (tracking && touchX >= 0f) {
            canvas.drawLine(touchX, 0f, touchX, h, crossPaint)
            canvas.drawLine(0f, touchY, w, touchY, crossPaint)
            canvas.drawCircle(touchX, touchY, 26f * density, ringPaint)
        }

        // Metrics header
        val pad = 24f * density
        val topBase = 138f * density
        canvas.drawText("$instantRate Hz", pad, topBase, ratePaint)
        canvas.drawText(
            "Peak: $peakRate Hz   •   Avg (1s): $avgRate Hz   •   Samples: $totalSamples",
            pad,
            topBase + 30f * density,
            labelPaint,
        )

        // Rolling sparkline graph
        val graphTop = h - 180f * density
        val graphBottom = h - 80f * density
        val graphHeight = graphBottom - graphTop
        val maxScale = maxOf(peakRate, 240).toFloat()
        if (rateHistory.size >= 2) {
            graphPath.reset()
            val count = rateHistory.size
            val xStep = (w - pad * 2) / (MAX_HISTORY - 1)
            val startX = w - pad - (count - 1) * xStep
            rateHistory.forEachIndexed { idx, hz ->
                val x = startX + idx * xStep
                val norm = (hz / maxScale).coerceIn(0f, 1f)
                val y = graphBottom - norm * graphHeight
                if (idx == 0) graphPath.moveTo(x, y) else graphPath.lineTo(x, y)
            }
            canvas.drawPath(graphPath, graphPaint)
        }

        canvas.drawText(
            if (tracking) "Keep dragging in circles for steady polling measurement" else "Touch and drag anywhere to measure live polling rate",
            w / 2f,
            h - 38f * density,
            hintPaint,
        )
    }

    companion object {
        private const val WINDOW_MS = 1000L
        private const val MIN_DELTA_MS = 1L
        private const val MAX_DELTA_MS = 100L
        private const val SMOOTH_SAMPLES = 8
        private const val MAX_HISTORY = 90
    }
}
