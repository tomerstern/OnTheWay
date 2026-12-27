package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.mail.MailIdListResult
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.testEmail
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class BackfillAmazonOrdersUseCaseTest {

    @Test
    fun `finds an old Amazon shipped email and creates its package`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
        )
        val packageRepo = FakePackageRepository()
        val useCase = BackfillAmazonOrdersUseCase(
            mailSource = FakeMailSource(searchResults = listOf(email.id), messagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
            trackingEventRepository = FakeTrackingEventRepository(),
            imageCacheRepository = FakeImageCacheRepository(),
            timeProvider = object : TimeProvider {
                override fun nowEpochMillis(): Long = 1_700_000_000_000L
            },
        )

        useCase.backfill(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
        assertThat(packageRepo.packages.single().trackingNumbers.single().carrier).isEqualTo(Carrier.AMAZON_ORDER)
    }

    @Test
    fun `re-running the backfill does not create a duplicate package`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
        )
        val packageRepo = FakePackageRepository()
        val useCase = BackfillAmazonOrdersUseCase(
            mailSource = FakeMailSource(searchResults = listOf(email.id), messagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
            trackingEventRepository = FakeTrackingEventRepository(),
            imageCacheRepository = FakeImageCacheRepository(),
            timeProvider = object : TimeProvider {
                override fun nowEpochMillis(): Long = 1_700_000_000_000L
            },
        )

        useCase.backfill(USER_ID)
        useCase.backfill(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
        assertThat(packageRepo.packages.single().trackingNumbers).hasSize(1)
    }

    private class FakeMailSource(
        private val searchResults: List<String>,
        private val messagesById: Map<String, EmailMessage>,
    ) : MailSource {
        override suspend fun listRecentMessageIds(sinceEpochMillis: Long): MailIdListResult = MailIdListResult(emptyList(), null, false)
        override suspend fun listMessageIdsSinceHistoryId(historyId: String): MailIdListResult = MailIdListResult(emptyList(), null, false)
        override suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> = emptyList()
        override suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> {
            val results = messageIds.mapNotNull { messagesById[it] }
            results.forEach { onFetched(it) }
            return results
        }
        override suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String> = emptyList()
        override suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String> = searchResults
    }

    private class FakeTrackingEventRepository : TrackingEventRepository {
        override fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>> = flowOf(emptyList())
        override suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>) = Unit
        override suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long? = null
        override suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData? = null
    }

    private class FakeImageCacheRepository : ImageCacheRepository {
        override suspend fun downloadAndCache(imageUrl: String): String? = null
        override suspend fun isValidProductImage(localPath: String): Boolean = true
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()
        private var nextId = 1L
        private var nextTrackingId = 1L

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages.filter { !it.isArchived })
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(packages.filter { it.isArchived })
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })
        override suspend fun getAllActive(userId: String): List<Package> = packages.filter { !it.isArchived }
        override suspend fun getAll(userId: String): List<Package> = packages

        override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? =
            packages.firstOrNull { it.storeId == storeId && it.orderNumber == orderNumber }

        override suspend fun findByTrackingNumber(value: String): Package? =
            packages.firstOrNull { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun trackingNumberExists(value: String): Boolean =
            packages.any { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun findTrackingNumberId(value: String): Long? =
            packages.firstNotNullOfOrNull { pkg -> pkg.trackingNumbers.firstOrNull { it.value == value }?.id }

        override suspend fun getIncomplete(userId: String): List<Package> = packages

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
                externalTrackingUrl = externalTrackingUrl,
            )
            return id
        }

        override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(trackingNumbers = existing.trackingNumbers + TrackingNumberRecord(nextTrackingId++, value, carrier, addedAtEpochMillis))
        }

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

        override suspend fun clearProductImage(packageId: Long) = Unit
        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit
        override suspend fun markRegisteredForTracking(packageId: Long) = Unit

        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(
                normalizedStatus = normalizedStatus,
                lastUpdateDescription = lastUpdateDescription,
                lastUpdateAtEpochMillis = lastUpdateAtEpochMillis,
            )
        }

        override suspend fun markStale(packageId: Long) = Unit
        override suspend fun resumeTracking(packageId: Long) = Unit
        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }
}
