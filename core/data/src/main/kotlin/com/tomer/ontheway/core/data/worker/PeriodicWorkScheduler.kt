package com.tomer.ontheway.core.data.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * (Re)schedules the periodic email-scan-and-tracking-refresh worker (SPEC.md section 4/7: every
 * 15/30/60 minutes, configurable in settings). Uses [ExistingPeriodicWorkPolicy.UPDATE] so a
 * changed interval takes effect immediately instead of waiting for the current period to finish.
 */
@Singleton
class PeriodicWorkScheduler @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val workManager = WorkManager.getInstance(context)

    fun schedule(intervalMinutes: Int) {
        val request = PeriodicWorkRequestBuilder<ScanMailboxWorker>(
            intervalMinutes.toLong().coerceAtLeast(MIN_INTERVAL_MINUTES),
            TimeUnit.MINUTES,
        )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(ScanMailboxWorker.PERIODIC_UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val MIN_INTERVAL_MINUTES = 15L
    }
}
