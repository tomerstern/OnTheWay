package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.PickupPoint
import com.tomer.ontheway.domain.model.PickupPointDetails
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.PickupPointRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.sms.ShipmentSmsParser
import com.tomer.ontheway.domain.sms.ShipmentSmsParserTest
import com.tomer.ontheway.domain.sms.SmsMessage
import com.tomer.ontheway.domain.sms.SmsSource
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class ScanSmsUseCaseTest {
    private val packages = FakePackageRepository()
    private val events = FakeTrackingEventRepository()
    private val pickups = FakePickupPointRepository()

    private suspend fun scan(vararg messages: SmsMessage) = ScanSmsUseCase(
        object : SmsSource {
            override suspend fun receivedSince(sinceEpochMillis: Long) = messages.filter { it.receivedAtEpochMillis > sinceEpochMillis }
        },
        packages, events, pickups,
        object : TimeProvider {
            override fun nowEpochMillis() = 9_000L
        },
    ).scan("me", 0L)

    private suspend fun addPackage(carrier: Carrier = Carrier.UNKNOWN) =
        packages.create("me", "מנורה", null, null, null, null, 9_000L, NUMBER, carrier, NormalizedStatus.INFO_RECEIVED, null)

    private val waiting = SmsMessage("Israel_Post", ShipmentSmsParserTest.WAITING, 5_000L)
    private val arrived = SmsMessage("Israel_Post", "שלום,\nמשלוח מספר $NUMBER מחו\"ל הגיע לארץ ובדרכו אליך.", 4_000L)

    @Test
    fun `messages update a known package, mark the source and store the pickup point`() = runTest {
        addPackage()

        val result = scan(waiting, arrived)

        val pkg = packages.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(pkg.lastUpdateAtEpochMillis).isEqualTo(5_000L)
        assertThat(pkg.trackingNumbers.single().carrier).isEqualTo(Carrier.ISRAEL_POST)
        assertThat(events.stored.map { it.source }.distinct()).containsExactly(EventSource.SMS)
        assertThat(pickups.saved).containsExactly("הפינה של דנה בע\"מ" to "ג 1234")
        assertThat(result.packagesCreated).isEqualTo(0)
        assertThat(result.statusChanges.single().newStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(result.statusChanges.single().pickupPlace).isEqualTo("הפינה של דנה בע\"מ, הרצל 5 חולון")
    }

    @Test
    fun `a newer recorded status is not pushed back by an older message`() = runTest {
        val id = addPackage()
        packages.applyStatusUpdate(id, NormalizedStatus.DELIVERED, "נמסר", 6_000L)
        events.stored += TrackingEventData(6_000L, null, "נמסר", NormalizedStatus.DELIVERED)

        val result = scan(waiting)

        assertThat(packages.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
        assertThat(result.statusChanges).isEmpty()
        assertThat(events.stored).hasSize(2)
    }

    @Test
    fun `Israel Post opens a package for an unknown number, once, without a status change on top`() = runTest {
        val result = scan(arrived, waiting)

        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(result.statusChanges).isEmpty()
        val pkg = packages.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(pkg.productName).isNull()
        assertThat(pkg.storeId).isNull()
    }

    @Test
    fun `Cheetah opens a package for an unknown number and stores the pickup point`() = runTest {
        val result = scan(SmsMessage("CHEETAH", ShipmentSmsParserTest.CHEETAH_WAITING, 5_000L))

        assertThat(result.packagesCreated).isEqualTo(1)
        val pkg = packages.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(pkg.trackingNumbers.single().value).isEqualTo("CN26111400012345")
        assertThat(pkg.trackingNumbers.single().carrier).isEqualTo(Carrier.CHEETAH)
        assertThat(pickups.saved).containsExactly("צ'יטה שופס ח\"ן ק.שרת" to "3031")
    }

    @Test
    fun `Epost's survey marks the package collected, and only that one`() = runTest {
        val handedOver = SmsMessage("0529997777", "ההזמנה שלך מעלי אקספרס שמספרה 99400001 הועברה לחברת המשלוחים HFD", 3_000L)
        val ready = SmsMessage("0529997777", ShipmentSmsParserTest.EPOST_WAITING, 5_000L)
        val survey = SmsMessage("0529997777", ShipmentSmsParserTest.EPOST_SURVEY, 6_000L)

        assertThat(scan(handedOver, ready).packagesCreated).isEqualTo(1)
        val pkg = packages.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(pkg.storeId).isEqualTo("aliexpress")
        assertThat(pkg.trackingNumbers.single().carrier).isEqualTo(Carrier.HFD)

        scan(survey.copy(body = survey.body.replace("AbC123", "Other1")))
        assertThat(packages.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)

        assertThat(scan(survey).statusChanges.single().newStatus).isEqualTo(NormalizedStatus.DELIVERED)
        assertThat(packages.packages).hasSize(1)
    }

    @Test
    fun `any other sender only updates numbers the app already follows`() = runTest {
        val courier = SmsMessage("Courier", "חבילה $NUMBER יצאה למסירה", 5_000L)

        assertThat(scan(courier).packagesCreated).isEqualTo(0)
        assertThat(packages.packages).isEmpty()

        addPackage()
        scan(courier)
        assertThat(packages.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.OUT_FOR_DELIVERY)
        assertThat(packages.packages.single().trackingNumbers.single().carrier).isEqualTo(Carrier.UNKNOWN)
    }

    private class FakeTrackingEventRepository : TrackingEventRepository {
        val stored = mutableListOf<TrackingEventData>()
        override fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>> = flowOf(emptyList())
        override suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>) { stored += events }
        override suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long? = null
        override suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData? = stored.maxByOrNull { it.timestampEpochMillis }
    }

    private inner class FakePickupPointRepository : PickupPointRepository {
        val saved = mutableListOf<Pair<String, String?>>()
        private val numberIdByLink = mutableMapOf<String, Long>()
        override suspend fun trackingNumberByLink(userId: String, link: String): String? =
            packages.packages.flatMap { it.trackingNumbers }.firstOrNull { it.id == numberIdByLink[link] }?.value
        override fun observeForPackage(packageId: Long): Flow<PickupPoint?> = flowOf(null)
        override suspend fun saveFromSms(userId: String, trackingNumberId: Long, pickup: ShipmentSmsParser.Pickup, notifiedAtEpochMillis: Long) {
            saved += pickup.name to pickup.shelfCode
            pickup.confirmUrl?.let { numberIdByLink[it] = trackingNumberId }
        }
        override suspend fun saveDetails(trackingNumberId: Long, details: PickupPointDetails, fetchedAtEpochMillis: Long) = Unit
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
                trackingNumbers = listOf(
                    TrackingNumberRecord(nextTrackingId++, initialTrackingNumber, initialCarrier, createdAtEpochMillis),
                ),
                externalTrackingUrl = externalTrackingUrl,
            )
            return id
        }

        override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers + TrackingNumberRecord(nextTrackingId++, value, carrier, addedAtEpochMillis),
            )
        }

        override suspend fun setTrackerId(trackingNumberId: Long, providerId: String, trackerId: String) {
            val index = packages.indexOfFirst { pkg -> pkg.trackingNumbers.any { it.id == trackingNumberId } }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers.map {
                    if (it.id == trackingNumberId) it.copy(trackerId = trackerId, providerId = providerId) else it
                },
            )
        }

        override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) {
            val index = packages.indexOfFirst { pkg -> pkg.trackingNumbers.any { it.id == trackingNumberId } }
            packages[index] = packages[index].copy(
                trackingNumbers = packages[index].trackingNumbers.map { if (it.id == trackingNumberId) it.copy(carrier = carrier) else it },
            )
        }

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

        override suspend fun updateProductNameManually(packageId: Long, productName: String) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(productName = productName)
        }

        override suspend fun clearProductImage(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(productImageLocalPath = null)
        }

        override suspend fun markRegisteredForTracking(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isRegisteredForTracking = true)
        }

        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(
                normalizedStatus = normalizedStatus,
                lastUpdateDescription = lastUpdateDescription,
                lastUpdateAtEpochMillis = lastUpdateAtEpochMillis,
            )
        }

        override suspend fun markStale(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isStale = true, normalizedStatus = NormalizedStatus.STALE)
        }

        override suspend fun resumeTracking(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isStale = false)
        }

        override suspend fun archive(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isArchived = true)
        }

        override suspend fun unarchive(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isArchived = false)
        }

        override suspend fun delete(packageId: Long) {
            packages.removeAll { it.id == packageId }
        }
    }

    private companion object {
        const val NUMBER = "RS1740283956Y"
    }
}
