package com.arsudoku.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Size
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.arsudoku.app.ar.DigitClassifier
import com.arsudoku.app.ar.GrayImage
import com.arsudoku.app.ar.SudokuProcessor
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var frozenImageView: ImageView
    private lateinit var overlayView: OverlayView
    private lateinit var statusText: TextView
    private lateinit var torchButton: FloatingActionButton
    private lateinit var freezeButton: FloatingActionButton

    private lateinit var analysisExecutor: ExecutorService
    private var classifier: DigitClassifier? = null
    private var processor: SudokuProcessor? = null
    private var camera: Camera? = null

    @Volatile
    private var isTorchOn = false

    @Volatile
    private var isFrozen = false

    @Volatile
    private var freezeRequested = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            statusText.text = getString(R.string.camera_permission_required)
            statusText.visibility = View.VISIBLE
            Toast.makeText(this, R.string.camera_permission_required, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        frozenImageView = findViewById(R.id.frozenImageView)
        overlayView = findViewById(R.id.overlayView)
        statusText = findViewById(R.id.statusText)
        torchButton = findViewById(R.id.torchButton)
        freezeButton = findViewById(R.id.freezeButton)

        analysisExecutor = Executors.newSingleThreadExecutor()

        try {
            val dc = DigitClassifier(this)
            classifier = dc
            processor = SudokuProcessor(dc)
        } catch (e: Exception) {
            statusText.text = getString(R.string.model_load_error, e.message ?: "unknown")
            statusText.visibility = View.VISIBLE
        }

        torchButton.setOnClickListener { toggleTorch() }
        freezeButton.setOnClickListener { toggleFreeze() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) {
            Toast.makeText(this, R.string.flash_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        isTorchOn = !isTorchOn
        cam.cameraControl.enableTorch(isTorchOn)
        torchButton.setImageResource(if (isTorchOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off)
    }

    private fun toggleFreeze() {
        if (!isFrozen) {
            isFrozen = true
            freezeRequested = true
            freezeButton.setImageResource(R.drawable.ic_play)
            statusText.text = getString(R.string.paused_label)
            statusText.visibility = View.VISIBLE
        } else {
            isFrozen = false
            freezeRequested = false
            frozenImageView.visibility = View.GONE
            frozenImageView.setImageBitmap(null)
            freezeButton.setImageResource(R.drawable.ic_pause)
            statusText.visibility = View.GONE
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            val imageAnalysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(640, 480))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                analyzeFrame(imageProxy)
            }

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
                val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
                torchButton.visibility = if (hasFlash) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                Toast.makeText(this, "Camera failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(imageProxy: ImageProxy) {
        try {
            if (isFrozen && !freezeRequested) {
                return
            }

            val proc = processor ?: return
            val gray = extractRotatedYPlane(imageProxy)

            if (freezeRequested) {
                freezeRequested = false
                val snapshot = grayToBitmap(gray)
                val result = proc.process(gray)
                runOnUiThread {
                    if (isFrozen) {
                        frozenImageView.setImageBitmap(snapshot)
                        frozenImageView.visibility = View.VISIBLE
                        overlayView.updateResult(result)
                    }
                }
                return
            }

            val result = proc.process(gray)
            overlayView.updateResult(result)
        } finally {
            imageProxy.close()
        }
    }

    /**
     * Extracts the Y (luminance / greyscale) plane from YUV_420_888 and rotates it
     * so coordinates match the upright portrait screen orientation.
     */
    private fun extractRotatedYPlane(imageProxy: ImageProxy): GrayImage {
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = imageProxy.width
        val h = imageProxy.height
        val rotation = imageProxy.imageInfo.rotationDegrees

        val raw = ByteArray(w * h)
        var dst = 0
        for (y in 0 until h) {
            val rowOffset = y * rowStride
            for (x in 0 until w) {
                raw[dst++] = buffer.get(rowOffset + x * pixelStride)
            }
        }

        return when (rotation) {
            90 -> {
                val out = ByteArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val nx = h - 1 - y
                        val ny = x
                        out[ny * h + nx] = raw[y * w + x]
                    }
                }
                GrayImage(out, h, w)
            }
            180 -> {
                val out = ByteArray(w * h)
                val total = w * h
                for (i in 0 until total) {
                    out[total - 1 - i] = raw[i]
                }
                GrayImage(out, w, h)
            }
            270 -> {
                val out = ByteArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val nx = y
                        val ny = w - 1 - x
                        out[ny * h + nx] = raw[y * w + x]
                    }
                }
                GrayImage(out, h, w)
            }
            else -> GrayImage(raw, w, h)
        }
    }

    private fun grayToBitmap(gray: GrayImage): Bitmap {
        val count = gray.width * gray.height
        val pixels = IntArray(count)
        val bytes = gray.bytes
        for (i in 0 until count) {
            val v = bytes[i].toInt() and 0xFF
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, gray.width, gray.height, Bitmap.Config.ARGB_8888)
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
        classifier?.close()
    }
}
