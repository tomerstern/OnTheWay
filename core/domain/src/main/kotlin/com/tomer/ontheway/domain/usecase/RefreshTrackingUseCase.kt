package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.detection.TestTrackingNumberFilter
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Registers newly-created packages with the tracking provider and refreshes status for already-
 * registered ones (SPEC.md section 7). Quota conservation (explicit product requirement): a
 * package is registered with [TrackingProvider.register] **at most once ever** - never again once
 * [com.tomer.ontheway.domain.model.Package.isRegisteredForTracking] is true, and never at all for
 * a package whose status is already DELIVERED (it was created that way because the originating
 * email already showed delivery, or it reached DELIVERED through a previous refresh - either way
 * it will never move again, so polling it further would also waste quota for nothing).
 *
 * The package's displayed status/description/last-update-time always reflects the single most
 * recent event across all of its tracking numbers, by timestamp - never compared against the
 * package's own `lastUpdateAtEpochMillis`, since that field starts out as wall-clock creation
 * time, which is almost always *later* than a provider's historical event timestamps on the very
 * first refresh; comparing against it there would wrongly suppress the correct, newer status.
 *
 * Which provider a tracking number is registered with is pinned at registration time
 * ([com.tomer.ontheway.domain.model.TrackingNumberRecord.providerId]) and never changes afterward,
 * even if quota exhaustion later makes a *different* provider the preferred one for new
 * registrations - only a *new* registration walks [TrackingProviderRegistry.priorityOrder] to find
 * the first provider whose locally-tracked quota isn't exhausted.
 */
