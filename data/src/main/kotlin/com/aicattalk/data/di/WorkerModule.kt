package com.aicattalk.data.di

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aicattalk.data.worker.CleanupWorker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@Module
@InstallIn(SingletonComponent::class)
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
