package com.tomer.ontheway.domain.repository

import com.tomer.ontheway.domain.model.ProviderQuotaState
import kotlinx.coroutines.flow.Flow

/** Implemented by :core:data with DataStore (SPEC.md section 7 quota awareness). */
interface ProviderQuotaRepository {
    fun observeState(providerId: String): Flow<ProviderQuotaState>

    /** Rolls a MONTHLY provider's period forward (resetting [ProviderQuotaState.used] to 0, advancing [ProviderQuotaState.nextRenewalEpochMillis]) if [nowEpochMillis] is past the current renewal date, without persisting that rollover until the next [recordRegistration]. A no-op for a ONE_TIME provider, whose quota never renews. */
    suspend fun getState(providerId: String, nowEpochMillis: Long): ProviderQuotaState

    suspend fun setLimit(providerId: String, limit: Int?)

    /** Lets the user manually reconcile the locally-tracked count with the provider's own dashboard (e.g. registrations made before this tracking existed, or outside this app). */
    suspend fun setUsed(providerId: String, used: Int)

    /** Meaningful only for a MONTHLY provider; ignored for a ONE_TIME one. */
    suspend fun setNextRenewalDate(providerId: String, epochMillis: Long?)

    /** Increments [ProviderQuotaState.used] for the current period, rolling a MONTHLY provider's period forward first if it has elapsed. */
    suspend fun recordRegistration(providerId: String, nowEpochMillis: Long)
}
