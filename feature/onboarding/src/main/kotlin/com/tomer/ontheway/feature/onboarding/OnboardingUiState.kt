package com.tomer.ontheway.feature.onboarding

/** The wizard's pages, in the order they are shown. */
enum class OnboardingStep { SMS, GMAIL, BACKGROUND, API_KEY }

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.SMS,
    val smsEnabled: Boolean = false,
    val smsRefused: Boolean = false,
    /** Set only once the mailbox can really be read: signed in and Gmail access granted. */
    val gmailEmail: String? = null,
    val gmailConnecting: Boolean = false,
    val gmailFailed: Boolean = false,
)
