package com.tomer.ontheway.core.data.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.usecase.ApproveSuggestionUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The "Add"/"Reject" action buttons on a single-suggestion notification (so it can be decided without opening the app). */
@AndroidEntryPoint
class SuggestionActionFromNotificationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var suggestionRepository: SuggestionRepository

    @Inject
    lateinit var approveSuggestionUseCase: ApproveSuggestionUseCase

    @Inject
    lateinit var userPreferences: UserPreferences

    override fun onReceive(context: Context, intent: Intent) {
        val suggestionId = intent.getLongExtra(NotificationDeepLink.EXTRA_OPEN_SUGGESTION_ID, -1L)
        if (suggestionId == -1L) return
        val action = intent.action
        if (action != ACTION_APPROVE && action != ACTION_REJECT) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_APPROVE -> {
                        val suggestion = suggestionRepository.getById(suggestionId) ?: return@launch
                        val userId = userPreferences.signedInEmail.first() ?: return@launch
                        approveSuggestionUseCase.approve(userId, suggestion)
                    }
                    ACTION_REJECT -> suggestionRepository.markRejected(suggestionId)
                }
                NotificationManagerCompat.from(context).cancel(NotificationHelper.NEW_SUGGESTIONS_NOTIFICATION_ID)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_APPROVE = "com.tomer.ontheway.action.APPROVE_SUGGESTION"
        const val ACTION_REJECT = "com.tomer.ontheway.action.REJECT_SUGGESTION"
    }
}
