package com.arsudoku.app.ar

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class PointI(val x: Int, val y: Int)

data class Corners(
    val topLeft: PointI,
    val topRight: PointI,
    val bottomLeft: PointI,
    val bottomRight: PointI
)

class ConnectedRegion(
    val xs: IntArray,
    val ys: IntArray,
    val count: Int,
    val minX: Int,
    val minY: Int,
    val maxX: Int,
    val maxY: Int
) {
    val width: Int get() = maxX - minX
    val height: Int get() = maxY - minY
    val aspectRatio: Float get() = if (height == 0) 0f else width.toFloat() / height.toFloat()
}

data class PuzzleBox(
    val x: Int,
    val y: Int,
    val numberImage: GrayImage,
    var contents: Int = 0
)

object ImageProcessing {

    /**
     * Fast box blur using a summed-area (integral) image.
     */
    fun boxBlur(src: GrayImage, boxW: Int, boxH: Int): GrayImage {
        val w = src.width
        val h = src.height
        val bytes = src.bytes
        val integral = IntArray(w * h)

        var idx = 0
        for (y in 0 until h) {
            val rowStart = idx
            var rowSum = 0
            for (x in 0 until w) {
                rowSum += bytes[idx].toInt() and 0xFF
                integral[idx] = if (y > 0) rowSum + integral[idx - w] else rowSum
                idx++
            }
            // keep lint happy about unused var
            if (rowStart < 0) break
        }

        val out = ByteArray(w * h)
        val mul = 1.0f / ((boxW * 2 + 1) * (boxH * 2 + 1))

        fun readP(x: Int, y: Int): Int {
            val cx = x.coerceIn(0, w - 1)
            val cy = y.coerceIn(0, h - 1)
            return integral[cx + cy * w]
        }

        var dst = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val tot = readP(x + boxW, y + boxH) +
                    readP(x - boxW, y - boxH) -
                    readP(x - boxW, y + boxH) -
                    readP(x + boxW, y - boxH)
                out[dst++] = (tot * mul).toInt().coerceIn(0, 255).toByte()
            }
        }
        return GrayImage(out, w, h)
    }

    /**
     * Adaptive threshold: white (255) where local background - pixel > threshold.
     * Modifies [image] in place and returns it.
     */
    fun adaptiveThreshold(image: GrayImage, threshold: Int, blurSize: Int): GrayImage {
        val blurred = boxBlur(image, blurSize, blurSize)
        val src = image.bytes
        val blur = blurred.bytes
        val white = 255.toByte()
        val black = 0.toByte()
        for (i in src.indices) {
            val b = blur[i].toInt() and 0xFF
            val p = src[i].toInt() and 0xFF
            src[i] = if (b - p > threshold) white else black
        }
        return image
    }

    /**
     * Destructive iterative 8-connected flood fill returning bounding box and point arrays.
     */
    fun floodFillComponent(
        image: GrayImage,
        startX: Int,
        startY: Int,
        collectPoints: Boolean,
        stackX: IntArray,
        stackY: IntArray
    ): ConnectedRegion {
        val w = image.width
        val h = image.height
        val bytes = image.bytes
        val white = 255.toByte()
        val zero = 0.toByte()

        var minX = startX
        var maxX = startX
        var minY = startY
        var maxY = startY

        var sp = 0
        stackX[sp] = startX
        stackY[sp] = startY
        sp++
        bytes[startY * w + startX] = zero

        var count = 0
        var ptsX: IntArray? = if (collectPoints) IntArray(256) else null
        var ptsY: IntArray? = if (collectPoints) IntArray(256) else null

        while (sp > 0) {
            sp--
            val cx = stackX[sp]
            val cy = stackY[sp]

            if (cx < minX) minX = cx
            if (cx > maxX) maxX = cx
            if (cy < minY) minY = cy
            if (cy > maxY) maxY = cy

            if (collectPoints) {
                val px = ptsX!!
                val py = ptsY!!
                if (count >= px.size) {
                    ptsX = px.copyOf(px.size * 2)
                    ptsY = py.copyOf(py.size * 2)
                }
                ptsX!![count] = cx
                ptsY!![count] = cy
            }
            count++

            val y0 = max(0, cy - 1)
            val y1 = min(h - 1, cy + 1)
            val x0 = max(0, cx - 1)
            val x1 = min(w - 1, cx + 1)
            for (ny in y0..y1) {
                val rowOff = ny * w
                for (nx in x0..x1) {
                    val ni = rowOff + nx
                    if (bytes[ni] == white) {
                        bytes[ni] = zero
                        stackX[sp] = nx
                        stackY[sp] = ny
                        sp++
                    }
                }
            }
        }

        return ConnectedRegion(
            xs = ptsX ?: IntArray(0),
            ys = ptsY ?: IntArray(0),
            count = count,
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY
        )
    }

    /**
     * Finds the largest 8-connected component matching size and aspect ratio constraints.
     */
    fun getLargestConnectedComponent(
        image: GrayImage,
        minAspectRatio: Float,
        maxAspectRatio: Float,
        minSize: Int,
        maxSize: Int
    ): ConnectedRegion? {
        val tmp = image.clone()
        val w = tmp.width
        val h = tmp.height
        val bytes = tmp.bytes
        val white = 255.toByte()

        val stackX = IntArray(w * h)
        val stackY = IntArray(w * h)

        var best: ConnectedRegion? = null

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (bytes[rowOff + x] == white) {
                    val region = floodFillComponent(tmp, x, y, true, stackX, stackY)
                    val rw = region.width
                    val rh = region.height
                    val ar = region.aspectRatio
                    if (
                        ar >= minAspectRatio &&
                        ar <= maxAspectRatio &&
                        rw >= minSize &&
                        rh >= minSize &&
                        rw <= maxSize &&
                        rh <= maxSize
                    ) {
                        if (best == null || region.count > best.count) {
                            best = region
                        }
                    }
                }
            }
        }
        return best
    }

    private fun getNearestPoint(region: ConnectedRegion, tx: Int, ty: Int): PointI {
        var bestIdx = 0
        var minDist = Int.MAX_VALUE
        val xs = region.xs
        val ys = region.ys
        for (i in 0 until region.count) {
            val d = abs(xs[i] - tx) + abs(ys[i] - ty)
            if (d < minDist) {
                minDist = d
                bestIdx = i
            }
        }
        return PointI(xs[bestIdx], ys[bestIdx])
    }

    fun getCornerPoints(region: ConnectedRegion): Corners = Corners(
        topLeft = getNearestPoint(region, region.minX, region.minY),
        topRight = getNearestPoint(region, region.maxX, region.minY),
        bottomLeft = getNearestPoint(region, region.minX, region.maxY),
        bottomRight = getNearestPoint(region, region.maxX, region.maxY)
    )

    /**
     * Scans each of the 81 cells in the warped square puzzle to extract candidate digit crops.
     */
    fun extractBoxes(greyScale: GrayImage, thresholded: GrayImage): List<PuzzleBox> {
        val results = ArrayList<PuzzleBox>(40)
        val size = greyScale.width
        val boxSize = size / 9
        val searchInset = boxSize / 5
        val tBytes = thresholded.bytes
        val white = 255.toByte()

        val stackX = IntArray(size * size)
        val stackY = IntArray(size * size)

        for (by in 0 until 9) {
            for (bx in 0 until 9) {
                var minX = Int.MAX_VALUE
                var minY = Int.MAX_VALUE
                var maxX = 0
                var maxY = 0
                var pointsCount = 0

                val sx1 = bx * boxSize + searchInset
                val sy1 = by * boxSize + searchInset
                val sx2 = bx * boxSize + boxSize - searchInset
                val sy2 = by * boxSize + boxSize - searchInset

                for (sy in sy1 until sy2) {
                    val rowOff = sy * size
                    for (sx in sx1 until sx2) {
                        if (tBytes[rowOff + sx] == white) {
                            val comp = floodFillComponent(thresholded, sx, sy, false, stackX, stackY)
                            if (comp.count > 10 && comp.width < boxSize && comp.height < boxSize) {
                                minX = min(minX, comp.minX)
                                minY = min(minY, comp.minY)
                                maxX = max(maxX, comp.maxX)
                                maxY = max(maxY, comp.maxY)
                                pointsCount += comp.count
                            }
                        }
                    }
                }

                val foundW = maxX - minX
                val foundH = maxY - minY
                if (
                    pointsCount > 10 &&
                    foundW < boxSize &&
                    foundH < boxSize &&
                    foundW > boxSize / 10 &&
                    foundH > boxSize / 3
                ) {
                    val crop = greyScale.subImage(
                        max(0, minX - 2),
                        max(0, minY - 2),
                        min(size - 1, maxX + 2),
                        min(size - 1, maxY + 2)
                    )
                    results.add(PuzzleBox(bx, by, crop))
                }
            }
        }
        return results
    }
}
