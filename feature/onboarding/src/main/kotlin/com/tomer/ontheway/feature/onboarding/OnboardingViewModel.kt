package com.tomer.ontheway.feature.onboarding

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.auth.GmailAuthorizationManager
import com.tomer.ontheway.core.data.auth.GmailAuthorizationOutcome
import com.tomer.ontheway.core.data.auth.GoogleSignInManager
import com.tomer.ontheway.core.data.auth.GoogleSignInResult
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.security.SecureKeyStore
import com.tomer.ontheway.core.data.sms.InboxSmsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Drives the one-time onboarding wizard: connect Gmail or go on without it - sign in (Credential Manager), authorize Gmail
 * (AuthorizationClient, SPEC.md section 2/10), ask for the notification permission, then enter the
 * tracking-provider API key. Completion is persisted via [UserPreferences.setOnboardingCompleted] so
 * the wizard is shown exactly once - the app's start destination skips straight to Packages on every
 * later launch (cold start, from a notification, after reboot), per the product requirement that this
 * screen must never block a returning user. A denied notification permission or a later-revoked Gmail
 * grant are surfaced as a fix-it banner on the Packages screen instead of reopening this wizard.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val signInManager: GoogleSignInManager,
    private val authorizationManager: GmailAuthorizationManager,
    private val userPreferences: UserPreferences,
    private val secureKeyStore: SecureKeyStore,
    private val inboxSmsSource: InboxSmsSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Idle)
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private var pendingEmail: String? = null

    init {
        // Resumes an onboarding wizard interrupted mid-flow (e.g. process death between sign-in and
        // entering the API key) - the app's start destination only ever composes this screen while
        // onboardingCompleted is still false, so reaching here with an existing signed-in email means
        // sign-in/Gmail authorization already succeeded previously; just re-request a fresh access
        // token silently and resume at the next step, rather than asking the user to sign in again.
        viewModelScope.launch {
            val existingEmail = userPreferences.signedInEmail.first()
            if (existingEmail != null) {
                pendingEmail = existingEmail
                _uiState.value = OnboardingUiState.InProgress
                handleAuthorizationOutcome(authorizationManager.requestAccess())
            }
        }
    }

    fun signIn(activityContext: Context) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState.InProgress
            when (val result = signInManager.signIn(activityContext)) {
                is GoogleSignInResult.Success -> {
                    pendingEmail = result.email
                    userPreferences.connectGmail(result.email)
                    handleAuthorizationOutcome(authorizationManager.requestAccess())
                }
                is GoogleSignInResult.Failure -> _uiState.value = OnboardingUiState.Error(result.message)
            }
        }
    }

    fun continueWithoutGmail() {
        viewModelScope.launch {
            pendingEmail = null
            userPreferences.disconnectGmail()
            _uiState.value = OnboardingUiState.NeedsNotificationPermission(email = null)
        }
    }

    val smsScanEnabled: StateFlow<Boolean> = userPreferences.smsScanEnabled
        .map { enabled -> enabled && inboxSmsSource.hasPermission() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun onSmsPermissionResult(granted: Boolean) {
        if (granted) viewModelScope.launch { userPreferences.setSmsScanEnabled(true) }
    }

    /** Call from the launcher's callback after [OnboardingUiState.NeedsConsent]'s intent returns. */
    fun onConsentResult(data: Intent?) {
        viewModelScope.launch {
            handleAuthorizationOutcome(authorizationManager.handleConsentResult(data))
        }
    }

    /** Call once the notification permission has been requested (granted or denied either way counts as "asked"). */
    fun onNotificationPermissionAsked() {
        _uiState.value = OnboardingUiState.NeedsApiKey(pendingEmail)
    }

    fun saveApiKeyAndFinish(apiKey: String, onFinished: () -> Unit) {
        viewModelScope.launch {
            if (apiKey.isNotBlank()) {
                val providerId = userPreferences.selectedTrackingProviderId.first()
                secureKeyStore.setApiKey(providerId, apiKey)
            }
            userPreferences.setOnboardingCompleted(true)
            onFinished()
        }
    }

    private fun handleAuthorizationOutcome(outcome: GmailAuthorizationOutcome) {
        _uiState.value = when (outcome) {
            is GmailAuthorizationOutcome.Granted -> OnboardingUiState.NeedsNotificationPermission(pendingEmail)
            is GmailAuthorizationOutcome.ConsentRequired -> OnboardingUiState.NeedsConsent(outcome.pendingIntent)
            is GmailAuthorizationOutcome.Failure -> OnboardingUiState.Error(outcome.message)
        }
    }
}
