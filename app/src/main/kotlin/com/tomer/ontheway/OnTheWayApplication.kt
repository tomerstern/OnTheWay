package com.tomer.ontheway

import android.app.Application
import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tomer.ontheway.core.data.cleanup.OldPackageCleanup
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.locale.AppLocale
import com.tomer.ontheway.core.data.notification.NotificationHelper
import com.tomer.ontheway.core.data.privacy.SnippetPrivacyCleanup
import com.tomer.ontheway.core.data.worker.PeriodicWorkScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class OnTheWayApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    lateinit var periodicWorkScheduler: PeriodicWorkScheduler

    @Inject
    lateinit var userPreferences: UserPreferences

    @Inject
    lateinit var snippetPrivacyCleanup: SnippetPrivacyCleanup

    @Inject
    lateinit var oldPackageCleanup: OldPackageCleanup

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        notificationHelper.createChannels()
        // Idempotent (ExistingPeriodicWorkPolicy.UPDATE) - harmless to re-affirm on every process
        // start, and this is what makes the schedule survive a device reboot or app update without
        // needing a BOOT_COMPLETED receiver (WorkManager itself persists across those).
        CoroutineScope(Dispatchers.IO).launch {
            periodicWorkScheduler.schedule(userPreferences.refreshIntervalMinutes.first())
        }
        CoroutineScope(Dispatchers.IO).launch {
            snippetPrivacyCleanup.runIfNeeded()
        }
        CoroutineScope(Dispatchers.IO).launch {
            oldPackageCleanup.runIfNeeded()
        }
    }
}
