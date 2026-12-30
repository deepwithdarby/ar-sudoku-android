package com.arsudoku.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PuzzleRecord(
    val id: Int,
    val title: String,
    val timestamp: String,
    val solved: Boolean,
    val imagePath: String,
    val previewDigits: String
)

/**
 * Lightweight local store for recently solved Sudoku photos and metadata.
 */
class PuzzleHistoryStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val historyDir: File = File(context.filesDir, "history").apply { mkdirs() }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTICS, value).apply()

    var autoSaveEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOSAVE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOSAVE, value).apply()

    fun loadAll(): List<PuzzleRecord> {
        val raw = prefs.getString(KEY_RECORDS, "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            return emptyList()
        }
        val list = ArrayList<PuzzleRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                PuzzleRecord(
                    id = obj.optInt("id"),
                    title = obj.optString("title"),
                    timestamp = obj.optString("timestamp"),
                    solved = obj.optBoolean("solved"),
                    imagePath = obj.optString("imagePath"),
                    previewDigits = obj.optString("previewDigits")
                )
            )
        }
        return list
    }

    fun save(bitmap: Bitmap, solved: Boolean, previewDigits: String): PuzzleRecord {
        val nextId = prefs.getInt(KEY_NEXT_ID, 1248)
        prefs.edit().putInt(KEY_NEXT_ID, nextId + 1).apply()

        val file = File(historyDir, "puzzle_$nextId.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }

        val fmt = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())
        val record = PuzzleRecord(
            id = nextId,
            title = "Sudoku #$nextId",
            timestamp = fmt.format(Date()),
            solved = solved,
            imagePath = file.absolutePath,
            previewDigits = previewDigits
        )

        val current = loadAll().toMutableList()
        current.add(0, record)

        // Keep at most 20 recent items to stay lightweight
        while (current.size > 20) {
            val removed = current.removeAt(current.lastIndex)
            File(removed.imagePath).delete()
        }

        persistList(current)
        return record
    }

    fun loadBitmap(record: PuzzleRecord): Bitmap? {
        val file = File(record.imagePath)
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    fun clearAll() {
        historyDir.listFiles()?.forEach { it.delete() }
        persistList(emptyList())
    }

    private fun persistList(list: List<PuzzleRecord>) {
        val arr = JSONArray()
        for (rec in list) {
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("title", rec.title)
                    put("timestamp", rec.timestamp)
                    put("solved", rec.solved)
                    put("imagePath", rec.imagePath)
                    put("previewDigits", rec.previewDigits)
                }
            )
        }
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "snap_sudoku_prefs"
        private const val KEY_RECORDS = "records"
        private const val KEY_NEXT_ID = "next_id"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_AUTOSAVE = "autosave"
    }
}
