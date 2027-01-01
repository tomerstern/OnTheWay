package com.tomer.ontheway.feature.details

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.sms.IsraelPostPageLoader
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.PickupPoint
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.PickupPointRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.usecase.AddTrackingNumberResult
import com.tomer.ontheway.domain.usecase.AddTrackingNumberToPackageUseCase
import com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailsUiState(
    val pkg: Package? = null,
    val events: List<TrackingEvent> = emptyList(),
    /** Only while the package is actually waiting to be collected. */
    val pickupPoint: PickupPoint? = null,
    val pickupDetailsLoad: PickupDetailsLoad = PickupDetailsLoad.IDLE,
)

/**
 * Assisted-injected rather than reading [DetailsRoute.PACKAGE_ID_ARG] off a `SavedStateHandle` -
 * since the Details sheet is no longer a nav-graph destination (it's rendered as an overlay above
 * the packages list, see [com.tomer.ontheway.feature.details.DetailsScreen]'s doc), there is no
 * nav backstack entry to carry the id as a saved-state argument anymore.
 */
@HiltViewModel(assistedFactory = DetailsViewModel.Factory::class)
class DetailsViewModel @AssistedInject constructor(
    @Assisted val packageId: Long,
    private val packageRepository: PackageRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val addTrackingNumberToPackageUseCase: AddTrackingNumberToPackageUseCase,
    private val refreshTrackingUseCase: RefreshTrackingUseCase,
    private val userPreferences: UserPreferences,
    private val pickupPointRepository: PickupPointRepository,
    private val israelPostPageLoader: IsraelPostPageLoader,
) : ViewModel() {

    private val pickupDetailsLoad = MutableStateFlow(PickupDetailsLoad.IDLE)

    @AssistedFactory
    interface Factory {
        fun create(packageId: Long): DetailsViewModel
    }

    val uiState: StateFlow<DetailsUiState> = packageRepository.observeById(packageId)
        .flatMapLatest { pkg ->
            if (pkg == null) {
                flowOf(DetailsUiState())
            } else {
                combine(
                    trackingEventRepository.observeForPackage(packageId),
                    pickupPointRepository.observeForPackage(packageId),
                    pickupDetailsLoad,
                ) { events, pickupPoint, load ->
                    DetailsUiState(pkg, events, pickupPoint.takeIf { pkg.normalizedStatus == NormalizedStatus.READY_FOR_PICKUP }, load)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsUiState())

    init {
        viewModelScope.launch { loadPickupDetails(uiState.map { it.pickupPoint }.filterNotNull().first()) }
    }

    /** Hours and the last collection day, read from Israel Post's page once per opening of this screen and again only when they are old. */
    private suspend fun loadPickupDetails(point: PickupPoint) {
        if (point.courier != Carrier.ISRAEL_POST) return
        val fetchedAt = point.detailsFetchedAtEpochMillis
        if (fetchedAt != null && System.currentTimeMillis() - fetchedAt < PICKUP_DETAILS_MAX_AGE_MILLIS) return
        pickupDetailsLoad.value = PickupDetailsLoad.LOADING
        val details = try {
            israelPostPageLoader.load(point.trackingNumberValue)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DetailsViewModel", "Reading the pickup point's page failed: ${e.message}")
            null
        }
        if (details != null) pickupPointRepository.saveDetails(point.trackingNumberId, details, System.currentTimeMillis())
        pickupDetailsLoad.value = if (details != null) PickupDetailsLoad.IDLE else PickupDetailsLoad.FAILED
    }

    private companion object {
        const val PICKUP_DETAILS_MAX_AGE_MILLIS = 12L * 60 * 60 * 1000
    }

    fun updateProductName(name: String) {
        viewModelScope.launch { packageRepository.updateProductNameManually(packageId, name) }
    }

    fun archive() {
        viewModelScope.launch { packageRepository.archive(packageId) }
    }

    fun unarchive() {
        viewModelScope.launch { packageRepository.unarchive(packageId) }
    }

    fun delete() {
        viewModelScope.launch { packageRepository.delete(packageId) }
    }

    fun resumeTracking() {
        viewModelScope.launch { packageRepository.resumeTracking(packageId) }
    }

    suspend fun addTrackingNumber(trackingNumber: String): AddTrackingNumberResult {
        val pkg = uiState.value.pkg ?: return AddTrackingNumberResult.InvalidInput
        val userId = userPreferences.userId.first() ?: return AddTrackingNumberResult.InvalidInput
        val result = addTrackingNumberToPackageUseCase.add(userId, pkg, trackingNumber)
        // Same as adding a whole package by hand: look its status up now rather than on the next
        // scan. Fire-and-forget, so a slow provider never holds the dialog open.
        if (result == AddTrackingNumberResult.Added) {
            viewModelScope.launch {
                try {
                    refreshTrackingUseCase.refresh(userId, userPreferences.emailCoverageThresholdDays.first())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline or a provider error - the number is saved, and the next scan retries.
                    Log.w("DetailsViewModel", "Refresh after adding a tracking number failed: ${e.message}")
                }
            }
        }
        return result
    }
}
