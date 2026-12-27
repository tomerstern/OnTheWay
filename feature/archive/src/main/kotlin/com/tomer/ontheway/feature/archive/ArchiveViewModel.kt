package com.tomer.ontheway.feature.archive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.repository.PackageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArchiveViewModel @Inject constructor(
    private val packageRepository: PackageRepository,
    userPreferences: UserPreferences,
) : ViewModel() {

    val archivedPackages: StateFlow<List<Package>> = userPreferences.signedInEmail
        .flatMapLatest { email -> if (email != null) packageRepository.observeArchived(email) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun restore(packageId: Long) {
        viewModelScope.launch { packageRepository.unarchive(packageId) }
    }

    fun deletePermanently(packageId: Long) {
        viewModelScope.launch { packageRepository.delete(packageId) }
    }
}
