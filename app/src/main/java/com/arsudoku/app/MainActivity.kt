package com.arsudoku.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.arsudoku.app.ar.DigitClassifier
import com.arsudoku.app.ar.GrayImage
import com.arsudoku.app.ar.SudokuProcessor
import com.arsudoku.app.data.PuzzleHistoryStore
import com.arsudoku.app.data.PuzzleRecord
import com.arsudoku.app.ui.HistoryAdapter
import com.arsudoku.app.ui.MiniGridView
import com.arsudoku.app.ui.PressEffects
import com.arsudoku.app.ui.VintageTextureFactory
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private enum class Screen { HOME, HISTORY, ABOUT, RESULT }

    // Screen containers
    private lateinit var homeView: View
    private lateinit var historyView: View
    private lateinit var aboutView: View
    private lateinit var resultView: View
    private var currentScreen: Screen = Screen.HOME

    // Home widgets
    private lateinit var recentMiniGrid: MiniGridView
    private lateinit var recentDate: TextView
    private lateinit var recentTitle: TextView
    private lateinit var recentBadgeIcon: ImageView
    private lateinit var recentBadgeText: TextView
    private lateinit var recentCard: View
    private lateinit var recentPlayButton: ImageButton
    private var latestRecord: PuzzleRecord? = null

    // History widgets
    private lateinit var historyRecycler: RecyclerView
    private lateinit var historyEmptyText: TextView
    private lateinit var historyAdapter: HistoryAdapter

    // Result widgets
    private lateinit var photoImageView: ImageView
    private lateinit var overlayView: OverlayView
    private lateinit var resultStatusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var resultUploadButton: MaterialButton
    private lateinit var resultCaptureButton: MaterialButton

    // Bottom navigation
    private lateinit var navHome: LinearLayout
    private lateinit var navHistory: LinearLayout
    private lateinit var navAbout: LinearLayout
    private lateinit var navIndicator: View

    private lateinit var historyStore: PuzzleHistoryStore
    private lateinit var workerExecutor: ExecutorService
    private var classifier: DigitClassifier? = null
    private var processor: SudokuProcessor? = null
    private var capturedPhotoUri: Uri? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processPhotoUri(uri, saveToHistory = true)
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            capturedPhotoUri?.let { processPhotoUri(it, saveToHistory = true) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        historyStore = PuzzleHistoryStore(this)
        PressEffects.hapticsEnabled = historyStore.hapticsEnabled
        workerExecutor = Executors.newSingleThreadExecutor()

        // Apply crisp procedural vintage paper / charcoal textures
        findViewById<ImageView>(R.id.paperBackground)
            .setImageBitmap(VintageTextureFactory.createPaperBackground())
        findViewById<ImageView>(R.id.navBarBg)
            .setImageBitmap(VintageTextureFactory.createNavBarBackground())
        findViewById<ImageView>(R.id.uploadCardBg)
            .setImageBitmap(VintageTextureFactory.createActionCardBackground(isRightCard = false))
        findViewById<ImageView>(R.id.captureCardBg)
            .setImageBitmap(VintageTextureFactory.createActionCardBackground(isRightCard = true))

        bindViews()
        setupListeners()
        refreshRecentAndHistory()

        // Initialize TFLite classifier
        try {
            val dc = DigitClassifier(this)
            classifier = dc
            processor = SudokuProcessor(dc)
        } catch (e: Exception) {
            resultStatusText.text = getString(R.string.model_load_error, e.message ?: "unknown")
        }

        // Play subtle staggered entrance animations so Home feels alive
        PressEffects.animateEntrance(findViewById(R.id.topBar), delayMs = 0L, offsetY = 18f)
        PressEffects.animateEntrance(findViewById(R.id.heroSection), delayMs = 60L, offsetY = 28f)
        PressEffects.animateEntrance(findViewById(R.id.uploadCard), delayMs = 140L, offsetY = 36f)
        PressEffects.animateEntrance(findViewById(R.id.captureCard), delayMs = 210L, offsetY = 36f)
        PressEffects.animateEntrance(findViewById(R.id.recentHeader), delayMs = 270L, offsetY = 22f)
        PressEffects.animateEntrance(recentCard, delayMs = 320L, offsetY = 22f)

        // Position bottom nav underline under Home once laid out
        navHome.post { moveNavIndicator(0, animate = false) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentScreen != Screen.HOME) {
                    showScreen(Screen.HOME)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun bindViews() {
        homeView = findViewById(R.id.homeView)
        historyView = findViewById(R.id.historyView)
        aboutView = findViewById(R.id.aboutView)
        resultView = findViewById(R.id.resultView)

        recentMiniGrid = findViewById(R.id.recentMiniGrid)
        recentDate = findViewById(R.id.recentDate)
        recentTitle = findViewById(R.id.recentTitle)
        recentBadgeIcon = findViewById(R.id.recentBadgeIcon)
        recentBadgeText = findViewById(R.id.recentBadgeText)
        recentCard = findViewById(R.id.recentCard)
        recentPlayButton = findViewById(R.id.recentPlayButton)

        historyRecycler = findViewById(R.id.historyRecycler)
        historyEmptyText = findViewById(R.id.historyEmptyText)
        historyAdapter = HistoryAdapter { record -> openSavedRecord(record) }
        historyRecycler.layoutManager = LinearLayoutManager(this)
        historyRecycler.adapter = historyAdapter

        photoImageView = findViewById(R.id.photoImageView)
        overlayView = findViewById(R.id.overlayView)
        resultStatusText = findViewById(R.id.resultStatusText)
        progressBar = findViewById(R.id.progressBar)
        resultUploadButton = findViewById(R.id.resultUploadButton)
        resultCaptureButton = findViewById(R.id.resultCaptureButton)

        navHome = findViewById(R.id.navHome)
        navHistory = findViewById(R.id.navHistory)
        navAbout = findViewById(R.id.navAbout)
        navIndicator = findViewById(R.id.navIndicator)
    }

    private fun setupListeners() {
        val uploadCard = findViewById<View>(R.id.uploadCard)
        val captureCard = findViewById<View>(R.id.captureCard)
        val settingsButton = findViewById<ImageButton>(R.id.settingsButton)
        val viewAllButton = findViewById<View>(R.id.viewAllButton)
        val resultBackButton = findViewById<ImageButton>(R.id.resultBackButton)

        PressEffects.applyTactilePress(uploadCard, 0.94f) { launchGallery() }
        PressEffects.applyTactilePress(captureCard, 0.94f) { launchCamera() }
        PressEffects.applyTactilePress(settingsButton, 0.85f) {
            settingsButton.animate().rotationBy(90f).setDuration(300L)
                .setInterpolator(OvershootInterpolator(1.6f)).start()
            showSettingsDialog()
        }
        PressEffects.applyTactilePress(viewAllButton, 0.92f) { showScreen(Screen.HISTORY) }
        PressEffects.applyTactilePress(recentCard, 0.97f) {
            latestRecord?.let { openSavedRecord(it) } ?: launchGallery()
        }
        PressEffects.applyTactilePress(recentPlayButton, 0.88f) {
            latestRecord?.let { openSavedRecord(it) } ?: launchGallery()
        }

        PressEffects.applyTactilePress(resultBackButton, 0.88f) { showScreen(Screen.HOME) }
        PressEffects.applyTactilePress(resultUploadButton, 0.94f) { launchGallery() }
        PressEffects.applyTactilePress(resultCaptureButton, 0.94f) { launchCamera() }

        PressEffects.applyTactilePress(navHome, 0.93f) { showScreen(Screen.HOME) }
        PressEffects.applyTactilePress(navHistory, 0.93f) { showScreen(Screen.HISTORY) }
        PressEffects.applyTactilePress(navAbout, 0.93f) { showScreen(Screen.ABOUT) }
    }

    private fun showScreen(target: Screen) {
        if (target == currentScreen && target != Screen.RESULT) return
        currentScreen = target

        val views = mapOf(
            Screen.HOME to homeView,
            Screen.HISTORY to historyView,
            Screen.ABOUT to aboutView,
            Screen.RESULT to resultView
        )

        views.forEach { (screen, view) ->
            if (screen == target) {
                view.visibility = View.VISIBLE
                view.alpha = 0f
                view.translationY = 18f
                view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(240L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            } else {
                view.visibility = View.GONE
            }
        }

        val activeTab = when (target) {
            Screen.HOME -> 0
            Screen.HISTORY -> 1
            Screen.ABOUT -> 2
            Screen.RESULT -> 0
        }
        updateNavSelection(activeTab)
        moveNavIndicator(activeTab, animate = true)

        if (target == Screen.HISTORY || target == Screen.HOME) {
            refreshRecentAndHistory()
        }
    }

    private fun updateNavSelection(activeIndex: Int) {
        navHome.animate().alpha(if (activeIndex == 0) 1f else 0.62f).setDuration(180L).start()
        navHistory.animate().alpha(if (activeIndex == 1) 1f else 0.62f).setDuration(180L).start()
        navAbout.animate().alpha(if (activeIndex == 2) 1f else 0.62f).setDuration(180L).start()
    }

    private fun moveNavIndicator(tabIndex: Int, animate: Boolean) {
        val targetTab = when (tabIndex) {
            1 -> navHistory
            2 -> navAbout
            else -> navHome
        }
        val targetX = targetTab.left + (targetTab.width - navIndicator.width) * 0.5f
        if (animate) {
            navIndicator.animate()
                .translationX(targetX)
                .setDuration(240L)
                .setInterpolator(OvershootInterpolator(1.2f))
                .start()
        } else {
            navIndicator.translationX = targetX
        }
    }

    private fun launchGallery() {
        pickMediaLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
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

    private fun openSavedRecord(record: PuzzleRecord) {
        showScreen(Screen.RESULT)
        setLoading(true)
        resultStatusText.text = getString(R.string.solving_label)
        overlayView.updateResult(null)

        workerExecutor.execute {
            val bitmap = historyStore.loadBitmap(record)
            if (bitmap == null) {
                runOnUiThread {
                    setLoading(false)
                    resultStatusText.text = getString(R.string.image_error_label, "file missing")
                }
                return@execute
            }
            val proc = processor
            val result = proc?.process(bitmapToGray(bitmap))
            runOnUiThread {
                setLoading(false)
                photoImageView.setImageBitmap(bitmap)
                overlayView.updateResult(result)
                resultStatusText.text = when {
                    result?.solvedBoxes != null -> "${record.title} • ${getString(R.string.solved_label)}"
                    result?.corners != null -> getString(R.string.solve_failed_label)
                    else -> getString(R.string.grid_not_found_label)
                }
            }
        }
    }

    private fun processPhotoUri(uri: Uri, saveToHistory: Boolean) {
        val proc = processor ?: run {
            showScreen(Screen.RESULT)
            resultStatusText.text = getString(R.string.model_load_error, "not initialized")
            return
        }

        showScreen(Screen.RESULT)
        setLoading(true)
        resultStatusText.text = getString(R.string.solving_label)
        overlayView.updateResult(null)

        workerExecutor.execute {
            try {
                val bitmap = loadScaledOrientedBitmap(uri, MAX_PROCESSING_DIM)
                    ?: throw IllegalStateException("Could not decode image")

                val gray = bitmapToGray(bitmap)
                val result = proc.process(gray)
                val isSolved = result.solvedBoxes != null

                if (saveToHistory && historyStore.autoSaveEnabled && result.corners != null) {
                    historyStore.save(
                        bitmap = bitmap,
                        solved = isSolved,
                        previewDigits = result.previewDigits ?: ""
                    )
                }

                runOnUiThread {
                    setLoading(false)
                    photoImageView.setImageBitmap(bitmap)
                    overlayView.updateResult(result)
                    resultStatusText.text = when {
                        isSolved -> getString(R.string.solved_label)
                        result.corners != null -> getString(R.string.solve_failed_label)
                        else -> getString(R.string.grid_not_found_label)
                    }
                    refreshRecentAndHistory()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setLoading(false)
                    resultStatusText.text = getString(R.string.image_error_label, e.message ?: "unknown")
                }
            }
        }
    }

    private fun refreshRecentAndHistory() {
        val records = historyStore.loadAll()
        latestRecord = records.firstOrNull()

        val rec = latestRecord
        if (rec != null) {
            recentMiniGrid.setDigits(rec.previewDigits)
            recentDate.text = rec.timestamp
            recentTitle.text = rec.title
            recentBadgeText.setText(if (rec.solved) R.string.solved_badge else R.string.unsolved_badge)
            recentBadgeIcon.alpha = if (rec.solved) 1f else 0.35f
        } else {
            // Show the classic reference sample card before the user scans their first puzzle
            recentMiniGrid.setDigits(MiniGridView.DEFAULT_PREVIEW)
            recentDate.setText(R.string.sample_date)
            recentTitle.setText(R.string.sample_title)
            recentBadgeText.setText(R.string.solved_badge)
            recentBadgeIcon.alpha = 1f
        }

        historyAdapter.submitList(records)
        historyEmptyText.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        historyRecycler.visibility = if (records.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val switchHaptics = view.findViewById<SwitchMaterial>(R.id.switchHaptics)
        val switchAutoSave = view.findViewById<SwitchMaterial>(R.id.switchAutoSave)
        val btnClear = view.findViewById<MaterialButton>(R.id.btnClearHistory)

        switchHaptics.isChecked = historyStore.hapticsEnabled
        switchAutoSave.isChecked = historyStore.autoSaveEnabled

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        switchHaptics.setOnCheckedChangeListener { _, checked ->
            historyStore.hapticsEnabled = checked
            PressEffects.hapticsEnabled = checked
        }
        switchAutoSave.setOnCheckedChangeListener { _, checked ->
            historyStore.autoSaveEnabled = checked
        }
        PressEffects.applyTactilePress(btnClear, 0.94f) {
            historyStore.clearAll()
            refreshRecentAndHistory()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun loadScaledOrientedBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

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
        resultUploadButton.isEnabled = !loading
        resultCaptureButton.isEnabled = !loading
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
