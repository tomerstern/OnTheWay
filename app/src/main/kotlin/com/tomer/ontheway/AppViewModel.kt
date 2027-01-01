package com.tomer.ontheway

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.datastore.ThemeMode
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.worker.ScanMailboxWorker
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.repository.SyncStateRepository
import com.tomer.ontheway.feature.packages.ScanUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Backs the shared app chrome (top bar logo/last-sync subtitle/scan button, per design-ref's
 * mockup) that's visible across every tab - not just the Packages screen anymore, so this owns its
 * own scanNow()/WorkManager observation rather than reusing PackagesViewModel's (which is scoped
 * to the Packages NavBackStackEntry and isn't reliably alive on other tabs). This mirrors the same
 * scanNow()/WorkInfo-observation pattern already duplicated between PackagesViewModel and
 * SettingsViewModel, not a new approach.
 *
 * Also decides the NavHost's start destination: onboarding only while it hasn't been completed
 * yet, the Packages screen on every later launch. onboardingCompleted starts null (unresolved) so
 * [OnTheWayApp] can show a brief loading state instead of composing either destination before the
 * DataStore read returns.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val userPreferences: UserPreferences,
    private val authorizationManager: GmailAuthorizationManager,
    private val syncStateRepository: SyncStateRepository,
    private val suggestionRepository: SuggestionRepository,
) : ViewModel() {

    private val workManager = WorkManager.getInstance(context)

    private val _onboardingCompleted = MutableStateFlow<Boolean?>(null)
    val onboardingCompleted: StateFlow<Boolean?> = _onboardingCompleted.asStateFlow()

    private val _signInMessage = MutableStateFlow<AppMessage?>(null)
    val signInMessage: StateFlow<AppMessage?> = _signInMessage.asStateFlow()

    private val _reconsentIntent = MutableStateFlow<PendingIntent?>(null)
    val reconsentIntent: StateFlow<PendingIntent?> = _reconsentIntent.asStateFlow()

    private val _lastSyncAtEpochMillis = MutableStateFlow<Long?>(null)
    val lastSyncAtEpochMillis: StateFlow<Long?> = _lastSyncAtEpochMillis.asStateFlow()

    // latestScanWorkId tracks which WorkInfo the live scanState below currently reflects, purely so
    // consumeScanResult()/shouldShowScanResultToast() know which id to persist/compare - it must
    // NOT feed back into scanState itself (e.g. via combine with the persisted
    // lastShownScanWorkId): doing that once made scanState flip from Succeeded to Idle within
    // milliseconds of consumeScanResult() persisting the id (the DataStore write's own flow
    // emission recombining immediately), cutting the toast's display short to a flash. scanState
    // must stay a plain, stable mirror of WorkManager; only the *decision* to show a toast for it
    // consults the persisted id, once, without altering scanState.
    private var latestScanWorkId: UUID? = null

    val scanState: StateFlow<ScanUiState> = workManager
        .getWorkInfosForUniqueWorkFlow(ScanMailboxWorker.UNIQUE_WORK_NAME)
        .map { infos ->
            val info = infos.firstOrNull() ?: return@map ScanUiState.Idle
            latestScanWorkId = info.id
            info.toUiState()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState.Idle)

    // Eagerly, not WhileSubscribed: this is only ever read via .value (never collected by a
    // composable), so WhileSubscribed would never see a subscriber and the DataStore read would
    // never actually start.
    private val lastShownScanWorkId: StateFlow<String?> = userPreferences.lastShownScanWorkId
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val themeMode: StateFlow<ThemeMode> = userPreferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    val pendingSuggestionsCount: StateFlow<Int> = userPreferences.userId
        .flatMapLatest { userId -> if (userId != null) suggestionRepository.observePending(userId) else flowOf(emptyList()) }
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        viewModelScope.launch {
            _onboardingCompleted.value = userPreferences.onboardingCompleted.first()
        }
        refreshLastSync()
    }

    fun refreshLastSync() {
        viewModelScope.launch {
            val userId = userPreferences.userId.first() ?: return@launch
            _lastSyncAtEpochMillis.value = syncStateRepository.getLastSyncAtEpochMillis(userId)
        }
    }

    fun scanNow() {
        viewModelScope.launch {
            if (userPreferences.userId.first() == null) {
                _signInMessage.value = AppMessage(R.string.app_not_signed_in)
                return@launch
            }
            if (userPreferences.signedInEmail.first() == null) {
                enqueueScan()
                return@launch
            }
            when (val outcome = authorizationManager.requestAccess()) {
                is GmailAuthorizationOutcome.Granted -> enqueueScan()
                is GmailAuthorizationOutcome.ConsentRequired ->
                    _reconsentIntent.value = outcome.pendingIntent
                is GmailAuthorizationOutcome.Failure ->
                    _signInMessage.value = AppMessage(R.string.app_scan_failed_with_message, outcome.message)
            }
        }
    }

    private fun enqueueScan() {
        _signInMessage.value = null
        _reconsentIntent.value = null
        val request = OneTimeWorkRequestBuilder<ScanMailboxWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(ScanMailboxWorker.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Whether the current [scanState]'s Succeeded/Failed result hasn't had its toast shown yet.
     * WorkManager keeps reporting the same finished WorkInfo until a new scan is enqueued, so
     * without this check, a resubscription with no new scan (an Activity recreation on rotation,
     * or a full app restart - WorkManager's own database survives process death) would replay the
     * same result and re-show its toast every time.
     */
    fun shouldShowScanResultToast(): Boolean = latestScanWorkId?.toString() != lastShownScanWorkId.value

    /**
     * Call *before* actually displaying the toast for the current [scanState], not after - this
     * writes synchronously (fire-and-forget on [viewModelScope], not the caller's own coroutine),
     * so it isn't skipped if the caller's own effect gets cancelled mid-display (e.g. a rotation
     * while the toast's suspending display call is still running).
     */
    fun consumeScanResult() {
        val workId = latestScanWorkId?.toString() ?: return
        viewModelScope.launch { userPreferences.setLastShownScanWorkId(workId) }
    }

    /** Call from the launcher's callback after launching the [reconsentIntent]'s intent sender. */
    fun onReconsentResult(data: Intent?) {
        viewModelScope.launch {
            if (authorizationManager.handleConsentResult(data) is GmailAuthorizationOutcome.Granted) {
                _reconsentIntent.value = null
            }
        }
    }

    private fun WorkInfo.toUiState(): ScanUiState = when (state) {
        WorkInfo.State.RUNNING -> {
            val processed = progress.getInt(ScanMailboxWorker.KEY_PROCESSED, 0)
            val total = progress.getInt(ScanMailboxWorker.KEY_TOTAL, 0)
            ScanUiState.Running(processed, total)
        }
        WorkInfo.State.SUCCEEDED -> {
            refreshLastSync()
            ScanUiState.Succeeded(
                emailsScanned = outputData.getInt(ScanMailboxWorker.KEY_EMAILS_SCANNED, 0).takeIf { it != ScanMailboxWorker.NO_MAILBOX },
                packagesCreated = outputData.getInt(ScanMailboxWorker.KEY_PACKAGES_CREATED, 0),
                suggestionsCreated = outputData.getInt(ScanMailboxWorker.KEY_SUGGESTIONS_CREATED, 0),
                packagesUpdated = outputData.getInt(ScanMailboxWorker.KEY_PACKAGES_UPDATED, 0),
            )
        }
        WorkInfo.State.FAILED -> ScanUiState.Failed(outputData.getString(ScanMailboxWorker.KEY_ERROR_MESSAGE))
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.CANCELLED -> ScanUiState.Idle
    }
}

/** A banner message kept as a resource id, so it's rendered in whatever language the app is showing. */
data class AppMessage(@StringRes val textRes: Int, val arg: String? = null)
