package com.tomer.ontheway.feature.settings

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.auth.GoogleSignInManager
import com.tomer.ontheway.core.data.auth.GoogleSignInResult
import com.tomer.ontheway.core.data.datastore.ThemeMode
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.locale.AppLanguage
import com.tomer.ontheway.core.data.locale.AppLocale
import com.tomer.ontheway.core.data.notification.NotificationHelper
import com.tomer.ontheway.core.data.notification.NotificationType
import com.tomer.ontheway.core.data.security.SecureKeyStore
import com.tomer.ontheway.core.data.sms.InboxSmsSource
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider
import com.tomer.ontheway.core.data.worker.BackfillEmailStatusWorker
import com.tomer.ontheway.core.data.worker.PeriodicWorkScheduler
import com.tomer.ontheway.core.data.worker.ScanMailboxWorker
import com.tomer.ontheway.domain.model.ProviderQuotaState
import com.tomer.ontheway.domain.model.QuotaRenewalPolicy
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.repository.SyncStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val secureKeyStore: SecureKeyStore,
    private val syncStateRepository: SyncStateRepository,
    private val googleSignInManager: GoogleSignInManager,
    private val periodicWorkScheduler: PeriodicWorkScheduler,
    private val authorizationManager: GmailAuthorizationManager,
    private val providerQuotaRepository: ProviderQuotaRepository,
    private val notificationHelper: NotificationHelper,
    private val inboxSmsSource: InboxSmsSource,
) : ViewModel() {
    private val workManager = WorkManager.getInstance(context)

    val signedInEmail: StateFlow<String?> = userPreferences.signedInEmail
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val refreshIntervalMinutes: StateFlow<Int> = userPreferences.refreshIntervalMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 15)

    private val _lastSyncAtEpochMillis = MutableStateFlow<Long?>(null)
    val lastSyncAtEpochMillis: StateFlow<Long?> = _lastSyncAtEpochMillis.asStateFlow()

    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    // Exposed only so Settings can reveal it behind an explicit eye-icon tap (masked by default via
    // PasswordVisualTransformation) - never logged or shown anywhere else.
    private val _storedApiKey = MutableStateFlow<String?>(null)
    val storedApiKey: StateFlow<String?> = _storedApiKey.asStateFlow()

    val selectedTrackingProviderId: StateFlow<String> = userPreferences.selectedTrackingProviderId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Ship24Provider.PROVIDER_ID)

    val themeMode: StateFlow<ThemeMode> = userPreferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    private val _language = MutableStateFlow(AppLocale.getLanguage(context))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    val emailCoverageThresholdDays: StateFlow<Int> = userPreferences.emailCoverageThresholdDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 5)

    /** null = never (default), matching [UserPreferences.autoArchiveAfterDeliveryDays]. */
    val autoArchiveAfterDeliveryDays: StateFlow<Int?> = userPreferences.autoArchiveAfterDeliveryDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The active provider's locally-tracked registration quota (SPEC.md section 7) - re-observed whenever the selected provider changes. */
    val quotaState: StateFlow<ProviderQuotaState> = userPreferences.selectedTrackingProviderId
        .flatMapLatest { providerId -> providerQuotaRepository.observeState(providerId) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ProviderQuotaState(used = 0, limit = null, renewalPolicy = QuotaRenewalPolicy.MONTHLY, nextRenewalEpochMillis = null),
        )

    val notificationToggles: Map<NotificationType, StateFlow<Boolean>> = NotificationType.entries.associateWith { type ->
        userPreferences.isNotificationTypeEnabled(type).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    }

    init {
        refreshLastSync()
        // Which API key is "set" depends on which provider is currently selected - re-checked
        // every time the selection changes (including right after setSelectedTrackingProviderId),
        // not just once at startup.
        viewModelScope.launch {
            userPreferences.selectedTrackingProviderId.collect { providerId ->
                val key = secureKeyStore.getApiKey(providerId)
                _hasApiKey.value = key != null
                _storedApiKey.value = key
            }
        }
    }

    fun refreshLastSync() {
        viewModelScope.launch {
            val userId = userPreferences.userId.first() ?: return@launch
            _lastSyncAtEpochMillis.value = syncStateRepository.getLastSyncAtEpochMillis(userId)
        }
    }

    fun setRefreshIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            userPreferences.setRefreshIntervalMinutes(minutes)
            periodicWorkScheduler.schedule(minutes)
        }
    }

    fun setNotificationTypeEnabled(type: NotificationType, enabled: Boolean) {
        viewModelScope.launch { userPreferences.setNotificationTypeEnabled(type, enabled) }
    }

    /** The mockup's "כבה הכל"/"הפעל הכל" toggle-all action. */
    fun setAllNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            NotificationType.entries.forEach { type -> userPreferences.setNotificationTypeEnabled(type, enabled) }
        }
    }

    fun setApiKey(apiKey: String) {
        secureKeyStore.setApiKey(selectedTrackingProviderId.value, apiKey)
        _hasApiKey.value = true
        _storedApiKey.value = apiKey
    }

    fun setSelectedTrackingProviderId(providerId: String) {
        viewModelScope.launch { userPreferences.setSelectedTrackingProviderId(providerId) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { userPreferences.setThemeMode(mode) }
    }

    /** The caller must recreate the Activity afterwards - its strings and layout direction are fixed when it is attached. */
    fun setLanguage(language: AppLanguage) {
        AppLocale.setLanguage(context, language)
        _language.value = language
        // Channel names show in Android's own settings and are only updated by re-registering them.
        notificationHelper.createChannels()
    }

    val smsScanEnabled: StateFlow<Boolean> = userPreferences.smsScanEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun hasSmsPermission(): Boolean = inboxSmsSource.hasPermission()

    /** Turning it on scans right away, so the result shows without waiting for the next scheduled scan. */
    fun setSmsScanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setSmsScanEnabled(enabled)
            if (enabled) scanNow()
        }
    }

    fun setEmailCoverageThresholdDays(days: Int) {
        viewModelScope.launch { userPreferences.setEmailCoverageThresholdDays(days) }
    }

    /** null = never, 0 = immediately on delivery, N = N days after delivery. */
    fun setAutoArchiveAfterDeliveryDays(days: Int?) {
        viewModelScope.launch { userPreferences.setAutoArchiveAfterDeliveryDays(days) }
    }

    fun setQuotaLimit(limit: Int?) {
        viewModelScope.launch { providerQuotaRepository.setLimit(selectedTrackingProviderId.value, limit) }
    }

    fun setQuotaUsed(used: Int) {
        viewModelScope.launch { providerQuotaRepository.setUsed(selectedTrackingProviderId.value, used) }
    }

    fun setQuotaNextRenewalDate(epochMillis: Long?) {
        viewModelScope.launch { providerQuotaRepository.setNextRenewalDate(selectedTrackingProviderId.value, epochMillis) }
    }

    fun signOut() {
        viewModelScope.launch {
            googleSignInManager.signOut()
            userPreferences.disconnectGmail()
        }
    }

    private var pendingEmail: String? = null

    private val _gmailConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val gmailConsentIntent: StateFlow<PendingIntent?> = _gmailConsentIntent.asStateFlow()

    private val _gmailConnectFailed = MutableStateFlow(false)
    val gmailConnectFailed: StateFlow<Boolean> = _gmailConnectFailed.asStateFlow()

    /** The account is saved only once reading its mail was allowed, so a half-finished attempt leaves the app as it was. */
    fun connectGmail(activityContext: Context) {
        viewModelScope.launch {
            _gmailConnectFailed.value = false
            when (val result = googleSignInManager.signIn(activityContext)) {
                is GoogleSignInResult.Success -> {
                    pendingEmail = result.email
                    handleGmailAuthorization(authorizationManager.requestAccess(ignoreCachedToken = true))
                }
                is GoogleSignInResult.Failure -> _gmailConnectFailed.value = true
            }
        }
    }

    fun onGmailConsentLaunched() {
        _gmailConsentIntent.value = null
    }

    fun onGmailConsentResult(data: Intent?) {
        viewModelScope.launch { handleGmailAuthorization(authorizationManager.handleConsentResult(data)) }
    }

    private suspend fun handleGmailAuthorization(outcome: GmailAuthorizationOutcome) {
        when (outcome) {
            is GmailAuthorizationOutcome.Granted -> {
                val email = pendingEmail
                if (email == null) {
                    _gmailConnectFailed.value = true
                } else {
                    userPreferences.connectGmail(email)
                    enqueueScan()
                }
            }
            is GmailAuthorizationOutcome.ConsentRequired -> _gmailConsentIntent.value = outcome.pendingIntent
            is GmailAuthorizationOutcome.Failure -> _gmailConnectFailed.value = true
        }
    }

    fun scanNow() {
        viewModelScope.launch {
            val hasGmail = userPreferences.signedInEmail.first() != null
            if (!hasGmail || authorizationManager.requestAccess() is GmailAuthorizationOutcome.Granted) enqueueScan()
        }
    }

    private fun enqueueScan() {
        val request = OneTimeWorkRequestBuilder<ScanMailboxWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(ScanMailboxWorker.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    val isBackfillingEmailStatus: StateFlow<Boolean> = workManager
        .getWorkInfosForUniqueWorkFlow(BackfillEmailStatusWorker.UNIQUE_WORK_NAME)
        .map { infos -> infos.any { !it.state.isFinished } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun refreshHistoryFromEmails() {
        viewModelScope.launch {
            if (userPreferences.signedInEmail.first() == null) return@launch
            when (authorizationManager.requestAccess()) {
                is GmailAuthorizationOutcome.Granted -> {
                    val request = OneTimeWorkRequestBuilder<BackfillEmailStatusWorker>()
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                        .build()
                    workManager.enqueueUniqueWork(BackfillEmailStatusWorker.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
                }
                else -> Unit
            }
        }
    }
}
