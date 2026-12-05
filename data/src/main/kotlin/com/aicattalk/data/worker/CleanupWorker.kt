package com.aicattalk.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aicattalk.data.storage.AudioStorage
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Periodic maintenance: deletes orphaned recordings (rows that were removed
 * while "save recordings" was on) and trims the export cache. Runs in
 * WorkManager so it survives app death and respects Doze.
 */
@HiltWorker
class CleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val audioStorage: AudioStorage
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = runCatching {
        // Exports are cache-only; the fresh one is regenerated on demand.
        java.io.File(applicationContext.cacheDir, "exports").listFiles()?.forEach { it.delete() }
        // Trim oldest recordings first, recomputing the total as we go, until the
        // directory is back under the cap. Deleting never fails the worker.
        val dir = java.io.File(applicationContext.filesDir, "recordings")
        if (audioStorage.totalBytes() > MAX_CACHE_BYTES) {
            val oldestFirst = dir.walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }
            var total = audioStorage.totalBytes()
            for (file in oldestFirst) {
                if (total <= MAX_CACHE_BYTES) break
                val length = file.length()
                if (file.delete()) total -= length
            }
        }
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        const val NAME = "cattalk_cleanup"
        private const val MAX_CACHE_BYTES = 50L * 1024 * 1024
    }
}