class RefreshTrackingUseCase(
    private val trackingProviderRegistry: TrackingProviderRegistry,
    private val packageRepository: PackageRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val providerQuotaRepository: ProviderQuotaRepository,
    private val timeProvider: TimeProvider,
) {
    suspend fun refresh(userId: String, emailCoverageThresholdDays: Int = DEFAULT_EMAIL_COVERAGE_THRESHOLD_DAYS): RefreshResult {
        val statusChanges = mutableListOf<PackageStatusChange>()
        val now = timeProvider.nowEpochMillis()

        for (pkg in packageRepository.getAllActive(userId)) {
            if (pkg.normalizedStatus == NormalizedStatus.DELIVERED) continue

            if (now - pkg.lastUpdateAtEpochMillis > STALE_THRESHOLD_MILLIS) {
                if (!pkg.isStale) packageRepository.markStale(pkg.id)
                continue
            }

            // A tracking number's carrier can be stale (e.g. approved before its courier was added
            // to KnownStores, so it was guessed from the bare-digit pattern alone) - re-derive it
            // from the package's own store whenever that store maps to a confirmed carrier, since
            // the PROVIDER_UNSUPPORTED_CARRIERS/EMAIL_COVERABLE_CARRIERS gates below key off this
            // field. Corrected in-memory too (not just persisted) so this same pass uses it.
            val storeCarrier = KnownStores.findById(pkg.storeId)?.carrier
            val trackingNumbers = if (storeCarrier != null) {
                pkg.trackingNumbers.map { trackingNumber ->
                    if (trackingNumber.carrier == storeCarrier || trackingNumber.carrier.isOrderReference) {
                        trackingNumber
                    } else {
                        packageRepository.updateTrackingNumberCarrier(trackingNumber.id, storeCarrier)
                        trackingNumber.copy(carrier = storeCarrier)
                    }
                }
            } else {
                pkg.trackingNumbers
            }

            // Per-shipment quota conservation: register each tracking number with the provider
            // at most once ever, capturing the trackerId it hands back - every later status
            // check goes through fetchStatus(trackerId), never by re-registering. An obviously
            // hand-typed placeholder value (e.g. a test package left over from manual testing)
            // is never registered at all - it would never resolve to anything real and would
            // just waste provider quota.
            //
            // Four reasons registration is deliberately *deferred* rather than attempted (and in
            // all of them markRegisteredForTracking is NOT called, so the package is re-checked on
            // the next refresh pass instead of being stuck unregistered forever):
            //  - the package is still only an order, with no real tracking number to register - marking
            //    it registered now would leave the number that arrives later untracked forever;
            //  - the package's carrier is one Israel Post/AliExpress send their own status emails
            //    for, and such an email has arrived recently enough (zero-cost coverage, SPEC.md
            //    section 7) - re-checked every pass since that coverage can lapse;
            //  - the user has no API key for any provider, so status comes from emails and texts only -
            //    re-checked every pass since a key may be added later;
            //  - every provider in priority order has its locally-tracked registration quota
            //    already at its configured limit - re-checked every pass since a MONTHLY quota
            //    rolls over or the user may raise a limit.
            val awaitsTrackingNumber = trackingNumbers.all { it.carrier.isOrderReference }
            var freshTrackerIds: Map<String, String> = emptyMap()
            var freshProviderId: String? = null
            if (!pkg.isRegisteredForTracking && !awaitsTrackingNumber && !isCoveredByEmailUpdates(pkg, trackingNumbers, now, emailCoverageThresholdDays)) {
                val chosenProviderId = trackingProviderRegistry.priorityOrder().firstOrNull { id ->
                    val quota = providerQuotaRepository.getState(id, now)
                    quota.limit == null || quota.used < quota.limit
                }
                if (chosenProviderId != null) {
                    val registerable = trackingNumbers
                        .filterNot { TestTrackingNumberFilter.looksLikeTestValue(it.value) }
                        .filterNot { it.carrier in PROVIDER_UNSUPPORTED_CARRIERS }
                        .map { it.value }
                    if (registerable.isNotEmpty()) {
                        freshProviderId = chosenProviderId
                        val registered = trackingProviderRegistry.provider(freshProviderId).register(registerable)
                        freshTrackerIds = registered.associate { it.trackingNumber to it.trackerId }
                        for (trackingNumber in trackingNumbers) {
                            freshTrackerIds[trackingNumber.value]?.let { packageRepository.setTrackerId(trackingNumber.id, freshProviderId, it) }
                        }
                        if (freshTrackerIds.isNotEmpty()) providerQuotaRepository.recordRegistration(chosenProviderId, now)
                    }
                    packageRepository.markRegisteredForTracking(pkg.id)
                }
            }

            // Already has a real store, not a carrier misattributed as one - no need to look for a hint.
            var storeIsKnown = KnownStores.findById(pkg.storeId)?.category == StoreCategory.STORE
            for (trackingNumber in trackingNumbers) {
                val trackerId = trackingNumber.trackerId ?: freshTrackerIds[trackingNumber.value] ?: continue
                val providerId = trackingNumber.providerId ?: freshProviderId
                // Its key was removed - calling anyway would fail and stop every other package's refresh.
                if (!trackingProviderRegistry.isAvailable(providerId)) continue
                val result = trackingProviderRegistry.provider(providerId).fetchStatus(trackerId)
                trackingEventRepository.appendEvents(trackingNumber.id, userId, result.events)

                // Ship24 sometimes identifies the carrier even when CarrierResolver's pattern
                // match couldn't (e.g. a non-standard tracking number shape) - adopt it once known.
                if (result.carrier != Carrier.UNKNOWN && trackingNumber.carrier == Carrier.UNKNOWN) {
                    packageRepository.updateTrackingNumberCarrier(trackingNumber.id, result.carrier)
                }

                // A carrier's own tracking events sometimes name the actual store (e.g. "shipped
                // from Amazon") - use that to replace a carrier wrongly recorded as the store.
                if (!storeIsKnown) {
                    val hint = result.events.firstNotNullOfOrNull { StoreMatcher.matchStoreInText(it.description) }
                    if (hint != null) {
                        packageRepository.updateDetails(pkg.id, productName = null, storeId = hint.id, orderNumber = null, productImageLocalPath = null)
                        storeIsKnown = true
                    }
                }

                for (linked in result.linkedTrackingNumbers) {
                    if (!packageRepository.trackingNumberExists(linked)) {
                        packageRepository.addTrackingNumber(pkg.id, userId, linked, result.carrier, now)
                    }
                }
            }

            // The single most recent event across this package's FULL persisted history (every
            // tracking number, every source) - not just what this pass's own provider fetch
            // returned. A provider's fetch can lag behind a status already recorded from a status
            // email (SPEC.md section 7): picking only this pass's events would regress the
            // package right back to the provider's staler status on every subsequent refresh.
            val event = trackingEventRepository.latestEvent(trackingNumbers.map { it.id })
            if (event != null) {
                val changed = event.normalizedStatus != pkg.normalizedStatus
                packageRepository.applyStatusUpdate(pkg.id, event.normalizedStatus, event.description, event.timestampEpochMillis)
                if (changed) statusChanges += PackageStatusChange(pkg.id, pkg.productName, pkg.storeId, event.normalizedStatus)
            }
        }

        return RefreshResult(statusChanges)
    }

    /** True if [pkg]'s carrier is one Israel Post/AliExpress send status emails for, and such an email has arrived within [thresholdDays] (or it was created that recently and none has arrived yet - a grace period, not an assumption of failure). */
    private suspend fun isCoveredByEmailUpdates(pkg: Package, trackingNumbers: List<TrackingNumberRecord>, now: Long, thresholdDays: Int): Boolean {
        val coverableIds = trackingNumbers.filter { it.carrier in EMAIL_COVERABLE_CARRIERS }.map { it.id }
        if (coverableIds.isEmpty()) return false
        // The carrier's text messages cover a package just as its emails do.
        val latestFreeUpdate = listOf(EventSource.EMAIL, EventSource.SMS)
            .mapNotNull { trackingEventRepository.latestEventTimestamp(coverableIds, it) }
            .maxOrNull()
        val baseline = latestFreeUpdate ?: pkg.createdAtEpochMillis
        return now - baseline <= thresholdDays * DAY_MILLIS
    }

    companion object {
        const val STALE_THRESHOLD_MILLIS = 365L * 24 * 60 * 60 * 1000
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val DEFAULT_EMAIL_COVERAGE_THRESHOLD_DAYS = 5
        val EMAIL_COVERABLE_CARRIERS = setOf(Carrier.ISRAEL_POST, Carrier.CAINIAO)

        /**
         * Neither Ship24 nor 17TRACK lists Bar Ltd (בר הפצה) as a supported courier (checked
         * against their public courier directories) - registering it would just waste a
         * registration call on a guaranteed NOT_FOUND. Unlike [EMAIL_COVERABLE_CARRIERS] (a grace
         * period that still falls back to registration once email coverage lapses, for carriers
         * the provider genuinely can track), a tracking number with one of these carriers is never
         * registered at all - its status only ever comes from the carrier's own status emails via
         * [ScanMailboxUseCase.recordEmailDerivedStatus] / [ScanMailboxUseCase.recordEmailDerivedEvent].
         * [Carrier.CHEETAH], [Carrier.HFD] and [Carrier.PARCEL_HOME] are here to save quota, not because providers were found
         * not to know them: their own texts already cover the trip up to the pickup shelf.
         */
        val PROVIDER_UNSUPPORTED_CARRIERS = setOf(Carrier.BAR_LTD, Carrier.CHEETAH, Carrier.HFD, Carrier.PARCEL_HOME, Carrier.AMAZON_ORDER, Carrier.STORE_ORDER)
    }
}

data class PackageStatusChange(
    val packageId: Long,
    val productName: String?,
    val storeId: String?,
    val newStatus: NormalizedStatus,
    /** Where the package is waiting, when a text message named the place. */
    val pickupPlace: String? = null,
)

data class RefreshResult(val statusChanges: List<PackageStatusChange>)
