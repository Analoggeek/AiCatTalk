package com.aicattalk.data.storage

import android.content.Context
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.storage.AudioStorageContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores user recordings (WAV, PCM16 mono) in app-private storage and builds
 * exportable conversation summaries in the app cache (shared through a
 * FileProvider, so no storage permission is required on any API level).
 *
 * Recordings are written **only** when the user enabled "Save recordings" and
 * the caller passes the explicit consent flag.
 */
@Singleton
class AudioStorage @Inject constructor(
    @ApplicationContext private val context: Context
) : AudioStorageContract {

    override fun saveRecording(
        samples: ShortArray,
        sampleRate: Int,
        conversationId: String,
        consentGiven: Boolean
    ): AudioStorageContract.SavedRecording? {
        if (!consentGiven || samples.isEmpty()) return null
        val dir = File(context.filesDir, "recordings/$conversationId").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val file = File(dir, "rec_$stamp.wav")
        return runCatching {
            RandomAccessFile(file, "rw").use { out ->
                out.write(wavHeader(samples.size, sampleRate))
                val bytes = ByteArray(samples.size * 2)
                for (i in samples.indices) {
                    val v = samples[i].toInt()
                    bytes[2 * i] = (v and 0xFF).toByte()
                    bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
                }
                out.write(bytes)
            }
            AudioStorageContract.SavedRecording(file, file.absolutePath)
        }.getOrNull()
    }

    override fun totalBytes(): Long {
        val dir = File(context.filesDir, "recordings")
        if (!dir.exists()) return 0
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    override fun clearAllRecordings(): Int {
        val dir = File(context.filesDir, "recordings")
        if (!dir.exists()) return 0
        val count = dir.walkTopDown().filter { it.isFile }.count()
        dir.deleteRecursively()
        return count
    }

    /** Deletes only regenerable cache (exports, temp files), never user recordings. */
    override fun clearCache(): Long {
        val before = cacheSizeBytes()
        val exports = File(context.cacheDir, "exports")
        exports.listFiles()?.forEach { it.delete() }
        context.cacheDir.walkTopDown().filter { it.isFile && it.parentFile?.name != "exports" }
            .filter { it.name.endsWith(".tmp") || it.name.startsWith("cattalk_") }
            .forEach { it.delete() }
        return before - cacheSizeBytes()
    }

    override fun cacheSizeBytes(): Long {
        val cache = context.cacheDir
        return cache.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /**
     * Writes a plain-text conversation summary into the app cache. The UI shares
     * it through a FileProvider, so the user controls the destination and the app
     * needs no storage permission on any API level.
     */
    override fun exportSummary(content: String, catName: String?, language: SupportedLanguage): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only keep the latest export
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeName = (catName ?: "cat").replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "cattalk_${safeName}_${language.code}_$stamp.txt")
        file.writeText(content)
        return file
    }

    override fun exists(path: String): Boolean = File(path).let { it.isFile && it.length() > 44 }

    private fun wavHeader(sampleCount: Int, sampleRate: Int): ByteArray {
        val dataSize = sampleCount * 2
        val out = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray())
        out.putInt(36 + dataSize)
        out.put("WAVE".toByteArray())
        out.put("fmt ".toByteArray())
        out.putInt(16)
        out.putShort(1)                       // PCM
        out.putShort(1)                       // mono
        out.putInt(sampleRate)
        out.putInt(sampleRate * 2)            // byte rate
        out.putShort(2)                       // block align
        out.putShort(16)                      // bits per sample
        out.put("data".toByteArray())
        out.putInt(dataSize)
        return out.array()
    }
}
