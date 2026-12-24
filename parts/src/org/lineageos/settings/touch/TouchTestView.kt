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
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View

/**
 * Fullscreen live touch polling-rate analyzer with rolling waveform graph.
 * Uses unbuffered dispatch + nanosecond median inter-report interval (inspired by
 * PocoF3Releases/device_xiaomi_sm8250-common commit 3e35b2a) so dropped stationary
 * scans do not skew the live polling readout downward.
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

    private val windowSamplesNs = ArrayDeque<Long>()
    private val rateHistory = ArrayDeque<Int>()

    private var medianRate = 0
    private var eventCountRate = 0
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
                windowSamplesNs.clear()
                // Request raw unbuffered pointer reports rather than display-rate-resampled batches.
                requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER)
                consumeNs(event.eventTimeNanos)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.historySize) {
                    consumeNs(event.getHistoricalEventTimeNanos(i))
                }
                consumeNs(event.eventTimeNanos)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> tracking = false
        }
        touchX = event.x
        touchY = event.y
        recompute(event.eventTimeNanos)
        invalidate()
        return true
    }

    private fun consumeNs(timeNs: Long) {
        if (windowSamplesNs.isNotEmpty() && timeNs <= windowSamplesNs.last()) return
        totalSamples++
        windowSamplesNs.addLast(timeNs)
    }

    private fun recompute(nowNs: Long) {
        while (windowSamplesNs.isNotEmpty() && nowNs - windowSamplesNs.first() > WINDOW_NS) {
            windowSamplesNs.removeFirst()
        }
        eventCountRate = (windowSamplesNs.size * 2) // 500 ms window -> events/sec
        medianRate = computeMedianRateHz(windowSamplesNs)
        if (tracking && medianRate > peakRate) {
            peakRate = medianRate
        }
        if (tracking && medianRate > 0) {
            rateHistory.addLast(medianRate)
            while (rateHistory.size > MAX_HISTORY) rateHistory.removeFirst()
        }
    }

    private fun computeMedianRateHz(samples: ArrayDeque<Long>): Int {
        if (samples.size < 4) return 0
        val deltas = LongArray(samples.size - 1)
        var prev = samples.first()
        var idx = 0
        var first = true
        for (t in samples) {
            if (first) {
                first = false
                continue
            }
            deltas[idx++] = t - prev
            prev = t
        }
        deltas.sort()
        val medianDeltaNs = deltas[deltas.size / 2]
        if (medianDeltaNs <= 0L) return 0
        return (1_000_000_000L / medianDeltaNs).toInt().coerceIn(0, 2000)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)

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

        if (tracking && touchX >= 0f) {
            canvas.drawLine(touchX, 0f, touchX, h, crossPaint)
            canvas.drawLine(0f, touchY, w, touchY, crossPaint)
            canvas.drawCircle(touchX, touchY, 26f * density, ringPaint)
        }

        val pad = 24f * density
        val topBase = 138f * density
        canvas.drawText("$medianRate Hz", pad, topBase, ratePaint)
        canvas.drawText(
            "Peak: $peakRate Hz   •   Raw: $eventCountRate/s   •   Samples: $totalSamples",
            pad,
            topBase + 30f * density,
            labelPaint,
        )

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
            if (tracking) "Keep dragging smoothly (median inter-report interval)" else "Touch and drag anywhere to measure live polling rate",
            w / 2f,
            h - 38f * density,
            hintPaint,
        )
    }

    companion object {
        private const val WINDOW_NS = 500_000_000L
        private const val MAX_HISTORY = 90
    }
}
