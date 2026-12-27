package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.mail.MailIdListResult
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.testEmail
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class EnrichPackageDetailsUseCaseTest {

    @Test
    fun `backfills product name and image from the original order email found by searching the whole mailbox`() = runTest {
        val orderEmail = testEmail(
            id = "msg-order",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = """<img src="https://ae01.alicdn.com/kf/item.jpg"><p>Package details . Phone Case x1</p>""",
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, "israel_post", null, null, "msg-carrier", 0L, "RS9876543210Q", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = listOf(orderEmail.id), fullMessagesById = mapOf(orderEmail.id to orderEmail))
        val useCase = EnrichPackageDetailsUseCase(mailSource, packageRepo, FakeImageCacheRepository(), FixedTimeProvider)

        useCase.enrich(USER_ID)

        val updated = packageRepo.packages.single()
        assertThat(updated.productName).isEqualTo("Phone Case")
        assertThat(updated.productImageLocalPath).isEqualTo("cached:https://ae01.alicdn.com/kf/item.jpg")
        // Israel Post (the carrier the package was created with) is replaced by the real store once found.
        assertThat(updated.storeId).isEqualTo("aliexpress")
        assertThat(mailSource.searchedTerms).containsExactly("RS9876543210Q")
    }

    @Test
    fun `a package already fully enriched except that its storeId is a carrier is still searched again to correct it`() = runTest {
        val orderEmail = testEmail(
            id = "msg-order",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = """<p>Package details . Phone Case x1</p>""",
        )
        val packageRepo = FakePackageRepository().apply {
            // productName and image are already set - only storeId (wrongly a carrier) is wrong.
            create(USER_ID, "Phone Case", "israel_post", null, "existing.jpg", "msg-carrier", 0L, "RS9876543210Q", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = listOf(orderEmail.id), fullMessagesById = mapOf(orderEmail.id to orderEmail))
        val useCase = EnrichPackageDetailsUseCase(mailSource, packageRepo, FakeImageCacheRepository(), FixedTimeProvider)

        useCase.enrich(USER_ID)

        assertThat(packageRepo.packages.single().storeId).isEqualTo("aliexpress")
        // Fields that were already correct are left untouched.
        assertThat(packageRepo.packages.single().productImageLocalPath).isEqualTo("existing.jpg")
    }

    @Test
    fun `does nothing when the package already has a product name, image, and a real store`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Phone Case", "aliexpress", null, "existing.jpg", "msg-0", 0L, "RS9876543210Q", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource()
        val useCase = EnrichPackageDetailsUseCase(mailSource, packageRepo, FakeImageCacheRepository(), FixedTimeProvider)

        useCase.enrich(USER_ID)

        assertThat(mailSource.searchCallCount).isEqualTo(0)
    }

    @Test
    fun `keeps checking further search results for an image when the first useful email's image is rejected`() = runTest {
        // Regression: the first matched email has real tracking context (fills productName) but
        // its only image is a store logo, which ImageCacheRepository.downloadAndCache rejects
        // (real-world equivalent: OkHttpImageCacheRepository's pixel-shape check). Enrichment must
        // not stop there - it should keep looking at the next already-fetched email and find the
        // real photo instead of leaving the package stuck with no image forever.
        val firstEmail = testEmail(
            id = "msg-1",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = """<img src="https://ae01.alicdn.com/kf/logo.png"><p>Package details . Phone Case x1</p>""",
        )
        val secondEmail = testEmail(
            id = "msg-2",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = """<img src="https://ae01.alicdn.com/kf/real-photo.jpg">""",
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, "aliexpress", null, null, "msg-carrier", 0L, "RS9876543210Q", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(
            searchResults = listOf(firstEmail.id, secondEmail.id),
            fullMessagesById = mapOf(firstEmail.id to firstEmail, secondEmail.id to secondEmail),
        )
        val imageCacheRepo = object : ImageCacheRepository {
            override suspend fun downloadAndCache(imageUrl: String): String? =
                if (imageUrl.contains("logo")) null else "cached:$imageUrl"
            override suspend fun isValidProductImage(localPath: String): Boolean = true
        }
        val useCase = EnrichPackageDetailsUseCase(mailSource, packageRepo, imageCacheRepo, FixedTimeProvider)

        useCase.enrich(USER_ID)

        val updated = packageRepo.packages.single()
        assertThat(updated.productName).isEqualTo("Phone Case")
        assertThat(updated.productImageLocalPath).isEqualTo("cached:https://ae01.alicdn.com/kf/real-photo.jpg")
    }

    @Test
    fun `does nothing when the search finds no results`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, null, null, null, "msg-0", 0L, "RS9876543210Q", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = emptyList())
        val useCase = EnrichPackageDetailsUseCase(mailSource, packageRepo, FakeImageCacheRepository(), FixedTimeProvider)

        useCase.enrich(USER_ID)

        assertThat(packageRepo.packages.single().productName).isNull()
    }

    private class FakeMailSource(
        private val searchResults: List<String> = emptyList(),
        private val fullMessagesById: Map<String, EmailMessage> = emptyMap(),
    ) : MailSource {
        var searchCallCount = 0
        var searchedTerms: List<String> = emptyList()

        override suspend fun listRecentMessageIds(sinceEpochMillis: Long) = MailIdListResult(emptyList(), null, false)
        override suspend fun listMessageIdsSinceHistoryId(historyId: String) = MailIdListResult(emptyList(), null, false)
        override suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> = emptyList()

        override suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> {
            val results = messageIds.mapNotNull { fullMessagesById[it] }
            results.forEach { onFetched(it) }
            return results
        }

        override suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String> = emptyList()

        override suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String> {
            searchCallCount++
            searchedTerms = terms
            return searchResults
        }
    }

    private object FixedTimeProvider : TimeProvider {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()
        private var nextId = 1L
        private var nextTrackingId = 1L

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages)
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(emptyList())
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })
        override suspend fun getAllActive(userId: String): List<Package> = packages.filter { !it.isArchived }
        override suspend fun getAll(userId: String): List<Package> = packages
        override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? = null

        override suspend fun findByTrackingNumber(value: String): Package? =
            packages.firstOrNull { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun trackingNumberExists(value: String): Boolean =
            packages.any { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun findTrackingNumberId(value: String): Long? =
            packages.firstNotNullOfOrNull { pkg -> pkg.trackingNumbers.firstOrNull { it.value == value }?.id }

        override suspend fun getIncomplete(userId: String): List<Package> =
            packages.filter { !it.isArchived && (it.productName.isNullOrBlank() || it.productImageLocalPath == null) }

        override suspend fun create(
            userId: String,
            productName: String?,
            storeId: String?,
            orderNumber: String?,
            productImageLocalPath: String?,
            sourceEmailMessageId: String?,
            createdAtEpochMillis: Long,
            initialTrackingNumber: String,
            initialCarrier: Carrier,
            initialNormalizedStatus: NormalizedStatus,
            externalTrackingUrl: String?,
        ): Long {
            val id = nextId++
            packages += Package(
                id = id,
                userId = userId,
                productName = productName,
                storeId = storeId,
                orderNumber = orderNumber,
                productImageLocalPath = productImageLocalPath,
                normalizedStatus = initialNormalizedStatus,
                isArchived = false,
                isStale = false,
                createdAtEpochMillis = createdAtEpochMillis,
                lastUpdateAtEpochMillis = createdAtEpochMillis,
                lastUpdateDescription = null,
                sourceEmailMessageId = sourceEmailMessageId,
                trackingNumbers = listOf(TrackingNumberRecord(nextTrackingId++, initialTrackingNumber, initialCarrier, createdAtEpochMillis)),
            )
            return id
        }

        override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) = Unit

        override suspend fun setTrackerId(trackingNumberId: Long, providerId: String, trackerId: String) = Unit
        override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) = Unit

        override suspend fun updateDetails(
            packageId: Long,
            productName: String?,
            storeId: String?,
            orderNumber: String?,
            productImageLocalPath: String?,
            externalTrackingUrl: String?,
        ) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                productName = productName ?: existing.productName,
                storeId = storeId ?: existing.storeId,
                orderNumber = orderNumber ?: existing.orderNumber,
                productImageLocalPath = productImageLocalPath ?: existing.productImageLocalPath,
                externalTrackingUrl = externalTrackingUrl ?: existing.externalTrackingUrl,
            )
        }

        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit

        override suspend fun clearProductImage(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(productImageLocalPath = null)
        }
        override suspend fun markRegisteredForTracking(packageId: Long) = Unit
        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) = Unit
        override suspend fun markStale(packageId: Long) = Unit
        override suspend fun resumeTracking(packageId: Long) = Unit
        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }

    private class FakeImageCacheRepository : ImageCacheRepository {
        override suspend fun downloadAndCache(imageUrl: String): String? = "cached:$imageUrl"
        override suspend fun isValidProductImage(localPath: String): Boolean = true
    }
}
