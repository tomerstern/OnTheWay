package com.tomer.ontheway.feature.onboarding

import android.app.PendingIntent

sealed interface OnboardingUiState {
    data object Idle : OnboardingUiState
    data object InProgress : OnboardingUiState
    data class NeedsConsent(val pendingIntent: PendingIntent) : OnboardingUiState
    data class NeedsNotificationPermission(val email: String?) : OnboardingUiState
    /** [email] is null when the user chose to go on without Gmail. */
    data class NeedsApiKey(val email: String?) : OnboardingUiState
    data class Error(val message: String) : OnboardingUiState
}
