package com.tomer.ontheway.core.data.notification

import android.content.Intent

/**
 * What tapping a notification's content area should navigate to - shared between
 * [NotificationHelper] (which encodes one of these into the launch [Intent]'s extras) and
 * `MainActivity`/`OnTheWayApp` in :app (which decode it back out, both from a cold-start intent and
 * from `onNewIntent` while the app is already running - a notification tap when the Activity is
 * already alive redelivers the Intent via `onNewIntent`, never `onCreate`, so both paths must
 * decode the same way).
 */
sealed interface NotificationDeepLink {
    data class OpenPackage(val packageId: Long) : NotificationDeepLink
    data class OpenSuggestion(val suggestionId: Long) : NotificationDeepLink
    data object OpenSuggestionsScreen : NotificationDeepLink
    data object OpenPackagesScreen : NotificationDeepLink

    fun applyTo(intent: Intent) {
        when (this) {
            is OpenPackage -> intent.putExtra(EXTRA_OPEN_PACKAGE_ID, packageId)
            is OpenSuggestion -> intent.putExtra(EXTRA_OPEN_SUGGESTION_ID, suggestionId)
            is OpenSuggestionsScreen -> intent.putExtra(EXTRA_OPEN_SUGGESTIONS_SCREEN, true)
            is OpenPackagesScreen -> intent.putExtra(EXTRA_OPEN_PACKAGES_SCREEN, true)
        }
    }

    companion object {
        const val EXTRA_OPEN_PACKAGE_ID = "open_package_id"
        const val EXTRA_OPEN_SUGGESTION_ID = "open_suggestion_id"
        const val EXTRA_OPEN_SUGGESTIONS_SCREEN = "open_suggestions_screen"
        const val EXTRA_OPEN_PACKAGES_SCREEN = "open_packages_screen"

        fun fromIntent(intent: Intent): NotificationDeepLink? {
            intent.getLongExtra(EXTRA_OPEN_PACKAGE_ID, -1L).takeIf { it != -1L }?.let { return OpenPackage(it) }
            intent.getLongExtra(EXTRA_OPEN_SUGGESTION_ID, -1L).takeIf { it != -1L }?.let { return OpenSuggestion(it) }
            if (intent.getBooleanExtra(EXTRA_OPEN_SUGGESTIONS_SCREEN, false)) return OpenSuggestionsScreen
            if (intent.getBooleanExtra(EXTRA_OPEN_PACKAGES_SCREEN, false)) return OpenPackagesScreen
            return null
        }
    }
}
