package com.arsudoku.app.ar

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

data class LineSegment(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

data class SolvedBox(
    val isKnown: Boolean,
    val digit: Int,
    val digitHeight: Float,
    val digitRotationDeg: Float,
    val x: Float,
    val y: Float
)

data class ProcessResult(
    val frameWidth: Int,
    val frameHeight: Int,
    val corners: Corners?,
    val gridLines: List<LineSegment>?,
    val solvedBoxes: List<SolvedBox>?,
    val previewDigits: String? = null
)

/**
 * Coordinates the full native AR Sudoku detection, OCR, and solving pipeline.
 */
class SudokuProcessor(private val classifier: DigitClassifier) {

    fun process(image: GrayImage): ProcessResult {
        val origW = image.width
        val origH = image.height

        // Add white margin around the image so tightly cropped photos/screenshots
        // don't get rejected by the size limit or distorted at box-blur edges.
        val pad = (min(origW, origH) * 0.12f).toInt().coerceAtLeast(24)
        val padded = addWhitePadding(image, pad)
        val paddedMinDim = min(padded.width, padded.height)

        val thresholded = ImageProcessing.adaptiveThreshold(padded.clone(), threshold = 20, blurSize = 20)

        val largest = ImageProcessing.getLargestConnectedComponent(
            image = thresholded,
            minAspectRatio = 0.5f,
            maxAspectRatio = 1.5f,
            minSize = (paddedMinDim * 0.25f).toInt(),
            maxSize = (paddedMinDim * 0.98f).toInt()
        ) ?: return ProcessResult(origW, origH, null, null, null)

        val corners = ImageProcessing.getCornerPoints(largest)
        if (!sanityCheckCorners(corners)) {
            return ProcessResult(origW, origH, null, null, null)
        }

        val transform = Homography.findTransform(PROCESSING_SIZE, corners)
            ?: return ProcessResult(origW, origH, null, null, null)

        val gridLines = createGridLines(transform, pad.toFloat())
        val unpaddedCorners = offsetCorners(corners, -pad)

        val extractedGrey = Homography.extractSquare(padded, PROCESSING_SIZE, transform)
        val extractedThresh = Homography.extractSquare(thresholded, PROCESSING_SIZE, transform)

        val boxes = ImageProcessing.extractBoxes(extractedGrey, extractedThresh)
        if (boxes.size <= MIN_BOXES) {
            return ProcessResult(origW, origH, unpaddedCorners, gridLines, null)
        }

        classifier.classifyBoxes(boxes)

        val solver = SudokuSolver()
        var valid = true
        for (box in boxes) {
            if (box.contents in 1..9) {
                if (!solver.setNumber(box.x, box.y, box.contents - 1)) {
                    valid = false
                    break
                }
            }
        }

        val solvedBoxes = if (valid && solver.search(0)) {
            createSolvedBoxes(solver, transform, pad.toFloat())
        } else {
            null
        }

        val grid5x3 = CharArray(15) { '.' }
        for (box in boxes) {
            if (box.contents in 1..9 && box.y in 0..2 && box.x in 0..4) {
                grid5x3[box.y * 5 + box.x] = ('0' + box.contents)
            }
        }
        val preview = String(grid5x3)

        return ProcessResult(origW, origH, unpaddedCorners, gridLines, solvedBoxes, preview)
    }

    private fun addWhitePadding(src: GrayImage, pad: Int): GrayImage {
        val nw = src.width + pad * 2
        val nh = src.height + pad * 2
        val out = ByteArray(nw * nh) { 255.toByte() }
        for (y in 0 until src.height) {
            System.arraycopy(
                src.bytes,
                y * src.width,
                out,
                (y + pad) * nw + pad,
                src.width
            )
        }
        return GrayImage(out, nw, nh)
    }

    private fun offsetCorners(c: Corners, delta: Int): Corners = Corners(
        topLeft = PointI(c.topLeft.x + delta, c.topLeft.y + delta),
        topRight = PointI(c.topRight.x + delta, c.topRight.y + delta),
        bottomLeft = PointI(c.bottomLeft.x + delta, c.bottomLeft.y + delta),
        bottomRight = PointI(c.bottomRight.x + delta, c.bottomRight.y + delta)
    )

    private fun sanityCheckCorners(c: Corners): Boolean {
        fun dist(p1: PointI, p2: PointI): Double =
            hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble())

        val topLen = dist(c.topLeft, c.topRight)
        val bottomLen = dist(c.bottomLeft, c.bottomRight)
        val leftLen = dist(c.topLeft, c.bottomLeft)
        val rightLen = dist(c.topRight, c.bottomRight)

        if (bottomLen < 1.0 || rightLen < 1.0) return false
        if (topLen < 0.5 * bottomLen || topLen > 1.5 * bottomLen) return false
        if (leftLen < 0.7 * rightLen || leftLen > 1.3 * rightLen) return false
        if (leftLen < 0.5 * bottomLen || leftLen > 1.5 * bottomLen) return false
        return true
    }

    private fun createGridLines(transform: HomographyTransform, padOffset: Float): List<LineSegment> {
        val boxSize = PROCESSING_SIZE / 9.0
        val lines = ArrayList<LineSegment>(16)
        for (l in 1 until 9) {
            val pos = l * boxSize
            val h1 = transform.transformPoint(0.0, pos)
            val h2 = transform.transformPoint(PROCESSING_SIZE.toDouble(), pos)
            lines.add(
                LineSegment(
                    h1.first - padOffset,
                    h1.second - padOffset,
                    h2.first - padOffset,
                    h2.second - padOffset
                )
            )

            val v1 = transform.transformPoint(pos, 0.0)
            val v2 = transform.transformPoint(pos, PROCESSING_SIZE.toDouble())
            lines.add(
                LineSegment(
                    v1.first - padOffset,
                    v1.second - padOffset,
                    v2.first - padOffset,
                    v2.second - padOffset
                )
            )
        }
        return lines
    }

    private fun createSolvedBoxes(
        solver: SudokuSolver,
        transform: HomographyTransform,
        padOffset: Float
    ): List<SolvedBox> {
        val boxSize = PROCESSING_SIZE / 9.0
        val list = ArrayList<SolvedBox>(81)
        for (node in solver.solution) {
            val guess = node.guess ?: continue
            val cx = (guess.x + 0.5) * boxSize
            val cyTop = guess.y * boxSize
            val cyBot = (guess.y + 1.0) * boxSize
            val cyMid = (guess.y + 0.5) * boxSize

            val p1 = transform.transformPoint(cx, cyTop)
            val p2 = transform.transformPoint(cx, cyBot)
            val center = transform.transformPoint(cx, cyMid)

            val dx = (p1.first - p2.first).toDouble()
            val dy = (p1.second - p2.second).toDouble()
            val rotRad = PI - atan2(dx, dy)
            val rotDeg = Math.toDegrees(rotRad).toFloat()
            val digitHeight = (0.8 * hypot(dx, dy)).toFloat()

            list.add(
                SolvedBox(
                    isKnown = guess.isKnown,
                    digit = guess.entry,
                    digitHeight = digitHeight,
                    digitRotationDeg = rotDeg,
                    x = center.first - padOffset,
                    y = center.second - padOffset
                )
            )
        }
        return list
    }

    companion object {
        private const val MIN_BOXES = 15
        private const val PROCESSING_SIZE = 900
    }
}
