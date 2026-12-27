package com.tomer.ontheway.core.data.usecase

import android.util.Log
import com.tomer.ontheway.domain.usecase.BackfillEmailStatusLogger
import javax.inject.Inject
import javax.inject.Singleton

/** Makes [com.tomer.ontheway.domain.usecase.BackfillEmailStatusUseCase]'s mailbox search debuggable via `adb logcat -s BackfillEmailStatus` on-device. */
@Singleton
class LogcatBackfillEmailStatusLogger @Inject constructor() : BackfillEmailStatusLogger {

    override fun onSearchResult(packageId: Long, trackingNumberValue: String, messageIds: List<String>) {
        Log.d(TAG, "package=$packageId trackingNumber=$trackingNumberValue -> ${messageIds.size} message(s): $messageIds")
    }

    override fun onEventsFound(packageId: Long, trackingNumberValue: String, count: Int) {
        Log.d(TAG, "package=$packageId trackingNumber=$trackingNumberValue -> $count new event(s)")
    }

    private companion object {
        const val TAG = "BackfillEmailStatus"
    }
}
