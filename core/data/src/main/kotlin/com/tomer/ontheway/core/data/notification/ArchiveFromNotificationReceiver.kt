package com.tomer.ontheway.core.data.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.tomer.ontheway.domain.repository.PackageRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The "Archive" action button on a Delivered notification (SPEC.md section 8) - archives without opening the app. */
@AndroidEntryPoint
class ArchiveFromNotificationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var packageRepository: PackageRepository

    override fun onReceive(context: Context, intent: Intent) {
        val packageId = intent.getLongExtra(NotificationDeepLink.EXTRA_OPEN_PACKAGE_ID, -1L)
        if (packageId == -1L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                packageRepository.archive(packageId)
                NotificationManagerCompat.from(context).cancel(NotificationHelper.PACKAGE_STATUS_NOTIFICATION_ID_BASE + packageId.toInt())
            } finally {
                pendingResult.finish()
            }
        }
    }
}
