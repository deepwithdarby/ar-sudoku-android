package com.arsudoku.app.ar

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * TensorFlow Lite OCR classifier for digits 1..9 using the converted 20x20 CNN model.
 */
class DigitClassifier(context: Context, modelAssetName: String = "sudoku_model.tflite") {

    private val interpreter: Interpreter
    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(4 * IMAGE_SIZE * IMAGE_SIZE)
        .order(ByteOrder.nativeOrder())
    private val outputArray = Array(1) { FloatArray(NUM_CLASSES) }
    private val resized = FloatArray(IMAGE_SIZE * IMAGE_SIZE)

    init {
        val options = Interpreter.Options().apply {
            setNumThreads(2)
        }
        interpreter = Interpreter(loadModelFile(context, modelAssetName), options)
    }

    private fun loadModelFile(context: Context, assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        FileInputStream(afd.fileDescriptor).use { fis ->
            val channel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    fun classifyBoxes(boxes: List<PuzzleBox>) {
        for (box in boxes) {
            box.contents = classify(box.numberImage)
        }
    }

    fun classify(image: GrayImage): Int {
        resizeBilinear(image, resized)

        // Normalize to zero mean and unit variance (matches training & TF.js pipeline)
        var sum = 0.0
        for (v in resized) sum += v
        val mean = (sum / resized.size).toFloat()

        var varSum = 0.0
        for (v in resized) {
            val d = v - mean
            varSum += d * d
        }
        val std = sqrt(varSum / resized.size).toFloat().coerceAtLeast(1e-5f)

        inputBuffer.rewind()
        for (v in resized) {
            inputBuffer.putFloat((v - mean) / std)
        }

        interpreter.run(inputBuffer, outputArray)

        val probs = outputArray[0]
        var bestIdx = 0
        var bestVal = probs[0]
        for (i in 1 until NUM_CLASSES) {
            if (probs[i] > bestVal) {
                bestVal = probs[i]
                bestIdx = i
            }
        }
        return bestIdx + 1 // classes are 1..9
    }

    private fun resizeBilinear(src: GrayImage, dst: FloatArray) {
        val sw = src.width
        val sh = src.height
        val bytes = src.bytes

        val scaleX = sw.toFloat() / IMAGE_SIZE
        val scaleY = sh.toFloat() / IMAGE_SIZE

        for (y in 0 until IMAGE_SIZE) {
            val srcY = (y * scaleY).coerceAtMost((sh - 1).toFloat())
            val y0 = floor(srcY).toInt()
            val y1 = (y0 + 1).coerceAtMost(sh - 1)
            val dy = srcY - y0

            for (x in 0 until IMAGE_SIZE) {
                val srcX = (x * scaleX).coerceAtMost((sw - 1).toFloat())
                val x0 = floor(srcX).toInt()
                val x1 = (x0 + 1).coerceAtMost(sw - 1)
                val dx = srcX - x0

                val p00 = bytes[y0 * sw + x0].toInt() and 0xFF
                val p10 = bytes[y0 * sw + x1].toInt() and 0xFF
                val p01 = bytes[y1 * sw + x0].toInt() and 0xFF
                val p11 = bytes[y1 * sw + x1].toInt() and 0xFF

                val top = p00 + (p10 - p00) * dx
                val bottom = p01 + (p11 - p01) * dx
                dst[y * IMAGE_SIZE + x] = top + (bottom - top) * dy
            }
        }
    }

    fun close() {
        interpreter.close()
    }

    companion object {
        private const val IMAGE_SIZE = 20
        private const val NUM_CLASSES = 9
    }
}
