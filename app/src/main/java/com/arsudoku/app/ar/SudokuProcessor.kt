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
    val solvedBoxes: List<SolvedBox>?
)

/**
 * Coordinates the full native AR Sudoku detection, OCR, and solving pipeline.
 */
class SudokuProcessor(private val classifier: DigitClassifier) {

    fun process(image: GrayImage): ProcessResult {
        val w = image.width
        val h = image.height
        val minDim = min(w, h)

        val thresholded = ImageProcessing.adaptiveThreshold(image.clone(), threshold = 20, blurSize = 20)

        val largest = ImageProcessing.getLargestConnectedComponent(
            image = thresholded,
            minAspectRatio = 0.5f,
            maxAspectRatio = 1.5f,
            minSize = (minDim * 0.3f).toInt(),
            maxSize = (minDim * 0.9f).toInt()
        ) ?: return ProcessResult(w, h, null, null, null)

        val corners = ImageProcessing.getCornerPoints(largest)
        if (!sanityCheckCorners(corners)) {
            return ProcessResult(w, h, null, null, null)
        }

        val transform = Homography.findTransform(PROCESSING_SIZE, corners)
            ?: return ProcessResult(w, h, null, null, null)

        val gridLines = createGridLines(transform)

        val extractedGrey = Homography.extractSquare(image, PROCESSING_SIZE, transform)
        val extractedThresh = Homography.extractSquare(thresholded, PROCESSING_SIZE, transform)

        val boxes = ImageProcessing.extractBoxes(extractedGrey, extractedThresh)
        if (boxes.size <= MIN_BOXES) {
            return ProcessResult(w, h, corners, gridLines, null)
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
            createSolvedBoxes(solver, transform)
        } else {
            null
        }

        return ProcessResult(w, h, corners, gridLines, solvedBoxes)
    }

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

    private fun createGridLines(transform: HomographyTransform): List<LineSegment> {
        val boxSize = PROCESSING_SIZE / 9.0
        val lines = ArrayList<LineSegment>(16)
        for (l in 1 until 9) {
            val pos = l * boxSize
            val h1 = transform.transformPoint(0.0, pos)
            val h2 = transform.transformPoint(PROCESSING_SIZE.toDouble(), pos)
            lines.add(LineSegment(h1.first, h1.second, h2.first, h2.second))

            val v1 = transform.transformPoint(pos, 0.0)
            val v2 = transform.transformPoint(pos, PROCESSING_SIZE.toDouble())
            lines.add(LineSegment(v1.first, v1.second, v2.first, v2.second))
        }
        return lines
    }

    private fun createSolvedBoxes(
        solver: SudokuSolver,
        transform: HomographyTransform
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
                    x = center.first,
                    y = center.second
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
