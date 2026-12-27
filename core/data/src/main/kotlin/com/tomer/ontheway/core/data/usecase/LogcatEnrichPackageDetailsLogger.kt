package com.tomer.ontheway.core.data.usecase

import android.util.Log
import com.tomer.ontheway.domain.usecase.EnrichPackageDetailsLogger
import javax.inject.Inject
import javax.inject.Singleton

/** Makes [com.tomer.ontheway.domain.usecase.EnrichPackageDetailsUseCase]'s mailbox search debuggable via `adb logcat` on-device, without putting android.util.Log in :core:domain. */
@Singleton
class LogcatEnrichPackageDetailsLogger @Inject constructor() : EnrichPackageDetailsLogger {

    override fun onSearchResult(packageId: Long, searchTerms: List<String>, messageIds: List<String>) {
        Log.d(TAG, "package=$packageId searchTerms=$searchTerms -> ${messageIds.size} message(s): $messageIds")
    }

    override fun onEmailExamined(
        packageId: Long,
        messageId: String,
        senderEmail: String,
        matchedStoreId: String?,
        newProductName: String?,
        newImageUrl: String?,
        newStoreId: String?,
    ) {
        Log.d(
            TAG,
            "package=$packageId email=$messageId from=$senderEmail matchedStore=$matchedStoreId -> " +
                "productName=$newProductName imageUrl=$newImageUrl storeId=$newStoreId",
        )
    }

    private companion object {
        const val TAG = "EnrichPackageDetails"
    }
}
