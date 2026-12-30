package com.arsudoku.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.arsudoku.app.ar.ProcessResult
import kotlin.math.min

/**
 * Draws the detected Sudoku quad, grid lines, and solved digits aligned to a FIT_CENTER ImageView.
 */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    @Volatile
    private var result: ProcessResult? = null

    private val quadFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(60, 0, 0, 0)
    }

    private val quadStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.argb(210, 0, 220, 80)
    }

    private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(150, 0, 220, 80)
    }

    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(0, 240, 95)
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private val digitStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.argb(180, 0, 0, 0)
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private val quadPath = Path()

    fun updateResult(newResult: ProcessResult?) {
        result = newResult
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = result ?: return
        val corners = r.corners ?: return

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val imgW = r.frameWidth.toFloat()
        val imgH = r.frameHeight.toFloat()
        if (imgW <= 0f || imgH <= 0f || viewW <= 0f || viewH <= 0f) return

        // Match ImageView ScaleType.FIT_CENTER
        val scale = min(viewW / imgW, viewH / imgH)
        val offsetX = (viewW - imgW * scale) * 0.5f
        val offsetY = (viewH - imgH * scale) * 0.5f

        fun mapX(x: Float): Float = x * scale + offsetX
        fun mapY(y: Float): Float = y * scale + offsetY

        quadPath.reset()
        quadPath.moveTo(mapX(corners.topLeft.x.toFloat()), mapY(corners.topLeft.y.toFloat()))
        quadPath.lineTo(mapX(corners.topRight.x.toFloat()), mapY(corners.topRight.y.toFloat()))
        quadPath.lineTo(mapX(corners.bottomRight.x.toFloat()), mapY(corners.bottomRight.y.toFloat()))
        quadPath.lineTo(mapX(corners.bottomLeft.x.toFloat()), mapY(corners.bottomLeft.y.toFloat()))
        quadPath.close()

        canvas.drawPath(quadPath, quadFillPaint)
        canvas.drawPath(quadPath, quadStrokePaint)

        r.gridLines?.forEach { line ->
            canvas.drawLine(
                mapX(line.x1), mapY(line.y1),
                mapX(line.x2), mapY(line.y2),
                gridLinePaint
            )
        }

        r.solvedBoxes?.forEach { box ->
            if (!box.isKnown) {
                val px = mapX(box.x)
                val py = mapY(box.y)
                val textSize = (box.digitHeight * scale).coerceAtLeast(12f)
                digitPaint.textSize = textSize
                digitStrokePaint.textSize = textSize
                digitStrokePaint.strokeWidth = (textSize * 0.12f).coerceIn(2f, 6f)
                val fm = digitPaint.fontMetrics
                val baselineOffset = -(fm.ascent + fm.descent) * 0.5f

                canvas.save()
                canvas.translate(px, py)
                canvas.rotate(box.digitRotationDeg)
                val text = box.digit.toString()
                canvas.drawText(text, 0f, baselineOffset, digitStrokePaint)
                canvas.drawText(text, 0f, baselineOffset, digitPaint)
                canvas.restore()
            }
        }
    }
}
