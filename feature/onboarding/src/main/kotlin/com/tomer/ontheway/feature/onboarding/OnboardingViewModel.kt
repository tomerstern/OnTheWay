package com.tomer.ontheway.feature.onboarding

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.auth.GoogleSignInManager
import com.tomer.ontheway.core.data.auth.GoogleSignInResult
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.locale.AppLanguage
import com.tomer.ontheway.core.data.locale.AppLocale
import com.tomer.ontheway.core.data.notification.NotificationHelper
import com.tomer.ontheway.core.data.security.SecureKeyStore
import com.tomer.ontheway.core.data.sms.InboxSmsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Drives the one-time onboarding wizard, one page per [OnboardingStep] (SPEC.md section 10). Every page can
 * be skipped. Completion is persisted via [UserPreferences.setOnboardingCompleted] so the wizard is shown
 * exactly once - the app's start destination goes straight to Packages on every later launch. A denied
 * notification permission or a later-revoked Gmail grant are surfaced as a fix-it banner on the Packages
 * screen instead of reopening this wizard.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val signInManager: GoogleSignInManager,
    private val authorizationManager: GmailAuthorizationManager,
    private val userPreferences: UserPreferences,
    private val secureKeyStore: SecureKeyStore,
    private val inboxSmsSource: InboxSmsSource,
    private val notificationHelper: NotificationHelper,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnboardingUiState(step = savedStateHandle.get<String>(KEY_STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.SMS),
    )
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    /** Google's own "allow access to Gmail" screen, waiting to be opened. */
    private val _consentIntent = MutableStateFlow<PendingIntent?>(null)
    val consentIntent: StateFlow<PendingIntent?> = _consentIntent.asStateFlow()

    private val _language = MutableStateFlow(AppLocale.getLanguage(context))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private var pendingEmail: String? = null

    init {
        viewModelScope.launch {
            val smsEnabled = userPreferences.smsScanEnabled.first() && inboxSmsSource.hasPermission()
            _uiState.update { it.copy(smsEnabled = smsEnabled) }
        }
        // The wizard may have been interrupted after signing in. Show that only if access was granted too.
        viewModelScope.launch {
            val email = userPreferences.signedInEmail.first() ?: return@launch
            if (authorizationManager.requestAccess() is GmailAuthorizationOutcome.Granted) {
                _uiState.update { it.copy(gmailEmail = email) }
            }
        }
    }

    /** The caller must recreate the Activity afterwards - its strings and layout direction are fixed when it is attached. */
    fun setLanguage(language: AppLanguage) {
        AppLocale.setLanguage(context, language)
        _language.value = language
        // Channel names show in Android's own settings and are only updated by re-registering them.
        notificationHelper.createChannels()
    }

    fun onSmsPermissionResult(granted: Boolean) {
        if (granted) {
            enableSms()
            next()
        } else {
            _uiState.update { it.copy(smsRefused = true) }
        }
    }

    /** The permission can also be given in Android's settings, which is where a refusal sends the user. */
    fun onResumed() {
        if (_uiState.value.smsRefused && inboxSmsSource.hasPermission()) enableSms()
    }

    private fun enableSms() {
        _uiState.update { it.copy(smsEnabled = true, smsRefused = false) }
        viewModelScope.launch { userPreferences.setSmsScanEnabled(true) }
    }

    fun signIn(activityContext: Context) {
        _uiState.update { it.copy(gmailConnecting = true, gmailFailed = false) }
        viewModelScope.launch {
            when (val result = signInManager.signIn(activityContext)) {
                is GoogleSignInResult.Success -> {
                    pendingEmail = result.email
                    userPreferences.connectGmail(result.email)
                    handleAuthorizationOutcome(authorizationManager.requestAccess(ignoreCachedToken = true))
                }
                is GoogleSignInResult.Failure -> _uiState.update { it.copy(gmailConnecting = false, gmailFailed = true) }
            }
        }
    }

    fun onConsentLaunched() {
        _consentIntent.value = null
    }

    fun onConsentResult(data: Intent?) {
        viewModelScope.launch { handleAuthorizationOutcome(authorizationManager.handleConsentResult(data)) }
    }

    private fun handleAuthorizationOutcome(outcome: GmailAuthorizationOutcome) {
        when (outcome) {
            is GmailAuthorizationOutcome.Granted -> {
                _uiState.update { it.copy(gmailEmail = pendingEmail, gmailConnecting = false) }
                next()
            }
            is GmailAuthorizationOutcome.ConsentRequired -> _consentIntent.value = outcome.pendingIntent
            is GmailAuthorizationOutcome.Failure -> _uiState.update { it.copy(gmailConnecting = false, gmailFailed = true) }
        }
    }

    /** Also forgets an account that was signed in to without granting access to its mail. */
    fun continueWithoutGmail() {
        viewModelScope.launch {
            userPreferences.disconnectGmail()
            _uiState.update { it.copy(gmailFailed = false) }
            next()
        }
    }

    fun next() = moveBy(1)

    fun back() = moveBy(-1)

    private fun moveBy(offset: Int) {
        val step = OnboardingStep.entries.getOrNull(_uiState.value.step.ordinal + offset) ?: return
        savedStateHandle[KEY_STEP] = step.name
        _uiState.update { it.copy(step = step) }
    }

    fun finish(apiKey: String, onFinished: () -> Unit) {
        viewModelScope.launch {
            if (apiKey.isNotBlank()) {
                secureKeyStore.setApiKey(userPreferences.selectedTrackingProviderId.first(), apiKey.trim())
            }
            userPreferences.setOnboardingCompleted(true)
            onFinished()
        }
    }

    private companion object {
        const val KEY_STEP = "onboarding_step"
    }
}
