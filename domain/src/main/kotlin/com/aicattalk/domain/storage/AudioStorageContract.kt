package com.aicattalk.domain.storage

import com.aicattalk.core.model.SupportedLanguage
import java.io.File

/**
 * App-private storage for user recordings and exported summaries.
 *
 * Implementations must write nothing unless the caller passes
 * `consentGiven = true`, which mirrors the "Save recordings" setting. No audio
 * is ever uploaded; this is local storage only.
 */
interface AudioStorageContract {

    data class SavedRecording(val file: File, val displayPath: String)

    /** @return null when saving is not permitted or the buffer is empty. */
    fun saveRecording(
        samples: ShortArray,
        sampleRate: Int,
        conversationId: String,
        consentGiven: Boolean
    ): SavedRecording?

    fun totalBytes(): Long

    /** Deletes every saved recording. @return number of files removed. */
    fun clearAllRecordings(): Int

    /** Deletes only regenerable cache (exports, temp files), never user recordings. */
    fun clearCache(): Long

    fun cacheSizeBytes(): Long

    /** Writes a shareable plain-text export into the app cache. */
    fun exportSummary(content: String, catName: String?, language: SupportedLanguage): File

    /** True when this path exists and can be replayed. */
    fun exists(path: String): Boolean
}
