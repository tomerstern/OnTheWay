package com.tomer.ontheway.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackProvider
import com.tomer.ontheway.domain.model.ProviderQuotaState
import com.tomer.ontheway.domain.model.QuotaRenewalPolicy
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * There is no API to ask a tracking provider how much quota is left (SPEC.md section 7), so this is
 * a purely local count, reconciled by the user ([setUsed]) against the provider's own dashboard when
 * it drifts (e.g. registrations made before this tracking existed). [renewalPolicy] reflects each
 * provider's real plan - Ship24 renews monthly on a date the user enters ([setNextRenewalDate]);
 * 17TRACK's free-trial key is a one-time total that never renews, so its quota is never reset here.
 */
class DataStoreProviderQuotaRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ProviderQuotaRepository {

    override fun observeState(providerId: String): Flow<ProviderQuotaState> =
        dataStore.data.map { prefs -> readState(prefs, providerId, System.currentTimeMillis()) }

    override suspend fun getState(providerId: String, nowEpochMillis: Long): ProviderQuotaState =
        readState(dataStore.data.first(), providerId, nowEpochMillis)

    override suspend fun setLimit(providerId: String, limit: Int?) {
        dataStore.edit { prefs ->
            if (limit == null) prefs.remove(limitKey(providerId)) else prefs[limitKey(providerId)] = limit
        }
    }

    override suspend fun setUsed(providerId: String, used: Int) {
        dataStore.edit { prefs -> prefs[usedKey(providerId)] = used }
    }

    override suspend fun setNextRenewalDate(providerId: String, epochMillis: Long?) {
        dataStore.edit { prefs ->
            if (epochMillis == null) prefs.remove(nextRenewalKey(providerId)) else prefs[nextRenewalKey(providerId)] = epochMillis
        }
    }

    override suspend fun recordRegistration(providerId: String, nowEpochMillis: Long) {
        dataStore.edit { prefs ->
            val current = readState(prefs, providerId, nowEpochMillis)
            prefs[usedKey(providerId)] = current.used + 1
            val renewal = current.nextRenewalEpochMillis
            if (renewal != null) prefs[nextRenewalKey(providerId)] = renewal
        }
    }

    /** Computes the effective state, rolling a MONTHLY provider's period forward (used reset to 0, renewal date advanced) if it has elapsed - without writing that rollover back unless the caller is already inside an [edit] block. */
    private fun readState(prefs: Preferences, providerId: String, nowEpochMillis: Long): ProviderQuotaState {
        val policy = renewalPolicy(providerId)
        val storedUsed = prefs[usedKey(providerId)] ?: 0
        val limit = prefs[limitKey(providerId)]
        val storedRenewal = prefs[nextRenewalKey(providerId)]
        if (policy == QuotaRenewalPolicy.ONE_TIME) {
            return ProviderQuotaState(used = storedUsed, limit = limit, renewalPolicy = policy, nextRenewalEpochMillis = null)
        }
        return if (storedRenewal != null && nowEpochMillis >= storedRenewal) {
            ProviderQuotaState(used = 0, limit = limit, renewalPolicy = policy, nextRenewalEpochMillis = advanceMonthly(storedRenewal, nowEpochMillis))
        } else {
            ProviderQuotaState(used = storedUsed, limit = limit, renewalPolicy = policy, nextRenewalEpochMillis = storedRenewal)
        }
    }

    /** Advances [renewalEpochMillis] by whole months (clamping the day-of-month, e.g. Jan 31 -> Feb 28) until it's past [nowEpochMillis] - handles the app having been unused across more than one renewal. */
    private fun advanceMonthly(renewalEpochMillis: Long, nowEpochMillis: Long): Long {
        var dateTime = Instant.ofEpochMilli(renewalEpochMillis).atZone(ZoneId.systemDefault())
        while (dateTime.toInstant().toEpochMilli() <= nowEpochMillis) {
            dateTime = dateTime.plusMonths(1)
        }
        return dateTime.toInstant().toEpochMilli()
    }

    /** A fact about each provider's real plan, not a user preference (SPEC.md section 7). */
    private fun renewalPolicy(providerId: String): QuotaRenewalPolicy = when (providerId) {
        SeventeenTrackProvider.PROVIDER_ID -> QuotaRenewalPolicy.ONE_TIME
        else -> QuotaRenewalPolicy.MONTHLY
    }

    private fun usedKey(providerId: String) = intPreferencesKey("provider_quota_used_$providerId")
    private fun limitKey(providerId: String) = intPreferencesKey("provider_quota_limit_$providerId")
    private fun nextRenewalKey(providerId: String) = longPreferencesKey("provider_quota_next_renewal_$providerId")
}
