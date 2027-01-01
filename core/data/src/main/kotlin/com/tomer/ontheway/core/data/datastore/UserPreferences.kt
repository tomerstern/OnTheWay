package com.tomer.ontheway.core.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tomer.ontheway.core.data.notification.NotificationType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * App settings (SPEC.md section 10: refresh interval, selected tracking provider, ...). Starts
 * with just what phase 1's skeleton needs to prove the DataStore wiring; more keys are added as
 * each later phase needs them.
 */
class UserPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val refreshIntervalMinutes: Flow<Int> = dataStore.data.map { prefs ->
        prefs[REFRESH_INTERVAL_MINUTES] ?: DEFAULT_REFRESH_INTERVAL_MINUTES
    }

    val selectedTrackingProviderId: Flow<String> = dataStore.data.map { prefs ->
        prefs[SELECTED_TRACKING_PROVIDER_ID] ?: DEFAULT_TRACKING_PROVIDER_ID
    }

    /** Days a carrier covered by email status updates (Israel Post/AliExpress) may go without one before falling back to provider registration (SPEC.md section 7) - user-editable in Settings. */
    val emailCoverageThresholdDays: Flow<Int> = dataStore.data.map { prefs ->
        prefs[EMAIL_COVERAGE_THRESHOLD_DAYS] ?: DEFAULT_EMAIL_COVERAGE_THRESHOLD_DAYS
    }

    /**
     * Days after a package is marked DELIVERED before it's archived automatically (SPEC.md
     * section 9) - null means never (default, matches the original manual-only design), 0 means
     * immediately on delivery rather than after any delay.
     */
    val autoArchiveAfterDeliveryDays: Flow<Int?> = dataStore.data.map { prefs ->
        prefs[AUTO_ARCHIVE_AFTER_DELIVERY_DAYS]
    }

    /** User-selectable in Settings (SPEC.md section 10) - defaults to following the system setting. */
    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        prefs[THEME_MODE]?.let { stored -> runCatching { ThemeMode.valueOf(stored) }.getOrNull() } ?: ThemeMode.SYSTEM
    }

    /** The connected Gmail address, or null when the app is used without Gmail. Says only whether there is a mailbox to read - use [userId] to find the user's data. */
    val signedInEmail: Flow<String?> = dataStore.data.map { prefs -> prefs[SIGNED_IN_EMAIL] }

    /**
     * The userId on every entity (SPEC.md section 11). It never changes once set, so packages stay
     * in place when Gmail is connected, disconnected or switched. Null only until the user picks, in
     * onboarding, whether to connect Gmail.
     */
    val userId: Flow<String?> = dataStore.data.map { prefs -> userId(prefs) }

    private fun userId(prefs: Preferences): String? = prefs[USER_ID] ?: prefs[SIGNED_IN_EMAIL]

    /**
     * True once the onboarding wizard (Gmail connected or skipped, notification permission asked, API
     * key entered or skipped) has run to completion - gates whether the app's start destination is the
     * onboarding screen or straight to Packages. Disconnecting Gmail doesn't reset it.
     */
    val onboardingCompleted: Flow<Boolean> = dataStore.data.map { prefs -> prefs[ONBOARDING_COMPLETED] ?: false }

    /** True once [com.tomer.ontheway.core.data.privacy.SnippetPrivacyCleanup] has re-masked every
     * already-stored suggestion snippet - runs at most once per install, from OnTheWayApplication. */
    val piiSnippetsCleaned: Flow<Boolean> = dataStore.data.map { prefs -> prefs[PII_SNIPPETS_CLEANED] ?: false }

    suspend fun setPiiSnippetsCleaned(cleaned: Boolean) {
        dataStore.edit { it[PII_SNIPPETS_CLEANED] = cleaned }
    }

    /** True once [com.tomer.ontheway.core.data.cleanup.OldPackageCleanup] has deleted every package
     * over a year old (user-requested one-time cleanup, not a recurring rule) - runs at most once
     * per install, from OnTheWayApplication. */
    val oldPackagesCleanedUp: Flow<Boolean> = dataStore.data.map { prefs -> prefs[OLD_PACKAGES_CLEANED_UP] ?: false }

    suspend fun setOldPackagesCleanedUp(cleaned: Boolean) {
        dataStore.edit { it[OLD_PACKAGES_CLEANED_UP] = cleaned }
    }

    /** True once [com.tomer.ontheway.domain.usecase.BackfillStoreOrdersUseCase] has opened packages
     * for the store orders whose emails were scanned before the app understood them - runs once per
     * install, from ScanMailboxWorker. */
    val storeOrdersBackfilled: Flow<Boolean> = dataStore.data.map { prefs -> prefs[STORE_ORDERS_BACKFILLED] ?: false }

    suspend fun setStoreOrdersBackfilled(done: Boolean) {
        dataStore.edit { it[STORE_ORDERS_BACKFILLED] = done }
    }

    /** Whether text messages are scanned too (SPEC.md section 4.1) - off until the user turns it on, which is also when Android asks for the permission. */
    val smsScanEnabled: Flow<Boolean> = dataStore.data.map { prefs -> prefs[SMS_SCAN_ENABLED] ?: false }

    suspend fun setSmsScanEnabled(enabled: Boolean) {
        dataStore.edit { it[SMS_SCAN_ENABLED] = enabled }
    }

    /** Messages received up to this moment were already scanned. Null before the first SMS scan. */
    val smsScannedUntilEpochMillis: Flow<Long?> = dataStore.data.map { prefs -> prefs[SMS_SCANNED_UNTIL] }

    suspend fun setSmsScannedUntilEpochMillis(epochMillis: Long) {
        dataStore.edit { it[SMS_SCANNED_UNTIL] = epochMillis }
    }

    /** The WorkManager WorkInfo.id (as a string) of the last scan-result toast actually shown, so a
     * later observation of that same already-finished work - after an Activity recreation (rotation)
     * or a full app restart, both of which see WorkManager's still-persisted finished WorkInfo again -
     * doesn't show the toast a second time. */
    val lastShownScanWorkId: Flow<String?> = dataStore.data.map { prefs -> prefs[LAST_SHOWN_SCAN_WORK_ID] }

    suspend fun setLastShownScanWorkId(workId: String) {
        dataStore.edit { it[LAST_SHOWN_SCAN_WORK_ID] = workId }
    }

    suspend fun setRefreshIntervalMinutes(minutes: Int) {
        dataStore.edit { it[REFRESH_INTERVAL_MINUTES] = minutes }
    }

    suspend fun setSelectedTrackingProviderId(providerId: String) {
        dataStore.edit { it[SELECTED_TRACKING_PROVIDER_ID] = providerId }
    }

    suspend fun setEmailCoverageThresholdDays(days: Int) {
        dataStore.edit { it[EMAIL_COVERAGE_THRESHOLD_DAYS] = days }
    }

    /** Pass null for "never" - removes the key rather than storing a magic sentinel. */
    suspend fun setAutoArchiveAfterDeliveryDays(days: Int?) {
        dataStore.edit { prefs ->
            if (days == null) prefs.remove(AUTO_ARCHIVE_AFTER_DELIVERY_DAYS) else prefs[AUTO_ARCHIVE_AFTER_DELIVERY_DAYS] = days
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun connectGmail(email: String) {
        dataStore.edit { prefs ->
            val previousEmail = prefs[LAST_GMAIL_ADDRESS] ?: prefs[SIGNED_IN_EMAIL]
            if (previousEmail != null && previousEmail != email) {
                // The scan position belongs to the previous mailbox. Without it, the new one gets a full first scan.
                val userId = userId(prefs)
                prefs.remove(stringPreferencesKey("gmail_history_id_$userId"))
                prefs.remove(stringPreferencesKey("scan_pending_ids_$userId"))
                prefs.remove(intPreferencesKey("scan_total_count_$userId"))
                userId?.let { prefs[USER_ID] = it }
            }
            prefs[SIGNED_IN_EMAIL] = email
            prefs[LAST_GMAIL_ADDRESS] = email
        }
    }

    /** Also how the app starts without Gmail in the first place. Everything already tracked stays. */
    suspend fun disconnectGmail() {
        dataStore.edit { prefs ->
            prefs[USER_ID] = userId(prefs) ?: LOCAL_USER_ID
            prefs[SIGNED_IN_EMAIL]?.let { prefs[LAST_GMAIL_ADDRESS] = it }
            prefs.remove(SIGNED_IN_EMAIL)
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[ONBOARDING_COMPLETED] = completed }
    }

    /** One toggle per notification type (SPEC.md section 8) - on by default, no quiet hours. */
    fun isNotificationTypeEnabled(type: NotificationType): Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[notificationTypeKey(type)] ?: true }

    suspend fun setNotificationTypeEnabled(type: NotificationType, enabled: Boolean) {
        dataStore.edit { it[notificationTypeKey(type)] = enabled }
    }

    private fun notificationTypeKey(type: NotificationType) = booleanPreferencesKey("notify_${type.name}")

    private companion object {
        val REFRESH_INTERVAL_MINUTES = intPreferencesKey("refresh_interval_minutes")
        val SELECTED_TRACKING_PROVIDER_ID = stringPreferencesKey("selected_tracking_provider_id")
        val EMAIL_COVERAGE_THRESHOLD_DAYS = intPreferencesKey("email_coverage_threshold_days")
        val AUTO_ARCHIVE_AFTER_DELIVERY_DAYS = intPreferencesKey("auto_archive_after_delivery_days")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SIGNED_IN_EMAIL = stringPreferencesKey("signed_in_email")
        val USER_ID = stringPreferencesKey("user_id")
        val LAST_GMAIL_ADDRESS = stringPreferencesKey("last_gmail_address")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val PII_SNIPPETS_CLEANED = booleanPreferencesKey("pii_snippets_cleaned_v1")
        val STORE_ORDERS_BACKFILLED = booleanPreferencesKey("store_orders_backfilled_v1")
        val OLD_PACKAGES_CLEANED_UP = booleanPreferencesKey("old_packages_cleaned_up_v1")
        val LAST_SHOWN_SCAN_WORK_ID = stringPreferencesKey("last_shown_scan_work_id")
        val SMS_SCAN_ENABLED = booleanPreferencesKey("sms_scan_enabled")
        val SMS_SCANNED_UNTIL = longPreferencesKey("sms_scanned_until_v4") // v4: read the last month again, for HFD's messages
        const val LOCAL_USER_ID = "local"
        const val DEFAULT_REFRESH_INTERVAL_MINUTES = 15
        const val DEFAULT_TRACKING_PROVIDER_ID = "ship24"
        const val DEFAULT_EMAIL_COVERAGE_THRESHOLD_DAYS = 5
    }
}
