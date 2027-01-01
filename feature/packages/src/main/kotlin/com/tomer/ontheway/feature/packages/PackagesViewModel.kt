package com.tomer.ontheway.feature.packages

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.resolver.CarrierResolver
import com.tomer.ontheway.domain.usecase.AddPackageManuallyUseCase
import com.tomer.ontheway.domain.usecase.AddPackageResult
import com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Scan triggering/progress and the sign-in/reconsent banners now live in [com.tomer.ontheway.AppViewModel]
 * instead, since the scan button moved into the shared top bar (design-ref/on_the_way.html) that's
 * visible across every tab, not just this one - this ViewModel keeps only what's actually
 * Packages-screen-specific: the list itself, the add-package dialog, and the clipboard suggestion.
 */
@HiltViewModel
class PackagesViewModel @Inject constructor(
    private val packageRepository: PackageRepository,
    private val addPackageManuallyUseCase: AddPackageManuallyUseCase,
    private val refreshTrackingUseCase: RefreshTrackingUseCase,
    private val carrierResolver: CarrierResolver,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    private val dismissedClipboardValues = mutableSetOf<String>()

    private val _clipboardSuggestion = MutableStateFlow<String?>(null)
    val clipboardSuggestion: StateFlow<String?> = _clipboardSuggestion.asStateFlow()

    val packages: StateFlow<List<Package>> = userPreferences.userId
        .flatMapLatest { userId -> if (userId != null) packageRepository.observeActive(userId) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun addPackageManually(trackingNumber: String, productName: String?, storeId: String?): AddPackageResult {
        val userId = userPreferences.userId.first() ?: return AddPackageResult.InvalidInput
        val result = addPackageManuallyUseCase.add(userId, trackingNumber, productName, storeId)
        // Register the new package with a tracking provider and fetch its first status
        // immediately, instead of waiting for the next periodic/manual scan - launched separately
        // so a slow provider call never delays the dialog closing on a successful add.
        if (result is AddPackageResult.Added) {
            viewModelScope.launch {
                try {
                    refreshTrackingUseCase.refresh(userId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline or a provider error - the package is saved, and the next scan retries.
                    Log.w("PackagesViewModel", "Refresh after adding a package failed: ${e.message}")
                }
            }
        }
        return result
    }

    /** Fire-and-forget wrapper for the FAB dialog, which can't call a suspend function directly. */
    fun addPackageFromDialog(trackingNumber: String, productName: String?) {
        viewModelScope.launch { addPackageManually(trackingNumber, productName, null) }
    }

    /** Swipe-to-archive on the package card - only called after the user confirms in a dialog, never directly from the swipe gesture itself. */
    fun archive(packageId: Long) {
        viewModelScope.launch { packageRepository.archive(packageId) }
    }

    /** Called when the screen resumes with clipboard text - shows a one-time Snackbar suggestion (SPEC.md section 6). */
    fun onClipboardTextAvailable(text: String) {
        viewModelScope.launch {
            val normalized = text.trim().uppercase()
            Log.d(CLIPBOARD_LOG_TAG, "checking clipboard text: raw length=${text.length} normalized=\"$normalized\"")
            if (normalized.isBlank()) {
                Log.d(CLIPBOARD_LOG_TAG, "skipped: blank after normalization")
                return@launch
            }
            if (normalized in dismissedClipboardValues) {
                Log.d(CLIPBOARD_LOG_TAG, "skipped: already dismissed/added this session for \"$normalized\"")
                return@launch
            }
            if (!carrierResolver.looksLikeTrackingNumber(normalized)) {
                Log.d(CLIPBOARD_LOG_TAG, "skipped: \"$normalized\" does not match any known tracking-number pattern")
                return@launch
            }
            Log.d(CLIPBOARD_LOG_TAG, "\"$normalized\" matched carrier=${carrierResolver.resolve(normalized)}")
            if (packageRepository.trackingNumberExists(normalized)) {
                Log.d(CLIPBOARD_LOG_TAG, "skipped: \"$normalized\" already exists in the app")
                return@launch
            }
            Log.d(CLIPBOARD_LOG_TAG, "showing suggestion for \"$normalized\"")
            _clipboardSuggestion.value = normalized
        }
    }

    fun dismissClipboardSuggestion() {
        _clipboardSuggestion.value?.let { dismissedClipboardValues += it }
        _clipboardSuggestion.value = null
    }

    fun addClipboardSuggestion() {
        val value = _clipboardSuggestion.value ?: return
        viewModelScope.launch {
            addPackageManually(value, null, null)
            dismissedClipboardValues += value
            _clipboardSuggestion.value = null
        }
    }

    private companion object {
        const val CLIPBOARD_LOG_TAG = "ClipboardCheck"
    }
}
