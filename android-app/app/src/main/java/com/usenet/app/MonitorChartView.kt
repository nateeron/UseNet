package com.usenet.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import java.util.Locale
import kotlin.math.max

class MonitorChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val maxPoints = 60
    private val speedPoints = ArrayDeque<Float>()
    private val remainingPctPoints = ArrayDeque<Float>()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    private val speedLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1565C0")
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val speedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#221565C0")
        style = Paint.Style.FILL
    }

    private val remainingLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00897B")
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5F6C7B")
        textSize = 26f
    }

    private val speedPath = Path()
    private val speedFillPath = Path()
    private val remainingPath = Path()

    fun clearData() {
        speedPoints.clear()
        remainingPctPoints.clear()
        invalidate()
    }

    fun addPoint(speedMbps: Double, remainingPercent: Double) {
        speedPoints.addLast(speedMbps.toFloat().coerceAtLeast(0f))
        remainingPctPoints.addLast(remainingPercent.toFloat().coerceIn(0f, 100f))
        while (speedPoints.size > maxPoints) speedPoints.removeFirst()
        while (remainingPctPoints.size > maxPoints) remainingPctPoints.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val padLeft = 16f
        val padRight = 16f
        val padTop = 36f
        val padBottom = 24f

        val chartW = (width - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (height - padTop - padBottom).coerceAtLeast(1f)

        // Draw horizontal grid lines (0%, 50%, 100%)
        for (i in 0..2) {
            val y = padTop + chartH * (i / 2f)
            canvas.drawLine(padLeft, y, padLeft + chartW, y, gridPaint)
        }

        val maxSpeed = max(10f, (speedPoints.maxOrNull() ?: 10f) * 1.15f)

        // Top labels
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(String.format(Locale.US, "Max %.1f Mbps", maxSpeed), padLeft, 24f, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("100%", padLeft + chartW, 24f, labelPaint)

        val count = speedPoints.size
        if (count < 2) {
            labelPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Waiting for data...", padLeft + chartW / 2f, padTop + chartH / 2f, labelPaint)
            return
        }

        val stepX = chartW / (maxPoints - 1).coerceAtLeast(1)
        val startX = padLeft + chartW - stepX * (count - 1)

        // Speed line + fill
        speedPath.reset()
        speedFillPath.reset()
        speedPoints.forEachIndexed { idx, spd ->
            val x = startX + idx * stepX
            val y = padTop + chartH - (spd / maxSpeed).coerceIn(0f, 1f) * chartH
            if (idx == 0) {
                speedPath.moveTo(x, y)
                speedFillPath.moveTo(x, padTop + chartH)
                speedFillPath.lineTo(x, y)
            } else {
                speedPath.lineTo(x, y)
                speedFillPath.lineTo(x, y)
            }
            if (idx == count - 1) {
                speedFillPath.lineTo(x, padTop + chartH)
                speedFillPath.close()
            }
        }
        canvas.drawPath(speedFillPath, speedFillPaint)
        canvas.drawPath(speedPath, speedLinePaint)

        // Remaining % line (100% -> 0%)
        remainingPath.reset()
        remainingPctPoints.forEachIndexed { idx, remPct ->
            val x = startX + idx * stepX
            val y = padTop + chartH - (remPct / 100f).coerceIn(0f, 1f) * chartH
            if (idx == 0) {
                remainingPath.moveTo(x, y)
            } else {
                remainingPath.lineTo(x, y)
            }
        }
        canvas.drawPath(remainingPath, remainingLinePaint)
    }
}
