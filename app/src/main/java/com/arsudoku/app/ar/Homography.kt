package com.arsudoku.app.ar

import kotlin.math.abs

data class HomographyTransform(
    val a: Double,
    val b: Double,
    val c: Double,
    val d: Double,
    val e: Double,
    val f: Double,
    val g: Double,
    val h: Double
) {
    fun transformPoint(x: Double, y: Double): Pair<Float, Float> {
        val denom = g * x + h * y + 1.0
        val sx = (a * x + b * y + c) / denom
        val sy = (d * x + e * y + f) / denom
        return Pair(sx.toFloat(), sy.toFloat())
    }
}

object Homography {

    /**
     * Computes the projective transform mapping a square [0..size]x[0..size]
     * to the 4 detected corner points in camera image coordinates.
     * Uses Gaussian elimination with partial pivoting (no external math library).
     */
    fun findTransform(size: Int, corners: Corners): HomographyTransform? {
        val s = size.toDouble()
        val tl = corners.topLeft
        val tr = corners.topRight
        val bl = corners.bottomLeft
        val br = corners.bottomRight

        // 8x9 augmented matrix [A | B]
        val m = Array(8) { DoubleArray(9) }

        // top-left (0, 0) -> tl
        m[0][2] = 1.0; m[0][8] = tl.x.toDouble()
        m[1][5] = 1.0; m[1][8] = tl.y.toDouble()

        // top-right (s, 0) -> tr
        m[2][0] = s; m[2][2] = 1.0; m[2][6] = -s * tr.x; m[2][8] = tr.x.toDouble()
        m[3][3] = s; m[3][5] = 1.0; m[3][6] = -s * tr.y; m[3][8] = tr.y.toDouble()

        // bottom-left (0, s) -> bl
        m[4][1] = s; m[4][2] = 1.0; m[4][7] = -s * bl.x; m[4][8] = bl.x.toDouble()
        m[5][4] = s; m[5][5] = 1.0; m[5][7] = -s * bl.y; m[5][8] = bl.y.toDouble()

        // bottom-right (s, s) -> br
        m[6][0] = s; m[6][1] = s; m[6][2] = 1.0
        m[6][6] = -s * br.x; m[6][7] = -s * br.x; m[6][8] = br.x.toDouble()
        m[7][3] = s; m[7][4] = s; m[7][5] = 1.0
        m[7][6] = -s * br.y; m[7][7] = -s * br.y; m[7][8] = br.y.toDouble()

        val x = solveLinearSystem(m, 8) ?: return null
        return HomographyTransform(x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7])
    }

    private fun solveLinearSystem(m: Array<DoubleArray>, n: Int): DoubleArray? {
        for (col in 0 until n) {
            var pivotRow = col
            var maxVal = abs(m[col][col])
            for (r in col + 1 until n) {
                val v = abs(m[r][col])
                if (v > maxVal) {
                    maxVal = v
                    pivotRow = r
                }
            }
            if (maxVal < 1e-12) return null

            if (pivotRow != col) {
                val tmp = m[col]
                m[col] = m[pivotRow]
                m[pivotRow] = tmp
            }

            val pivot = m[col][col]
            for (r in col + 1 until n) {
                val factor = m[r][col] / pivot
                for (c in col..n) {
                    m[r][c] -= factor * m[col][c]
                }
            }
        }

        val x = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            var sum = m[i][n]
            for (j in i + 1 until n) {
                sum -= m[i][j] * x[j]
            }
            x[i] = sum / m[i][i]
        }
        return x
    }

    /**
     * Warps the quadrilateral defined by [transform] from [source] into a [size]x[size] square.
     */
    fun extractSquare(source: GrayImage, size: Int, transform: HomographyTransform): GrayImage {
        val out = GrayImage.withSize(size, size)
        val srcW = source.width
        val srcH = source.height
        val srcBytes = source.bytes
        val dstBytes = out.bytes

        val a = transform.a
        val b = transform.b
        val c = transform.c
        val d = transform.d
        val e = transform.e
        val f = transform.f
        val g = transform.g
        val h = transform.h

        for (y in 0 until size) {
            val sxPre1 = b * y + c
            val sxPre2 = h * y + 1.0
            val syPre1 = e * y + f
            val dstRow = y * size
            for (x in 0 until size) {
                val denom = g * x + sxPre2
                val sx = ((a * x + sxPre1) / denom).toInt()
                val sy = ((d * x + syPre1) / denom).toInt()
                if (sx in 0 until srcW && sy in 0 until srcH) {
                    dstBytes[dstRow + x] = srcBytes[sy * srcW + sx]
                }
            }
        }
        return out
    }
}
