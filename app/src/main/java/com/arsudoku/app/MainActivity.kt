package com.arsudoku.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.arsudoku.app.ar.DigitClassifier
import com.arsudoku.app.ar.GrayImage
import com.arsudoku.app.ar.SudokuProcessor
import com.google.android.material.button.MaterialButton
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var photoImageView: ImageView
    private lateinit var overlayView: OverlayView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var pickPhotoButton: MaterialButton
    private lateinit var takePhotoButton: MaterialButton

    private lateinit var workerExecutor: ExecutorService
    private var classifier: DigitClassifier? = null
    private var processor: SudokuProcessor? = null
    private var capturedPhotoUri: Uri? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processPhotoUri(uri)
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            capturedPhotoUri?.let { processPhotoUri(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        photoImageView = findViewById(R.id.photoImageView)
        overlayView = findViewById(R.id.overlayView)
        statusText = findViewById(R.id.statusText)
        progressBar = findViewById(R.id.progressBar)
        pickPhotoButton = findViewById(R.id.pickPhotoButton)
        takePhotoButton = findViewById(R.id.takePhotoButton)

        workerExecutor = Executors.newSingleThreadExecutor()

        try {
            val dc = DigitClassifier(this)
            classifier = dc
            processor = SudokuProcessor(dc)
        } catch (e: Exception) {
            showStatus(getString(R.string.model_load_error, e.message ?: "unknown"))
        }

        pickPhotoButton.setOnClickListener {
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        takePhotoButton.setOnClickListener {
            launchCamera()
        }

        showStatus(getString(R.string.empty_prompt))
    }

    private fun launchCamera() {
        val photoFile = File(cacheDir, "sudoku_capture.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.fileprovider",
            photoFile
        )
        capturedPhotoUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun processPhotoUri(uri: Uri) {
        val proc = processor ?: run {
            showStatus(getString(R.string.model_load_error, "not initialized"))
            return
        }

        setLoading(true)
        showStatus(getString(R.string.solving_label))
        overlayView.updateResult(null)

        workerExecutor.execute {
            try {
                val bitmap = loadScaledOrientedBitmap(uri, MAX_PROCESSING_DIM)
                    ?: throw IllegalStateException("Could not decode image")

                val gray = bitmapToGray(bitmap)
                val result = proc.process(gray)

                runOnUiThread {
                    setLoading(false)
                    photoImageView.setImageBitmap(bitmap)
                    overlayView.updateResult(result)

                    when {
                        result.solvedBoxes != null -> showStatus(getString(R.string.solved_label))
                        result.corners != null -> showStatus(getString(R.string.solve_failed_label))
                        else -> showStatus(getString(R.string.grid_not_found_label))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setLoading(false)
                    showStatus(getString(R.string.image_error_label, e.message ?: "unknown"))
                }
            }
        }
    }

    private fun loadScaledOrientedBitmap(uri: Uri, maxDim: Int): Bitmap? {
        // 1. Read bounds only
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        // 2. Compute power-of-2 sample size to avoid OOM on large gallery images
        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        // 3. Read EXIF orientation
        val rotationDegrees = contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f

        val rotated = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            val r = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (r !== decoded) decoded.recycle()
            r
        } else {
            decoded
        }

        // 4. Final scale so longest side equals at most maxDim
        val longest = max(rotated.width, rotated.height)
        return if (longest > maxDim) {
            val ratio = maxDim.toFloat() / longest.toFloat()
            val tw = (rotated.width * ratio).roundToInt().coerceAtLeast(1)
            val th = (rotated.height * ratio).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(rotated, tw, th, true)
            if (scaled !== rotated) rotated.recycle()
            scaled
        } else {
            rotated
        }
    }

    private fun bitmapToGray(bitmap: Bitmap): GrayImage {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
            out[i] = lum.toByte()
        }
        return GrayImage(out, w, h)
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        pickPhotoButton.isEnabled = !loading
        takePhotoButton.isEnabled = !loading
    }

    private fun showStatus(message: String) {
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        workerExecutor.shutdown()
        classifier?.close()
    }

    companion object {
        private const val MAX_PROCESSING_DIM = 960
    }
}
