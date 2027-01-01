package com.tomer.ontheway.feature.suggestions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.usecase.ApproveSuggestionUseCase
import com.tomer.ontheway.domain.usecase.LinkSuggestionToPackageUseCase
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
    private val linkSuggestionToPackageUseCase: LinkSuggestionToPackageUseCase,
    private val packageRepository: PackageRepository,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    /** Set only when this screen was opened from a notification tap for one specific suggestion (SuggestionsRoute.HIGHLIGHT_ID_ARG). */
    val highlightId: Long? = (savedStateHandle.get<Long>(SuggestionsRoute.HIGHLIGHT_ID_ARG) ?: -1L).takeIf { it != -1L }

    val suggestions: StateFlow<List<Suggestion>> = userPreferences.userId
        .flatMapLatest { userId -> if (userId != null) suggestionRepository.observePending(userId) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** What a suggestion can be linked to. */
    val activePackages: StateFlow<List<Package>> = userPreferences.userId
        .flatMapLatest { userId -> if (userId != null) packageRepository.observeActive(userId) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun link(suggestion: Suggestion, pkg: Package) {
        viewModelScope.launch {
            val userId = userPreferences.userId.first() ?: return@launch
            linkSuggestionToPackageUseCase.link(userId, suggestion, pkg)
        }
    }

    fun approve(suggestion: Suggestion) {
        viewModelScope.launch {
            val userId = userPreferences.userId.first() ?: return@launch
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
            val userId = userPreferences.userId.first() ?: return@launch
            suggestions.value.forEach { suggestion -> approveSuggestionUseCase.approve(userId, suggestion) }
        }
    }
}
