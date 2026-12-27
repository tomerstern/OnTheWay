package com.tomer.ontheway.domain.model

/**
 * How a tracking provider's quota behaves in reality (SPEC.md section 7) - not user-configurable,
 * since it's a fact about the provider's own plan, not a preference: Ship24's paid/free plans renew
 * monthly on a fixed day; 17TRACK's free-trial API key grants a single total allotment that never
 * renews.
 */
enum class QuotaRenewalPolicy {
    MONTHLY,
    ONE_TIME,
}

/**
 * Locally-tracked usage of a tracking provider's registration quota (SPEC.md section 7). There is
 * no API to ask Ship24/17TRACK how much quota is left, so this is only ever as accurate as the
 * registrations this app itself has made and whatever the user has manually entered to reconcile
 * it with the provider's own dashboard - [limit] and [used] are both user-editable in Settings.
 */
data class ProviderQuotaState(
    val used: Int,
    /** Null means no limit configured - registration is never blocked on quota in that case. */
    val limit: Int?,
    val renewalPolicy: QuotaRenewalPolicy,
    /** Null when [renewalPolicy] is ONE_TIME (never renews), or when MONTHLY but not yet configured. */
    val nextRenewalEpochMillis: Long?,
)
