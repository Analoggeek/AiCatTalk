package com.aicattalk.data.di

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aicattalk.data.worker.CleanupWorker
import java.util.concurrent.TimeUnit

/**
 * Not a Hilt module: nothing here is injected. It is the single place that owns
 * the cleanup schedule, called once from [com.aicattalk.app.CatTalkApplication].
 * Worker construction itself goes through `HiltWorkerFactory`, which the
 * Application installs as WorkManager's Configuration.
 */
object WorkerModule {

    /** Scheduled once from the Application class. */
    fun scheduleCleanup(context: Context) {
        val request = PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS)
            .addTag(CleanupWorker.NAME)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(CleanupWorker.NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
