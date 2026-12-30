package com.arsudoku.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Draws a crisp vintage ink-on-paper Sudoku thumbnail grid for the Recent Puzzles card.
 */
class MiniGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var gridValues: String = DEFAULT_PREVIEW

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F1ECE1")
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A1A1A")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3A3630")
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
    }

    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141414")
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    fun setDigits(values: String?) {
        gridValues = if (!values.isNullOrEmpty()) values else DEFAULT_PREVIEW
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Classic 5x3 preview matching the reference aesthetic
        val cols = 5
        val rows = 3
        val cell = min((w - 6f) / cols, (h - 6f) / rows)
        val gridW = cell * cols
        val gridH = cell * rows
        val ox = (w - gridW) * 0.5f
        val oy = (h - gridH) * 0.5f

        canvas.drawRect(ox, oy, ox + gridW, oy + gridH, bgPaint)

        for (r in 1 until rows) {
            val y = oy + r * cell
            canvas.drawLine(ox, y, ox + gridW, y, linePaint)
        }
        for (c in 1 until cols) {
            val x = ox + c * cell
            canvas.drawLine(x, oy, x, oy + gridH, linePaint)
        }
        canvas.drawRect(ox, oy, ox + gridW, oy + gridH, borderPaint)

        digitPaint.textSize = cell * 0.62f
        val fm = digitPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) * 0.5f

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (idx < gridValues.length) {
                    val ch = gridValues[idx]
                    if (ch in '1'..'9') {
                        canvas.drawText(
                            ch.toString(),
                            ox + (c + 0.5f) * cell,
                            oy + (r + 0.5f) * cell + baselineOffset,
                            digitPaint
                        )
                    }
                }
            }
        }
    }

    companion object {
        // Matches the reference card thumbnail:
        // 5 3 _ 7 _
        // 6 _ 1 9 5
        // _ 9 8 _ _
        const val DEFAULT_PREVIEW = "53.7.6.195.98.."
    }
}
