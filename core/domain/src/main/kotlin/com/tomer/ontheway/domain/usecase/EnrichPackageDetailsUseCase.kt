package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.extraction.ProductDetailsExtractors
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Backfills product name/image/store/order number for packages whose own source email didn't
 * have them (typically a carrier notification like Israel Post, which only mentions the tracking
 * number) by searching the mailbox - bounded to the last [RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS]
 * (1 year), wider than the normal 30-day scan window since the original order/shipping email (e.g.
 * from AliExpress) can be much older than that, but not unbounded - for the package's tracking
 * number(s) and order number, and extracting details from whichever result looks like the
 * original email. Run after a regular scan, not as a replacement for it.
 *
 * Also reconsiders any active package whose [Package.storeId] currently names a *carrier*
 * (Israel Post, UPS, ...) even if productName/image are already set - a carrier is never the
 * store it was bought from, and should be replaced by a real store the moment one is found.
 */
class EnrichPackageDetailsUseCase(
    private val mailSource: MailSource,
    private val packageRepository: PackageRepository,
    private val imageCacheRepository: ImageCacheRepository,
    private val timeProvider: TimeProvider,
    private val logger: EnrichPackageDetailsLogger = EnrichPackageDetailsLogger.NONE,
) {
    suspend fun enrich(userId: String) {
        val candidates = (packageRepository.getIncomplete(userId) + packageRepository.getAllActive(userId).filter { it.hasCarrierAsStore() })
            .distinctBy { it.id }
        for (pkg in candidates) enrichOne(pkg)
    }

    private fun Package.hasCarrierAsStore(): Boolean = KnownStores.findById(storeId)?.category == StoreCategory.CARRIER

    private suspend fun enrichOne(pkg: Package) {
        val searchTerms = (
            pkg.trackingNumbers.filter { it.carrier != Carrier.STORE_ORDER }.map { it.value } +
                // A small store's short order number ("21874") would match all sorts of unrelated emails.
                listOfNotNull(pkg.orderNumber?.takeIf { it.length >= MIN_ORDER_NUMBER_SEARCH_LENGTH })
            ).distinct()
        // An approved order suggestion has a package but none of its email's details yet.
        val orderEmailId = pkg.sourceEmailMessageId?.takeIf { pkg.trackingNumbers.any { number -> number.carrier == Carrier.STORE_ORDER } }
        if (searchTerms.isEmpty() && orderEmailId == null) return

        val foundIds = if (searchTerms.isEmpty()) {
            emptyList()
        } else {
            mailSource.searchMessageIds(searchTerms, timeProvider.nowEpochMillis() - RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS)
        }
        val messageIds = (listOfNotNull(orderEmailId) + foundIds).distinct()
        logger.onSearchResult(pkg.id, searchTerms, messageIds)
        if (messageIds.isEmpty()) return

        val pkgStoreIsCarrier = pkg.hasCarrierAsStore()
        // These track what's still missing *across* emails, not just within pkg's own snapshot -
        // mailSource.fetchFullMessages already fetched every candidate up front (no extra Gmail
        // quota from looking at all of them), so there's no reason to settle for the first email
        // that has *something* useful and stop there. That used to mean a package whose first
        // matched email only had a store's brand logo (or no image at all) could get permanently
        // stuck without a real product photo: every future enrichment run would re-search the same
        // terms, hit the same first email again, and stop again before ever reaching a later email
        // with the real photo.
        var nameFilled = !pkg.productName.isNullOrBlank()
        var storeFilled = pkg.storeId != null && !pkgStoreIsCarrier
        var orderFilled = pkg.orderNumber != null
        var imageFilled = pkg.productImageLocalPath != null

        for (email in mailSource.fetchFullMessages(messageIds)) {
            if (nameFilled && storeFilled && orderFilled && imageFilled) return

            val store = StoreMatcher.match(email.senderEmail, email.senderName)
            val details = ProductDetailsExtractors.forStore(store ?: KnownStores.findById(pkg.storeId)).extract(email)

            val newProductName = details.productName?.takeIf { !nameFilled }
            // A real store replaces a carrier wrongly recorded as the store, as well as filling a missing one.
            val newStoreId = store?.takeIf { it.category == StoreCategory.STORE }?.id?.takeIf { !storeFilled }
            val newOrderNumber = details.orderNumber?.takeIf { !orderFilled }
            val newImagePath = details.imageUrl?.takeIf { !imageFilled }?.let { imageCacheRepository.downloadAndCache(it) }

            logger.onEmailExamined(pkg.id, email.id, email.senderEmail, store?.id, newProductName, newImagePath, newStoreId)

            if (newProductName == null && newImagePath == null && newStoreId == null && newOrderNumber == null) continue

            packageRepository.updateDetails(
                packageId = pkg.id,
                productName = newProductName,
                storeId = newStoreId,
                orderNumber = newOrderNumber,
                productImageLocalPath = newImagePath,
            )
            if (newProductName != null) nameFilled = true
            if (newStoreId != null) storeFilled = true
            if (newOrderNumber != null) orderFilled = true
            if (newImagePath != null) imageFilled = true
        }
    }

    private companion object {
        const val MIN_ORDER_NUMBER_SEARCH_LENGTH = 8
    }
}

/** Pure logging seam (:core:domain has no Android dependency, so no android.util.Log here) - :core:data wires a real implementation for on-device debugging. */
interface EnrichPackageDetailsLogger {
    fun onSearchResult(packageId: Long, searchTerms: List<String>, messageIds: List<String>)
    fun onEmailExamined(packageId: Long, messageId: String, senderEmail: String, matchedStoreId: String?, newProductName: String?, newImageUrl: String?, newStoreId: String?)

    companion object {
        val NONE = object : EnrichPackageDetailsLogger {
            override fun onSearchResult(packageId: Long, searchTerms: List<String>, messageIds: List<String>) = Unit
            override fun onEmailExamined(packageId: Long, messageId: String, senderEmail: String, matchedStoreId: String?, newProductName: String?, newImageUrl: String?, newStoreId: String?) = Unit
        }
    }
}
