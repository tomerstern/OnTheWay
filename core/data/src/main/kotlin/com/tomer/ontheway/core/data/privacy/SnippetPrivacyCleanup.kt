package com.tomer.ontheway.core.data.privacy

import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.local.dao.SuggestionDao
import com.tomer.ontheway.domain.privacy.PiiMasker
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * One-time pass (gated by [UserPreferences.piiSnippetsCleaned]) that re-masks every suggestion
 * snippet already on disk - [PiiMasker] only protects snippets created from now on
 * (DefaultTrackingNumberDetector masks at extraction time), so anything stored before that change
 * shipped - e.g. an Israeli ID number sitting in a courier email's snippet - needs this to catch up.
 * Runs from OnTheWayApplication.onCreate(), at most once per install.
 */
class SnippetPrivacyCleanup @Inject constructor(
    private val suggestionDao: SuggestionDao,
    private val userPreferences: UserPreferences,
) {
    suspend fun runIfNeeded() {
        if (userPreferences.piiSnippetsCleaned.first()) return
        suggestionDao.getAll().forEach { entity ->
            val masked = PiiMasker.mask(entity.snippet)
            if (masked != entity.snippet) {
                suggestionDao.update(entity.copy(snippet = masked))
            }
        }
        userPreferences.setPiiSnippetsCleaned(true)
    }
}
