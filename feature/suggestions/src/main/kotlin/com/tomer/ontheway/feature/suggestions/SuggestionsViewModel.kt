package com.tomer.ontheway.feature.suggestions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.usecase.ApproveSuggestionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SuggestionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val suggestionRepository: SuggestionRepository,
    private val approveSuggestionUseCase: ApproveSuggestionUseCase,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    /** Set only when this screen was opened from a notification tap for one specific suggestion (SuggestionsRoute.HIGHLIGHT_ID_ARG). */
    val highlightId: Long? = (savedStateHandle.get<Long>(SuggestionsRoute.HIGHLIGHT_ID_ARG) ?: -1L).takeIf { it != -1L }

    val suggestions: StateFlow<List<Suggestion>> = userPreferences.signedInEmail
        .flatMapLatest { email -> if (email != null) suggestionRepository.observePending(email) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun approve(suggestion: Suggestion) {
        viewModelScope.launch {
            val userId = userPreferences.signedInEmail.first() ?: return@launch
            approveSuggestionUseCase.approve(userId, suggestion)
        }
    }

    fun reject(suggestion: Suggestion) {
        viewModelScope.launch {
            suggestionRepository.markRejected(suggestion.id)
        }
    }

    /** Approves every currently pending suggestion (the mockup's "אשר הכל"). The caller must confirm with the user first - this performs no confirmation of its own. */
    fun approveAll() {
        viewModelScope.launch {
            val userId = userPreferences.signedInEmail.first() ?: return@launch
            suggestions.value.forEach { suggestion -> approveSuggestionUseCase.approve(userId, suggestion) }
        }
    }
}
