package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.DeliveryStatusDetector
import com.tomer.ontheway.domain.detection.EmailStatusDetector
import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.detection.StoreOrderEmailDetector
import com.tomer.ontheway.domain.detection.TrackingNumberDetector
import com.tomer.ontheway.domain.extraction.ProductDetailsExtractors
import com.tomer.ontheway.domain.mail.MailIdListResult
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.ConfidenceLevel
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.TrackingCandidate
import com.tomer.ontheway.domain.privacy.PiiMasker
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ScanProgressRepository
import com.tomer.ontheway.domain.repository.ScannedEmailRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.repository.SyncStateRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Scans Gmail for shipment emails and turns them into packages/suggestions (SPEC.md section 4-7).
 * Runs a full 30-day scan when there's no stored historyId yet (first run, or after the Gmail
 * History API reports the old one expired); otherwise an incremental scan from that historyId.
 *
 * Cost control and resumability (SPEC.md section 4): ids are listed cheaply first, then only
 * unscanned ones get a lightweight metadata fetch to decide whether a full fetch is worth it
 * (known sender, or the subject/sender alone already look tracking-related - this deliberately
 * never filters purely by sender, so a genuine tracking email from an unrecognized store still
 * gets a full fetch). Ids queued for a full fetch are persisted via [ScanProgressRepository]
 * *before* fetching starts and removed one at a time as each completes, so a scan interrupted by
 * rate-limiting (handled inside [MailSource]'s implementation) or process death resumes exactly
 * where it stopped - already-decided ids aren't re-decided, and already-scanned ids are skipped
 * for free without ever calling the mail source again.
 *
 * Merging across carrier/store emails for the same shipment: if *any* high-confidence tracking
 * number found in an email already belongs to an existing package (whether this exact email's
 * own primary number, or a second number that happens to co-occur with it - e.g. a carrier
 * handoff notice that quotes both the original and the local tracking number), every new number
 * from this email is added to that *same* package instead of creating a second one, and the
 * package is enriched with whatever this email adds that it was missing (SPEC.md section 7).
 */
class ScanMailboxUseCase(
    private val mailSource: MailSource,
    private val detector: TrackingNumberDetector,
    private val packageRepository: PackageRepository,
    private val suggestionRepository: SuggestionRepository,
    private val scannedEmailRepository: ScannedEmailRepository,
    private val syncStateRepository: SyncStateRepository,
    private val scanProgressRepository: ScanProgressRepository,
    private val imageCacheRepository: ImageCacheRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val timeProvider: TimeProvider,
) {
    private val amazonOrderPackageSync = AmazonOrderPackageSync(packageRepository, trackingEventRepository, imageCacheRepository, timeProvider)

    private val storeOrderPackageSync = StoreOrderPackageSync(packageRepository, trackingEventRepository, imageCacheRepository, timeProvider)

    suspend fun scan(userId: String, onProgress: suspend (processed: Int, total: Int) -> Unit = { _, _ -> }): ScanResult {
        val idListResult = resolveMessageIds(userId)
        val unscannedIds = idListResult.messageIds.filterNot { scannedEmailRepository.isScanned(it) }

        val pendingFullFetch = scanProgressRepository.getPendingMessageIds(userId).toMutableList()
        // Total covers both freshly-listed unscanned ids and anything already queued from a prior
        // interrupted attempt (which might not reappear in this listing, e.g. a history replay edge case).
        val totalThisCycle = (unscannedIds + pendingFullFetch).distinct().size
        val idsToDecide = unscannedIds.filterNot { it in pendingFullFetch }

        val counters = ScanCounters()
        val progressMutex = Mutex()
        onProgress(0, totalThisCycle)

        if (idsToDecide.isNotEmpty()) {
            mailSource.fetchMessageStubs(idsToDecide) { stub ->
                progressMutex.withLock {
                    if (looksWorthFullFetch(stub)) {
                        // Not done yet - it still needs a full fetch, counted there instead.
                        // Counting it here too would double-count it against totalThisCycle.
                        pendingFullFetch += stub.id
                        scanProgressRepository.setPendingMessageIds(userId, pendingFullFetch)
                    } else {
                        scannedEmailRepository.markScanned(stub.id, userId, timeProvider.nowEpochMillis())
                        counters.processed++
                        onProgress(counters.processed, totalThisCycle)
                    }
                }
            }
        }

        if (pendingFullFetch.isNotEmpty()) {
            mailSource.fetchFullMessages(pendingFullFetch.toList()) { email ->
                handleFullMessage(userId, email, counters, progressMutex, totalThisCycle, onProgress)
            }
        }

        if (idListResult.newHistoryId != null) {
            syncStateRepository.setLastHistoryId(userId, idListResult.newHistoryId)
        }
        syncStateRepository.setLastSyncAtEpochMillis(userId, timeProvider.nowEpochMillis())

        return ScanResult(
            emailsScanned = totalThisCycle,
            packagesCreated = counters.packagesCreated,
            trackingNumbersLinkedToExistingPackages = counters.trackingNumbersLinked,
            suggestionsCreated = counters.suggestionsCreated,
            singleNewSuggestionId = counters.suggestionIds.singleOrNull(),
            statusChanges = counters.statusChanges,
        )
    }

    private suspend fun handleFullMessage(
        userId: String,
        email: EmailMessage,
        counters: ScanCounters,
        progressMutex: Mutex,
        totalThisCycle: Int,
        onProgress: suspend (processed: Int, total: Int) -> Unit,
    ) {
        // Detection (pure/CPU-only) runs outside the lock so it can happen concurrently across
        // in-flight fetches; only the repository/counter mutations below need to be serialized.
        val candidates = detector.detect(email)
        val highConfidence = candidates.filter { it.confidence == ConfidenceLevel.HIGH }
        val orderMatch = StoreOrderEmailDetector.detect(email)
        val senderStoreId = StoreMatcher.match(email.senderEmail, email.senderName)?.takeIf { it.category == StoreCategory.STORE }?.id
        val orderNumbers = (StoreOrderEmailDetector.referencedOrderNumbers(email) + listOfNotNull(orderMatch?.orderNumber)).distinct()
        progressMutex.withLock {
            if (highConfidence.isEmpty() && orderMatch != null) {
                // An order email with no real tracking number. Any low-confidence number in it is the
                // order's own number or similar, so it isn't offered separately.
                when (val result = storeOrderPackageSync.sync(userId, email, orderMatch)) {
                    StoreOrderPackageSync.Result.Created -> counters.packagesCreated++
                    is StoreOrderPackageSync.Result.Updated -> result.statusChange?.let { counters.statusChanges += it }
                    StoreOrderPackageSync.Result.NeedsApproval -> createOrderSuggestionIfNew(userId, email, orderMatch)?.let {
                        counters.suggestionsCreated++
                        counters.suggestionIds += it
                    }
                    StoreOrderPackageSync.Result.Ignored -> Unit
                }
                finishMessage(userId, email, counters, totalThisCycle, onProgress)
                return@withLock
            }
            if (candidates.isEmpty()) {
                // No real tracking number at all - the only case left worth checking is an
                // Amazon order email that tracks purely by its own order/shipment id (see
                // AmazonOrderEmailDetector's doc). Every other sender with zero candidates is
                // genuinely not a shipment email and is correctly left untouched.
                when (val result = amazonOrderPackageSync.sync(userId, email)) {
                    is AmazonOrderPackageSync.Result.Created -> counters.packagesCreated++
                    is AmazonOrderPackageSync.Result.Linked -> {
                        counters.trackingNumbersLinked++
                        result.statusChange?.let { counters.statusChanges += it }
                    }
                    null -> Unit
                }
                finishMessage(userId, email, counters, totalThisCycle, onProgress)
                return@withLock
            }
            // A tracking number for an order that already has its own package joins that package.
            val linkedPackage = highConfidence.firstNotNullOfOrNull { packageRepository.findByTrackingNumber(it.normalizedValue) }
                ?: if (highConfidence.isNotEmpty() && senderStoreId != null) storeOrderPackageSync.findByOrderNumbers(senderStoreId, orderNumbers) else null

            if (linkedPackage != null) {
                for (candidate in highConfidence) {
                    if (packageRepository.trackingNumberExists(candidate.normalizedValue)) continue
                    packageRepository.addTrackingNumber(linkedPackage.id, userId, candidate.normalizedValue, candidate.carrier, timeProvider.nowEpochMillis())
                    counters.trackingNumbersLinked++
                }
                enrichPackageFromEmail(linkedPackage, email)
                recordEmailDerivedStatus(userId, linkedPackage, highConfidence.first().normalizedValue, email, counters)
                for (candidate in candidates.filter { it.confidence == ConfidenceLevel.LOW }) {
                    if (packageRepository.trackingNumberExists(candidate.normalizedValue)) continue
                    createSuggestionIfNew(userId, email, candidate)?.let {
                        counters.suggestionsCreated++
                        counters.suggestionIds += it
                    }
                }
            } else {
                for (candidate in candidates) {
                    if (packageRepository.trackingNumberExists(candidate.normalizedValue)) continue
                    when (candidate.confidence) {
                        ConfidenceLevel.HIGH -> {
                            if (addToExistingOrNewPackage(userId, email, candidate, counters)) counters.trackingNumbersLinked++ else counters.packagesCreated++
                        }
                        ConfidenceLevel.LOW -> {
                            createSuggestionIfNew(userId, email, candidate)?.let {
                                counters.suggestionsCreated++
                                counters.suggestionIds += it
                            }
                        }
                    }
                }
            }
            if (senderStoreId != null && orderNumbers.isNotEmpty()) {
                highConfidence.firstNotNullOfOrNull { packageRepository.findByTrackingNumber(it.normalizedValue) }
                    ?.let { storeOrderPackageSync.linkOrders(userId, it.id, senderStoreId, orderNumbers) }
            }
            finishMessage(userId, email, counters, totalThisCycle, onProgress)
        }
    }

    private suspend fun finishMessage(
        userId: String,
        email: EmailMessage,
        counters: ScanCounters,
        totalThisCycle: Int,
        onProgress: suspend (processed: Int, total: Int) -> Unit,
    ) {
        scannedEmailRepository.markScanned(email.id, userId, timeProvider.nowEpochMillis())
        scanProgressRepository.removePendingMessageId(userId, email.id)
        counters.processed++
        onProgress(counters.processed, totalThisCycle)
    }

    /** Fills in whatever [pkg] is missing (product name, image, store, order number) from this email, without overwriting anything it already has. */
    private suspend fun enrichPackageFromEmail(pkg: Package, email: EmailMessage) {
        val store = StoreMatcher.match(email.senderEmail, email.senderName)
        val details = ProductDetailsExtractors.forStore(store ?: KnownStores.findById(pkg.storeId)).extract(email)

        val newProductName = details.productName?.takeIf { pkg.productName.isNullOrBlank() }
        // A carrier (e.g. Israel Post) is never the store - only a genuine STORE sender can set
        // storeId, and even then only while the package doesn't already have a real store on it.
        val pkgStoreIsCarrier = KnownStores.findById(pkg.storeId)?.category == StoreCategory.CARRIER
        val newStoreId = store?.takeIf { it.category == StoreCategory.STORE }?.id?.takeIf { pkg.storeId == null || pkgStoreIsCarrier }
        val newOrderNumber = details.orderNumber?.takeIf { pkg.orderNumber == null }
        val newImageUrl = details.imageUrl?.takeIf { pkg.productImageLocalPath == null }

        if (newProductName == null && newStoreId == null && newOrderNumber == null && newImageUrl == null) return

        packageRepository.updateDetails(
            packageId = pkg.id,
            productName = newProductName,
            storeId = newStoreId,
            orderNumber = newOrderNumber,
            productImageLocalPath = newImageUrl?.let { imageCacheRepository.downloadAndCache(it) },
        )
    }

    /** Never gates on sender alone - a genuine tracking email from an unrecognized store must still get a full fetch. */
    private fun looksWorthFullFetch(stub: EmailMessage): Boolean {
        if (StoreMatcher.match(stub.senderEmail, stub.senderName) != null) return true
        return StoreOrderEmailDetector.subjectLooksLikeOrder(stub.subject) || detector.detect(stub).isNotEmpty()
    }

    private suspend fun resolveMessageIds(userId: String): MailIdListResult {
        val lastHistoryId = syncStateRepository.getLastHistoryId(userId)
        if (lastHistoryId == null) {
            return mailSource.listRecentMessageIds(timeProvider.nowEpochMillis() - INITIAL_SCAN_WINDOW_MILLIS)
        }
        val incremental = mailSource.listMessageIdsSinceHistoryId(lastHistoryId)
        if (incremental.historyExpired) {
            return mailSource.listRecentMessageIds(timeProvider.nowEpochMillis() - INITIAL_SCAN_WINDOW_MILLIS)
        }
        return incremental
    }

    /** Returns true if linked to an existing package, false if a new package was created. */
    private suspend fun addToExistingOrNewPackage(userId: String, email: EmailMessage, candidate: TrackingCandidate, counters: ScanCounters): Boolean {
        val extractor = ProductDetailsExtractors.forStore(candidate.matchedStore)
        val details = extractor.extract(email)
        // A carrier notification (e.g. Israel Post) is never the store it was bought from - leave
        // storeId null in that case so EnrichPackageDetailsUseCase can still find the real store later.
        val storeId = candidate.matchedStore?.takeIf { it.category == StoreCategory.STORE }?.id

        val existingPackage = if (details.orderNumber != null && storeId != null) {
            packageRepository.findByOrderNumber(userId, storeId, details.orderNumber)
        } else {
            null
        }

        if (existingPackage != null) {
            packageRepository.addTrackingNumber(existingPackage.id, userId, candidate.normalizedValue, candidate.carrier, timeProvider.nowEpochMillis())
            recordEmailDerivedStatus(userId, existingPackage, candidate.normalizedValue, email, counters)
            return true
        }

        // productName is left null (not the sender/store name, not the raw subject) when nothing
        // was actually extracted - the UI shows a "package from <store>" placeholder instead.
        val localImagePath = details.imageUrl?.let { imageCacheRepository.downloadAndCache(it) }
        // Never register an already-delivered shipment with the tracking provider - it would
        // waste paid/free quota on a package that will never move again (SPEC.md section 7).
        val initialStatus = if (DeliveryStatusDetector.looksDelivered(email)) NormalizedStatus.DELIVERED else NormalizedStatus.INFO_RECEIVED
        packageRepository.create(
            userId = userId,
            productName = details.productName,
            storeId = storeId,
            orderNumber = details.orderNumber,
            productImageLocalPath = localImagePath,
            sourceEmailMessageId = email.id,
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
            initialTrackingNumber = candidate.normalizedValue,
            initialCarrier = candidate.carrier,
            initialNormalizedStatus = initialStatus,
        )
        recordEmailDerivedEvent(userId, candidate.normalizedValue, email)
        return false
    }

    /**
     * Records the email's own detected status for a package that already exists (so it can also
     * advance [Package.normalizedStatus] if this is newer than what's recorded), at zero provider-
     * quota cost (SPEC.md section 7). [trackingNumberValue] is the number this email concerns -
     * the event is attached to that specific tracking number's history. A real status transition
     * (not just a newer-timestamped repeat of the same status) is appended to [counters]'s
     * statusChanges so [ScanMailboxWorker][com.tomer.ontheway.core.data.worker.ScanMailboxWorker]
     * can notify it the same way it already does for [RefreshTrackingUseCase]'s provider-driven
     * changes - this live per-scan path is distinct from [BackfillEmailStatusUseCase], which
     * recomputes old history and must never notify.
     */
    private suspend fun recordEmailDerivedStatus(userId: String, pkg: Package, trackingNumberValue: String, email: EmailMessage, counters: ScanCounters) {
        val match = EmailStatusDetector.detect(email) ?: return
        val trackingNumberId = packageRepository.findTrackingNumberId(trackingNumberValue) ?: return
        trackingEventRepository.appendEvents(
            trackingNumberId,
            userId,
            listOf(TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)),
        )
        // Guards against regressing a status that's already moved on from a later provider/email
        // event - unlike RefreshTrackingUseCase's own rule (which must never compare against
        // wall-clock creation time), both sides of this comparison are genuine "latest known"
        // markers, so the guard is safe and necessary here.
        if (email.receivedAtEpochMillis > pkg.lastUpdateAtEpochMillis) {
            val changed = match.normalizedStatus != pkg.normalizedStatus
            packageRepository.applyStatusUpdate(pkg.id, match.normalizedStatus, match.description, email.receivedAtEpochMillis)
            if (changed) counters.statusChanges += PackageStatusChange(pkg.id, pkg.productName, pkg.storeId, match.normalizedStatus)
        }
    }

    /** Same as [recordEmailDerivedStatus], for a package just created in this same call - there's no prior status to risk regressing, so it only inserts the event. */
    private suspend fun recordEmailDerivedEvent(userId: String, trackingNumberValue: String, email: EmailMessage) {
        val match = EmailStatusDetector.detect(email) ?: return
        val trackingNumberId = packageRepository.findTrackingNumberId(trackingNumberValue) ?: return
        trackingEventRepository.appendEvents(
            trackingNumberId,
            userId,
            listOf(TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)),
        )
    }

    /** Returns the new suggestion's id, or null if none was created. */
    private suspend fun createSuggestionIfNew(userId: String, email: EmailMessage, candidate: TrackingCandidate): Long? {
        if (suggestionRepository.isRejected(userId, candidate.normalizedValue)) return null
        if (suggestionRepository.existsPendingOrApproved(userId, candidate.normalizedValue)) return null
        return suggestionRepository.create(
            userId = userId,
            value = candidate.normalizedValue,
            carrier = candidate.carrier,
            storeId = candidate.matchedStore?.id,
            sourceEmailMessageId = email.id,
            snippet = candidate.snippet,
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
        )
    }

    /** An unrecognized store's order. The snippet is "<sender name>\n<subject>", which is what the Suggestions card shows. */
    private suspend fun createOrderSuggestionIfNew(userId: String, email: EmailMessage, match: StoreOrderEmailDetector.Match): Long? {
        if (suggestionRepository.isRejected(userId, match.referenceValue)) return null
        if (suggestionRepository.existsPendingOrApproved(userId, match.referenceValue)) return null
        return suggestionRepository.create(
            userId = userId,
            value = match.referenceValue,
            carrier = Carrier.STORE_ORDER,
            storeId = null,
            sourceEmailMessageId = email.id,
            snippet = PiiMasker.mask(email.senderName.ifBlank { email.senderEmail.substringAfterLast('@') } + "\n" + email.subject.trim()),
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
        )
    }

    private class ScanCounters {
        var processed = 0
        var packagesCreated = 0
        var trackingNumbersLinked = 0
        var suggestionsCreated = 0
        val suggestionIds = mutableListOf<Long>()
        val statusChanges = mutableListOf<PackageStatusChange>()
    }

    private companion object {
        const val INITIAL_SCAN_WINDOW_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
