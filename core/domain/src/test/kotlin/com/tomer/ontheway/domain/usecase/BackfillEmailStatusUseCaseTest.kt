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

class BackfillEmailStatusUseCaseTest {

    @Test
    fun `finds a status email already in the mailbox from before the feature existed and appends an EMAIL event`() = runTest {
        val statusEmail = testEmail(
            id = "msg-status",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "משלוח מ- Amazon מספר RU0174820356Z הגיע לארץ ובדרכו אליך.",
            receivedAtEpochMillis = 500L,
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, null, null, null, "msg-carrier", 100L, "RU0174820356Z", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = listOf(statusEmail.id), fullMessagesById = mapOf(statusEmail.id to statusEmail))
        val eventRepo = FakeTrackingEventRepository(packageRepo.packages)
        val useCase = BackfillEmailStatusUseCase(packageRepo, mailSource, eventRepo, FixedTimeProvider)

        useCase.backfill(USER_ID)

        assertThat(mailSource.searchedTerms).containsExactly("RU0174820356Z")
        val (trackingNumberId, event) = eventRepo.appendedEvents.single()
        assertThat(trackingNumberId).isEqualTo(1L)
        assertThat(event.normalizedStatus).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
        assertThat(event.source).isEqualTo(EventSource.EMAIL)
        val updated = packageRepo.packages.single()
        assertThat(updated.normalizedStatus).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
        assertThat(updated.lastUpdateAtEpochMillis).isEqualTo(500L)
    }

    @Test
    fun `backfills an already-archived delivered package too, since it was never registered with a provider`() = runTest {
        val statusEmail = testEmail(
            id = "msg-status",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyPlainText = "Your package RS1740296318Y has been successfully delivered!",
            receivedAtEpochMillis = 200L,
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Wallet", "aliexpress", null, null, "msg-0", 100L, "RS1740296318Y", Carrier.UNKNOWN, NormalizedStatus.DELIVERED)
            archive(1L)
        }
        val mailSource = FakeMailSource(searchResults = listOf(statusEmail.id), fullMessagesById = mapOf(statusEmail.id to statusEmail))
        val eventRepo = FakeTrackingEventRepository(packageRepo.packages)
        val useCase = BackfillEmailStatusUseCase(packageRepo, mailSource, eventRepo, FixedTimeProvider)

        useCase.backfill(USER_ID)

        assertThat(eventRepo.appendedEvents).hasSize(1)
        assertThat(packageRepo.packages.single().isArchived).isTrue()
    }

    @Test
    fun `does nothing for a tracking number with no matching email`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, null, null, null, "msg-0", 100L, "RS1740296318Y", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = emptyList())
        val eventRepo = FakeTrackingEventRepository(packageRepo.packages)
        val useCase = BackfillEmailStatusUseCase(packageRepo, mailSource, eventRepo, FixedTimeProvider)

        useCase.backfill(USER_ID)

        assertThat(eventRepo.appendedEvents).isEmpty()
    }

    @Test
    fun `is safely re-runnable - a second run does not duplicate events already recorded`() = runTest {
        val statusEmail = testEmail(
            id = "msg-status",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "משלוח מ- Amazon מספר RU0174820356Z הגיע לארץ ובדרכו אליך.",
            receivedAtEpochMillis = 500L,
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, null, null, null, "msg-carrier", 100L, "RU0174820356Z", Carrier.UNKNOWN)
        }
        val mailSource = FakeMailSource(searchResults = listOf(statusEmail.id), fullMessagesById = mapOf(statusEmail.id to statusEmail))
        val eventRepo = FakeTrackingEventRepository(packageRepo.packages)
        val useCase = BackfillEmailStatusUseCase(packageRepo, mailSource, eventRepo, FixedTimeProvider)

        useCase.backfill(USER_ID)
        useCase.backfill(USER_ID)

        assertThat(eventRepo.appendedEvents).hasSize(1)
    }

    private class FakeMailSource(
        private val searchResults: List<String> = emptyList(),
        private val fullMessagesById: Map<String, EmailMessage> = emptyMap(),
    ) : MailSource {
        var searchedTerms: List<String> = emptyList()

        override suspend fun listRecentMessageIds(sinceEpochMillis: Long) = MailIdListResult(emptyList(), null, false)
        override suspend fun listMessageIdsSinceHistoryId(historyId: String) = MailIdListResult(emptyList(), null, false)
        override suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> = emptyList()

        override suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> {
            val results = messageIds.mapNotNull { fullMessagesById[it] }
            results.forEach { onFetched(it) }
            return results
        }

        override suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String> {
            searchedTerms = terms
            return searchResults
        }

        override suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String> = emptyList()
    }

    private object FixedTimeProvider : TimeProvider {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
    }

    /** Dedups by (timestamp, description, status) the same way RoomTrackingEventRepository does, so re-running the use case is exercised faithfully. */
    private class FakeTrackingEventRepository(private val packages: List<Package>) : TrackingEventRepository {
        val appendedEvents = mutableListOf<Pair<Long, TrackingEventData>>()

        override fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>> {
            val trackingNumberIds = packages.firstOrNull { it.id == packageId }?.trackingNumbers?.map { it.id }.orEmpty()
            val events = appendedEvents
                .filter { it.first in trackingNumberIds }
                .mapIndexed { index, (trackingNumberId, data) ->
                    TrackingEvent(
                        id = index.toLong(),
                        trackingNumberId = trackingNumberId,
                        trackingNumberValue = "",
                        timestampEpochMillis = data.timestampEpochMillis,
                        location = data.location,
                        description = data.description,
                        normalizedStatus = data.normalizedStatus,
                        hasTimeComponent = data.hasTimeComponent,
                        source = data.source,
                    )
                }
            return flowOf(events)
        }
        override suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>) {
            val existingKeys = appendedEvents
                .filter { it.first == trackingNumberId }
                .map { Triple(it.second.timestampEpochMillis, it.second.description, it.second.normalizedStatus) }
                .toSet()
            events.forEach { event ->
                if (Triple(event.timestampEpochMillis, event.description, event.normalizedStatus) in existingKeys) return@forEach
                appendedEvents += trackingNumberId to event
            }
        }
        override suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long? = null
        override suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData? = null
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
        override suspend fun updateDetails(packageId: Long, productName: String?, storeId: String?, orderNumber: String?, productImageLocalPath: String?, externalTrackingUrl: String?) = Unit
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

        override suspend fun archive(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isArchived = true)
        }

        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }
}
