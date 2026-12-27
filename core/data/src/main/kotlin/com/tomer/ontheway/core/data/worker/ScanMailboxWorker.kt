package com.tomer.ontheway.core.data.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.gmail.GmailApiException
import com.tomer.ontheway.core.data.notification.NotificationHelper
import com.tomer.ontheway.domain.usecase.AutoArchiveDeliveredPackagesUseCase
import com.tomer.ontheway.domain.usecase.BackfillStoreOrdersUseCase
import com.tomer.ontheway.domain.usecase.EnrichPackageDetailsUseCase
import com.tomer.ontheway.domain.usecase.PruneInvalidProductImagesUseCase
import com.tomer.ontheway.domain.usecase.PruneStaleSuggestionsUseCase
import com.tomer.ontheway.domain.usecase.RefreshResult
import com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase
import com.tomer.ontheway.domain.usecase.ScanMailboxUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Runs the initial/incremental mailbox scan in the background (SPEC.md section 4) so a large
 * mailbox that takes several minutes under Gmail's rate limits can keep going - and survive
 * process death - instead of being tied to a foreground screen staying open. Also used as the
 * periodic (every refresh-interval-minutes) worker, which additionally refreshes tracking status
 * (SPEC.md section 7: "same Worker as the email scan") and dispatches notifications.
 *
 * Re-requests Gmail access at the start of every run (not just once when "Scan now" was tapped):
 * WorkManager can retry this work much later (exponential backoff, or after the app process was
 * killed), and the in-memory access token held by [com.tomer.ontheway.core.data.auth.GmailAccessTokenHolder]
 * doesn't survive that.
 *
 * After a successful scan, also runs [PruneInvalidProductImagesUseCase], [EnrichPackageDetailsUseCase],
 * [PruneStaleSuggestionsUseCase], [RefreshTrackingUseCase] and [AutoArchiveDeliveredPackagesUseCase] -
 * all best-effort: a failure there is logged but never fails the worker, since the scan itself already succeeded and that result
 * shouldn't be thrown away over a follow-up step.
 */
@HiltWorker
class ScanMailboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanMailboxUseCase: ScanMailboxUseCase,
    private val backfillStoreOrdersUseCase: BackfillStoreOrdersUseCase,
    private val enrichPackageDetailsUseCase: EnrichPackageDetailsUseCase,
    private val pruneInvalidProductImagesUseCase: PruneInvalidProductImagesUseCase,
    private val pruneStaleSuggestionsUseCase: PruneStaleSuggestionsUseCase,
    private val refreshTrackingUseCase: RefreshTrackingUseCase,
    private val autoArchiveDeliveredPackagesUseCase: AutoArchiveDeliveredPackagesUseCase,
    private val authorizationManager: GmailAuthorizationManager,
    private val userPreferences: UserPreferences,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val userId = userPreferences.signedInEmail.first()
            ?: return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Not signed in"))

        return when (val outcome = authorizationManager.requestAccess()) {
            is GmailAuthorizationOutcome.Granted -> runScan(userId)
            is GmailAuthorizationOutcome.ConsentRequired ->
                Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Gmail access needs to be re-granted - open the app to sign in again"))
            is GmailAuthorizationOutcome.Failure ->
                Result.failure(workDataOf(KEY_ERROR_MESSAGE to outcome.message))
        }
    }

    private suspend fun runScan(userId: String): Result = try {
        val result = scanMailboxUseCase.scan(userId) { processed, total ->
            setProgress(workDataOf(KEY_PROCESSED to processed, KEY_TOTAL to total))
        }
        runStoreOrdersBackfillOnce(userId)
        runPruneInvalidProductImages(userId)
        runEnrichment(userId)
        runPrune(userId)
        val refreshResult = runRefresh(userId)
        runAutoArchive(userId)
        notificationHelper.notifyNewPackages(result.packagesCreated)
        notificationHelper.notifyNewSuggestions(result.suggestionsCreated, result.singleNewSuggestionId)
        // Both sources are real status transitions on existing packages, never backfill - see
        // ScanResult.statusChanges' and RefreshResult.statusChanges' own docs for why each is safe
        // to notify (and why BackfillEmailStatusUseCase/BackfillAmazonOrdersUseCase never produce one).
        result.statusChanges.forEach { notificationHelper.notifyStatusChange(it) }
        refreshResult.statusChanges.forEach { notificationHelper.notifyStatusChange(it) }
        // Deduped by package id for the result summary shown in the UI - a package could in theory
        // appear in both lists (an email-derived change during the scan, then a different
        // provider-derived change during the same run's refresh), and that's still one "updated
        // package" from the user's point of view.
        val updatedPackageCount = (result.statusChanges.map { it.packageId } + refreshResult.statusChanges.map { it.packageId }).distinct().size
        Result.success(
            workDataOf(
                KEY_EMAILS_SCANNED to result.emailsScanned,
                KEY_PACKAGES_CREATED to result.packagesCreated,
                KEY_SUGGESTIONS_CREATED to result.suggestionsCreated,
                KEY_PACKAGES_UPDATED to updatedPackageCount,
            ),
        )
    } catch (e: GmailApiException) {
        if (e.isRateLimited) Result.retry() else Result.failure(workDataOf(KEY_ERROR_MESSAGE to e.message))
    }

    /** Silent on purpose: these are orders the user already knows about, not news from this scan. */
    private suspend fun runStoreOrdersBackfillOnce(userId: String) {
        if (userPreferences.storeOrdersBackfilled.first()) return
        try {
            val created = backfillStoreOrdersUseCase.backfill(userId)
            userPreferences.setStoreOrdersBackfilled(true)
            Log.i(LOG_TAG, "Store orders catch-up opened $created package(s)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Store orders catch-up failed, will retry on the next scan: ${e.message}")
        }
    }

    private suspend fun runEnrichment(userId: String) {
        try {
            enrichPackageDetailsUseCase.enrich(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Package detail enrichment failed (scan result is unaffected): ${e.message}")
        }
    }

    private suspend fun runPruneInvalidProductImages(userId: String) {
        try {
            pruneInvalidProductImagesUseCase.prune(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Pruning invalid product images failed (scan result is unaffected): ${e.message}")
        }
    }

    private suspend fun runPrune(userId: String) {
        try {
            pruneStaleSuggestionsUseCase.prune(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Pruning stale suggestions failed (scan result is unaffected): ${e.message}")
        }
    }

    private suspend fun runRefresh(userId: String): RefreshResult = try {
        refreshTrackingUseCase.refresh(userId, userPreferences.emailCoverageThresholdDays.first())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG_TAG, "Tracking refresh failed (scan result is unaffected): ${e.message}")
        RefreshResult(emptyList())
    }

    private suspend fun runAutoArchive(userId: String) {
        try {
            autoArchiveDeliveredPackagesUseCase.run(userId, userPreferences.autoArchiveAfterDeliveryDays.first())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Auto-archive failed (scan result is unaffected): ${e.message}")
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "scan_mailbox"
        const val PERIODIC_UNIQUE_WORK_NAME = "periodic_scan_and_refresh"
        const val KEY_PROCESSED = "processed"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR_MESSAGE = "error_message"
        const val KEY_EMAILS_SCANNED = "emails_scanned"
        const val KEY_PACKAGES_CREATED = "packages_created"
        const val KEY_SUGGESTIONS_CREATED = "suggestions_created"
        const val KEY_PACKAGES_UPDATED = "packages_updated"
        private const val LOG_TAG = "ScanMailboxWorker"
    }
}
