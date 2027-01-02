package com.tomer.ontheway.core.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.gmail.GmailApiException
import com.tomer.ontheway.domain.usecase.BackfillAmazonOrdersUseCase
import com.tomer.ontheway.domain.usecase.BackfillEmailStatusUseCase
import com.tomer.ontheway.domain.usecase.BackfillStoreOrdersUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Runs [BackfillEmailStatusUseCase], [BackfillAmazonOrdersUseCase] and [BackfillStoreOrdersUseCase] as a one-off background job
 * (triggered from Settings - "רענן היסטוריה מהמיילים"), the same way "Scan now" runs
 * [ScanMailboxWorker]: it needs a fresh Gmail access token and can take a while across every
 * package's tracking number(s), so it shouldn't be tied to a foreground screen staying open. The
 * use cases are bundled under this one existing entry point rather than a second worker/button,
 * since all are "re-scan the mailbox for things the normal incremental scan already passed over".
 */
@HiltWorker
class BackfillEmailStatusWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val backfillEmailStatusUseCase: BackfillEmailStatusUseCase,
    private val backfillAmazonOrdersUseCase: BackfillAmazonOrdersUseCase,
    private val backfillStoreOrdersUseCase: BackfillStoreOrdersUseCase,
    private val authorizationManager: GmailAuthorizationManager,
    private val userPreferences: UserPreferences,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val userId = userPreferences.userId.first()
        if (userId == null || userPreferences.signedInEmail.first() == null) {
            return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Not signed in"))
        }

        return backfillWithGmail(userId, mayRenewToken = true)
    }

    private suspend fun backfillWithGmail(userId: String, mayRenewToken: Boolean): Result =
        when (val outcome = authorizationManager.requestAccess()) {
            is GmailAuthorizationOutcome.Granted -> runBackfill(userId, mayRenewToken)
            is GmailAuthorizationOutcome.ConsentRequired ->
                Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Gmail access needs to be re-granted - open the app to sign in again"))
            is GmailAuthorizationOutcome.Failure ->
                Result.failure(workDataOf(KEY_ERROR_MESSAGE to outcome.message))
        }

    private suspend fun runBackfill(userId: String, mayRenewToken: Boolean): Result = try {
        backfillEmailStatusUseCase.backfill(userId)
        backfillAmazonOrdersUseCase.backfill(userId)
        backfillStoreOrdersUseCase.backfill(userId)
        Result.success()
    } catch (e: GmailApiException) {
        when {
            e.isRateLimited -> Result.retry()
            e.isTokenRejected && mayRenewToken -> backfillWithGmail(userId, mayRenewToken = false)
            else -> Result.failure(workDataOf(KEY_ERROR_MESSAGE to e.message))
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "backfill_email_status"
        const val KEY_ERROR_MESSAGE = "error_message"
    }
}
