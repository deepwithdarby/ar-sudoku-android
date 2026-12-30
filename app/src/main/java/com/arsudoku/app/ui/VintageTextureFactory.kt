package com.arsudoku.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Generates crisp, vintage ink-on-paper textures procedurally so the app matches
 * the distressed newspaper aesthetic cleanly at any screen density.
 */
object VintageTextureFactory {

    private var paperBg: Bitmap? = null
    private var leftCardBg: Bitmap? = null
    private var rightCardBg: Bitmap? = null
    private var navBarBg: Bitmap? = null

    fun createPaperBackground(width: Int = 720, height: Int = 1280): Bitmap {
        paperBg?.let { return it }

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor("#ECE7DA"))

        val rng = Random(42)

        // Subtle warm paper grain specks
        val speckPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 14000) {
            val x = rng.nextFloat() * width
            val y = rng.nextFloat() * height
            val dark = rng.nextBoolean()
            val alpha = rng.nextInt(5, 22)
            speckPaint.color = if (dark) {
                Color.argb(alpha, 55, 48, 38)
            } else {
                Color.argb(alpha, 255, 252, 245)
            }
            val r = rng.nextFloat() * 1.4f + 0.4f
            canvas.drawCircle(x, y, r, speckPaint)
        }

        // Faint horizontal paper fibers
        val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 1f
        }
        for (i in 0 until 220) {
            val x = rng.nextFloat() * width
            val y = rng.nextFloat() * height
            val len = rng.nextFloat() * 28f + 8f
            fiberPaint.color = Color.argb(rng.nextInt(4, 12), 80, 72, 60)
            canvas.drawLine(x, y, x + len, y + (rng.nextFloat() - 0.5f) * 3f, fiberPaint)
        }

        // Distressed tilted ink splatter + Sudoku grid on the top right
        drawTopRightGridArt(canvas, width, height, rng)

        paperBg = bmp
        return bmp
    }

    private fun drawTopRightGridArt(canvas: Canvas, width: Int, height: Int, rng: Random) {
        val anchorX = width * 0.90f
        val anchorY = height * 0.24f

        // Heavy ink splatter cloud behind the tilted grid
        val splatPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 8500) {
            val gx = (rng.nextFloat() + rng.nextFloat() - 1f) * width * 0.25f
            val gy = (rng.nextFloat() + rng.nextFloat() - 1f) * height * 0.16f
            val dist = hypot(gx / (width * 0.25f), gy / (height * 0.16f))
            if (dist < 1.15f && rng.nextFloat() > dist * 0.52f) {
                val alpha = ((1.2f - dist).coerceIn(0f, 1f) * rng.nextInt(80, 240)).toInt()
                splatPaint.color = Color.argb(alpha, 14, 14, 14)
                val r = rng.nextFloat() * 3.2f + 0.8f
                canvas.drawCircle(anchorX + gx, anchorY + gy, r, splatPaint)
            }
        }

        // Tilted weathered Sudoku grid fragment
        canvas.save()
        canvas.translate(width * 0.80f, height * 0.13f)
        canvas.rotate(-12f)

        val cell = width * 0.095f
        val cols = 4
        val rows = 4
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 232, 226, 212)
            style = Paint.Style.FILL
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 20, 20, 20)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val thickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 16, 16, 16)
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
        }
        val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 18, 18, 18)
            textSize = cell * 0.62f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }

        canvas.drawRect(0f, 0f, cols * cell, rows * cell, paperPaint)

        for (r in 0..rows) {
            val y = r * cell
            canvas.drawLine(0f, y, cols * cell, y, if (r % 3 == 0) thickPaint else linePaint)
        }
        for (c in 0..cols) {
            val x = c * cell
            canvas.drawLine(x, 0f, x, rows * cell, if (c % 3 == 0) thickPaint else linePaint)
        }

        val sample = arrayOf(
            arrayOf("", "5", "", ""),
            arrayOf("5", "", "6", ""),
            arrayOf("", "", "9", ""),
            arrayOf("", "3", "", "")
        )
        val fm = digitPaint.fontMetrics
        val baseline = -(fm.ascent + fm.descent) * 0.5f
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val s = sample[r][c]
                if (s.isNotEmpty()) {
                    canvas.drawText(s, (c + 0.5f) * cell, (r + 0.5f) * cell + baseline, digitPaint)
                }
            }
        }
        canvas.restore()

        // Dust flecks over the grid so it blends naturally into the ink cloud
        for (i in 0 until 2200) {
            val gx = width * 0.72f + rng.nextFloat() * width * 0.30f
            val gy = height * 0.03f + rng.nextFloat() * height * 0.34f
            val alpha = rng.nextInt(15, 120)
            splatPaint.color = if (rng.nextFloat() > 0.35f) {
                Color.argb(alpha, 16, 16, 16)
            } else {
                Color.argb(alpha, 236, 231, 218)
            }
            canvas.drawCircle(gx, gy, rng.nextFloat() * 2.2f + 0.4f, splatPaint)
        }
    }

    fun createActionCardBackground(isRightCard: Boolean, width: Int = 480, height: Int = 520): Bitmap {
        val cached = if (isRightCard) rightCardBg else leftCardBg
        if (cached != null) return cached

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val radius = 28f
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())

        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        canvas.drawColor(Color.parseColor("#141414"))

        val rng = Random(if (isRightCard) 202 else 101)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Subtle distressed charcoal noise across the card
        for (i in 0 until 6500) {
            val x = rng.nextFloat() * width
            val y = rng.nextFloat() * height
            val light = rng.nextFloat() > 0.45f
            val alpha = rng.nextInt(8, 30)
            paint.color = if (light) Color.argb(alpha, 235, 228, 212) else Color.argb(alpha, 0, 0, 0)
            canvas.drawCircle(x, y, rng.nextFloat() * 1.6f + 0.4f, paint)
        }

        // Cream grunge distress kept tight to the outer left edge so card text stays crisp
        for (i in 0 until 2200) {
            val spread = if (isRightCard) 0.16f else 0.21f
            val x = rng.nextFloat() * rng.nextFloat() * width * spread
            val y = rng.nextFloat() * height
            val edgeFactor = (1f - x / (width * spread)).coerceIn(0f, 1f)
            val midBoost = 1f - abs(y / height - 0.58f) * 1.15f
            val prob = (edgeFactor * midBoost).coerceIn(0f, 1f)
            if (rng.nextFloat() < prob * 0.85f) {
                paint.color = Color.argb(
                    (prob * rng.nextInt(60, 195)).toInt(),
                    236,
                    231,
                    218
                )
                canvas.drawCircle(x, y, rng.nextFloat() * 2.2f + 0.4f, paint)
            }
        }

        // Subtle corner vignette / faint Sudoku grid peeking inside the right card
        if (isRightCard) {
            canvas.save()
            canvas.translate(width * 0.72f, height * 0.04f)
            canvas.rotate(-14f)
            val cell = width * 0.14f
            val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(55, 225, 218, 200)
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
            }
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, 225, 218, 200)
                textSize = cell * 0.55f
                textAlign = Paint.Align.CENTER
            }
            for (r in 0..3) canvas.drawLine(0f, r * cell, 3 * cell, r * cell, gp)
            for (c in 0..3) canvas.drawLine(c * cell, 0f, c * cell, 3 * cell, gp)
            canvas.drawText("6", 0.5f * cell, 0.7f * cell, tp)
            canvas.drawText("7", 1.5f * cell, 0.7f * cell, tp)
            canvas.drawText("3", 0.5f * cell, 1.7f * cell, tp)
            canvas.drawText("8", 1.5f * cell, 1.7f * cell, tp)
            canvas.restore()
        }

        if (isRightCard) rightCardBg = bmp else leftCardBg = bmp
        return bmp
    }

    fun createNavBarBackground(width: Int = 720, height: Int = 140): Bitmap {
        navBarBg?.let { return it }

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor("#141414"))

        val rng = Random(303)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 2600) {
            val x = rng.nextFloat() * width
            val y = rng.nextFloat() * height
            val alpha = rng.nextInt(5, 24)
            paint.color = Color.argb(alpha, 236, 231, 218)
            canvas.drawCircle(x, y, rng.nextFloat() * 1.3f + 0.3f, paint)
        }

        navBarBg = bmp
        return bmp
    }
}
