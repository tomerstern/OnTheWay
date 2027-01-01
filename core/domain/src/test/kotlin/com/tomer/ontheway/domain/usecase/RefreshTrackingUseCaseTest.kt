package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.ProviderQuotaState
import com.tomer.ontheway.domain.model.QuotaRenewalPolicy
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.RegisteredTracker
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.tracking.TrackingProvider
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import com.tomer.ontheway.domain.tracking.TrackingStatusResult
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"
private const val NOW = 1_700_000_000_000L
private const val DAY_MILLIS = 24L * 60 * 60 * 1000

class RefreshTrackingUseCaseTest {

    @Test
    fun `a never-registered package is registered once, its trackerId is persisted, and status is fetched by that trackerId`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.INFO_RECEIVED, isRegistered = false)
        }
        val provider = FakeTrackingProvider(
            trackerIdByNumber = mapOf("LP00123456789012" to "tracker-1"),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW)),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).containsExactly(listOf("LP00123456789012"))
        assertThat(provider.fetchStatusCalls).containsExactly("tracker-1")
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isTrue()
        assertThat(packageRepo.packages.single().trackingNumbers.single().trackerId).isEqualTo("tracker-1")
        assertThat(packageRepo.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.IN_TRANSIT)
        assertThat(result.statusChanges).hasSize(1)
    }

    @Test
    fun `a package already registered is never registered again and is fetched by its stored trackerId, never by re-posting the tracking number`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1")
        }
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW)),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(provider.fetchStatusCalls).containsExactly("tracker-1")
    }

    @Test
    fun `a DELIVERED package is never registered or polled again`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.DELIVERED, isRegistered = false)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(provider.fetchStatusCalls).isEmpty()
    }

    @Test
    fun `a package with no update for over 365 days is marked STALE and skipped`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1")
                .copy(lastUpdateAtEpochMillis = NOW - 366L * 24 * 60 * 60 * 1000)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().isStale).isTrue()
        assertThat(provider.fetchStatusCalls).isEmpty()
    }

    @Test
    fun `a new tracking number returned by the provider is added to the package without a second registration`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1")
        }
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW, linked = listOf("RR123456785CN"))),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value })
            .containsExactly("LP00123456789012", "RR123456785CN")
        assertThat(provider.registerCalls).isEmpty()
    }

    @Test
    fun `a tracking number the provider failed to register is skipped when fetching status, without blocking the rest of the package`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.INFO_RECEIVED, isRegistered = false)
        }
        // The provider silently drops a tracking number it couldn't register (absent from the
        // returned list) - this must not throw when fetchStatus is attempted for it.
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.fetchStatusCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isTrue()
    }

    @Test
    fun `the package status reflects the latest event even though every event predates the package's own wall-clock creation time`() = runTest {
        // This is exactly the real-device bug: lastUpdateAtEpochMillis starts out as wall-clock
        // creation time (today), which is always later than a provider's historical events - a
        // naive ">= pkg.lastUpdateAtEpochMillis" guard would wrongly keep the package stuck on
        // its creation-time status forever.
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174829413Z", NormalizedStatus.INFO_RECEIVED, isRegistered = true, trackerId = "tracker-1")
        }
        val oldEvent = TrackingEventData(NOW - 10 * DAY_MILLIS, "Tel Aviv", "Info received", NormalizedStatus.INFO_RECEIVED)
        val newEvent = TrackingEventData(NOW - 2 * DAY_MILLIS, "Jerusalem", "Delivered to addressee", NormalizedStatus.DELIVERED)
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.DELIVERED, NOW - 2 * DAY_MILLIS, events = listOf(oldEvent, newEvent))),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
        assertThat(packageRepo.packages.single().lastUpdateDescription).isEqualTo("Delivered to addressee")
        assertThat(result.statusChanges.single().newStatus).isEqualTo(NormalizedStatus.DELIVERED)
    }

    @Test
    fun `a provider refresh never regresses status behind an already-recorded newer email event`() = runTest {
        // Real-device bug: a status email ("arrived in Israel") was already recorded and had
        // correctly advanced the package's status, but the very next refresh's provider fetch
        // only knew about its own older historical event and unconditionally overwrote the
        // package back to that staler status - this is CLAUDE.md's rule that the latest-event
        // pick must never compare against wall-clock time taken too far: it also must not pick
        // only THIS pass's own fetched events while ignoring a newer one already on record.
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RS1740358127Y", NormalizedStatus.INFO_RECEIVED, isRegistered = true, trackerId = "tracker-1")
        }
        val staleProviderEvent = TrackingEventData(NOW - 10 * DAY_MILLIS, null, "Info received", NormalizedStatus.INFO_RECEIVED)
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.INFO_RECEIVED, NOW - 10 * DAY_MILLIS, events = listOf(staleProviderEvent))),
        )
        val newerEmailEvent = TrackingEventData(
            NOW - 1 * DAY_MILLIS,
            null,
            "in your country/region",
            NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY,
            source = EventSource.EMAIL,
        )
        val trackingEventRepo = FakeTrackingEventRepository(preseededEvents = mapOf(1L to newerEmailEvent))
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, trackingEventRepo, FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
    }

    @Test
    fun `a carrier Ship24 identifies is adopted when the local tracking number's carrier is UNKNOWN`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174829413Z", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1", carrier = Carrier.UNKNOWN)
        }
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW, carrier = Carrier.ISRAEL_POST)),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().trackingNumbers.single().carrier).isEqualTo(Carrier.ISRAEL_POST)
    }

    @Test
    fun `a store name mentioned in an event description replaces a carrier wrongly recorded as the store`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174829413Z", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1", storeId = "israel_post")
        }
        val event = TrackingEventData(NOW, "Tel Aviv", "Shipped from Amazon", NormalizedStatus.IN_TRANSIT)
        val provider = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW, events = listOf(event))),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(packageRepo.packages.single().storeId).isEqualTo("amazon")
    }

    @Test
    fun `an obviously hand-typed test tracking number is never registered with the provider`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RS0000000001Z", NormalizedStatus.INFO_RECEIVED, isRegistered = false)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isTrue()
    }

    @Test
    fun `an order with no tracking number yet is never registered, and stays eligible for the number that comes later`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "ORDER:ALIEXPRESS:1124000000000001", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.STORE_ORDER, storeId = "aliexpress")
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isFalse()
    }

    @Test
    fun `a Bar Ltd package is never registered with the provider, since neither Ship24 nor 17TRACK support that courier`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "104739285162", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.BAR_LTD, storeId = null)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(provider.fetchStatusCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isTrue()
    }

    @Test
    fun `a tracking number already registered with one provider keeps fetching from, and is never re-registered with, that same provider even when a different provider is now preferred`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "LP00123456789012", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1", providerId = "ship24")
        }
        val ship24 = FakeTrackingProvider(
            trackerIdByNumber = emptyMap(),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.DELIVERED, NOW)),
        )
        val seventeenTrack = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val registry = FakeTrackingProviderRegistry(mapOf("ship24" to ship24, "17track" to seventeenTrack), priority = listOf("17track", "ship24"))
        val useCase = RefreshTrackingUseCase(registry, packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(ship24.fetchStatusCalls).containsExactly("tracker-1")
        assertThat(seventeenTrack.fetchStatusCalls).isEmpty()
        assertThat(ship24.registerCalls).isEmpty()
        assertThat(seventeenTrack.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
    }

    @Test
    fun `a never-registered package falls back to the next provider in priority order once the first is quota-exhausted`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "1Z999AA10123456784", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.UPS)
        }
        val ship24 = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "ship24-tracker"), statusByTrackerId = emptyMap())
        val seventeenTrack = FakeTrackingProvider(
            trackerIdByNumber = mapOf("1Z999AA10123456784" to "17track-tracker"),
            statusByTrackerId = mapOf("17track-tracker" to result(NormalizedStatus.IN_TRANSIT, NOW)),
        )
        val registry = FakeTrackingProviderRegistry(mapOf("ship24" to ship24, "17track" to seventeenTrack), priority = listOf("ship24", "17track"))
        val quotaRepo = FakeProviderQuotaRepository(
            states = mapOf("ship24" to ProviderQuotaState(used = 10, limit = 10, renewalPolicy = QuotaRenewalPolicy.MONTHLY, nextRenewalEpochMillis = null)),
        )
        val useCase = RefreshTrackingUseCase(registry, packageRepo, FakeTrackingEventRepository(), quotaRepo, FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(ship24.registerCalls).isEmpty()
        assertThat(seventeenTrack.registerCalls).containsExactly(listOf("1Z999AA10123456784"))
        assertThat(packageRepo.packages.single().trackingNumbers.single().providerId).isEqualTo("17track")
        assertThat(quotaRepo.recordedRegistrations).containsExactly("17track")
    }

    @Test
    fun `a never-registered Israel Post package with a recent email-sourced event is not registered, deferring to the next refresh pass`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174820356Z", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.ISRAEL_POST)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val trackingEventRepo = FakeTrackingEventRepository(emailEventsByTrackingNumberId = mapOf(1L to NOW - 2 * DAY_MILLIS))
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, trackingEventRepo, FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.refresh(USER_ID, emailCoverageThresholdDays = 5)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isFalse()
    }

    @Test
    fun `a recent text message covers a package whose last email is old`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174820356Z", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.ISRAEL_POST)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val trackingEventRepo = FakeTrackingEventRepository(
            emailEventsByTrackingNumberId = mapOf(1L to NOW - 20 * DAY_MILLIS),
            smsEventsByTrackingNumberId = mapOf(1L to NOW - 1 * DAY_MILLIS),
        )

        RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, trackingEventRepo, FakeProviderQuotaRepository(), FixedTimeProvider)
            .refresh(USER_ID, emailCoverageThresholdDays = 5)

        assertThat(provider.registerCalls).isEmpty()
    }

    @Test
    fun `an Israel Post package whose email coverage has lapsed beyond the threshold falls back to provider registration`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "RU0174820356Z", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.ISRAEL_POST)
        }
        val provider = FakeTrackingProvider(
            trackerIdByNumber = mapOf("RU0174820356Z" to "tracker-1"),
            statusByTrackerId = mapOf("tracker-1" to result(NormalizedStatus.IN_TRANSIT, NOW)),
        )
        val trackingEventRepo = FakeTrackingEventRepository(emailEventsByTrackingNumberId = mapOf(1L to NOW - 10 * DAY_MILLIS))
        val quotaRepo = FakeProviderQuotaRepository()
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, trackingEventRepo, quotaRepo, FixedTimeProvider)

        useCase.refresh(USER_ID, emailCoverageThresholdDays = 5)

        assertThat(provider.registerCalls).containsExactly(listOf("RU0174820356Z"))
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isTrue()
        assertThat(quotaRepo.recordedRegistrations).containsExactly("fake")
    }

    @Test
    fun `a never-registered package is not registered once the configured quota is already exhausted, and is retried on the next pass`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "1Z999AA10123456784", NormalizedStatus.INFO_RECEIVED, isRegistered = false, carrier = Carrier.UPS)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "tracker-1"), statusByTrackerId = emptyMap())
        val quotaRepo = FakeProviderQuotaRepository(
            states = mapOf("fake" to ProviderQuotaState(used = 5, limit = 5, renewalPolicy = QuotaRenewalPolicy.MONTHLY, nextRenewalEpochMillis = null)),
        )
        val useCase = RefreshTrackingUseCase(fakeRegistry(provider), packageRepo, FakeTrackingEventRepository(), quotaRepo, FixedTimeProvider)

        useCase.refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isFalse()
    }

    @Test
    fun `without any API key nothing is sent to a provider, the status still follows emails, and the package stays eligible for a key added later`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "1Z999AA10123456784", NormalizedStatus.INFO_RECEIVED, isRegistered = false)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "tracker-1"), statusByTrackerId = emptyMap())
        val events = FakeTrackingEventRepository(
            preseededEvents = mapOf(1L to TrackingEventData(NOW, null, "Ready for pickup", NormalizedStatus.READY_FOR_PICKUP)),
        )
        val noKeys = FakeTrackingProviderRegistry(mapOf("fake" to provider), priority = emptyList())

        RefreshTrackingUseCase(noKeys, packageRepo, events, FakeProviderQuotaRepository(), FixedTimeProvider).refresh(USER_ID)

        assertThat(provider.registerCalls).isEmpty()
        assertThat(packageRepo.packages.single().isRegisteredForTracking).isFalse()
        assertThat(packageRepo.packages.single().normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
    }

    @Test
    fun `a package registered before its provider's key was removed is not polled`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, "1Z999AA10123456784", NormalizedStatus.IN_TRANSIT, isRegistered = true, trackerId = "tracker-1")
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap(), statusByTrackerId = emptyMap())
        val noKeys = FakeTrackingProviderRegistry(mapOf("fake" to provider), priority = emptyList())

        RefreshTrackingUseCase(noKeys, packageRepo, FakeTrackingEventRepository(), FakeProviderQuotaRepository(), FixedTimeProvider).refresh(USER_ID)

        assertThat(provider.fetchStatusCalls).isEmpty()
    }

    private fun basePackage(
        id: Long,
        trackingNumber: String,
        status: NormalizedStatus,
        isRegistered: Boolean,
        trackerId: String? = null,
        providerId: String? = if (trackerId != null) "fake" else null,
        // UPS (not Israel Post/Cainiao) so these generic registration-mechanics tests are unaffected
        // by the email-coverage gate - tests of that gate itself pass carrier explicitly.
        carrier: Carrier = Carrier.UPS,
        storeId: String? = "aliexpress",
    ) = Package(
        id = id,
        userId = USER_ID,
        productName = "Phone Case",
        storeId = storeId,
        orderNumber = null,
        productImageLocalPath = null,
        normalizedStatus = status,
        isArchived = false,
        isStale = false,
        createdAtEpochMillis = NOW,
        lastUpdateAtEpochMillis = NOW,
        lastUpdateDescription = null,
        sourceEmailMessageId = "msg-1",
        isRegisteredForTracking = isRegistered,
        trackingNumbers = listOf(TrackingNumberRecord(1L, trackingNumber, carrier, NOW, trackerId = trackerId, providerId = providerId)),
    )

    private fun fakeRegistry(provider: TrackingProvider): TrackingProviderRegistry =
        FakeTrackingProviderRegistry(mapOf("fake" to provider))

    private fun result(
        status: NormalizedStatus,
        timestamp: Long,
        linked: List<String> = emptyList(),
        carrier: Carrier = Carrier.CAINIAO,
        events: List<TrackingEventData>? = null,
    ) = TrackingStatusResult(
        trackingNumber = "LP00123456789012",
        carrier = carrier,
        normalizedStatus = status,
        events = events ?: listOf(TrackingEventData(timestamp, "Tel Aviv", "In transit", status)),
        linkedTrackingNumbers = linked,
    )

    private object FixedTimeProvider : TimeProvider {
        override fun nowEpochMillis(): Long = NOW
    }

    private class FakeTrackingProvider(
        private val trackerIdByNumber: Map<String, String>,
        private val statusByTrackerId: Map<String, TrackingStatusResult>,
    ) : TrackingProvider {
        override val id: String = "fake"
        val registerCalls = mutableListOf<List<String>>()
        val fetchStatusCalls = mutableListOf<String>()

        override suspend fun register(trackingNumbers: List<String>): List<RegisteredTracker> {
            registerCalls += trackingNumbers
            return trackingNumbers.mapNotNull { number -> trackerIdByNumber[number]?.let { RegisteredTracker(number, it) } }
        }

        override suspend fun fetchStatus(trackerId: String): TrackingStatusResult {
            fetchStatusCalls += trackerId
            return statusByTrackerId.getValue(trackerId)
        }
    }

    private class FakeTrackingProviderRegistry(
        private val providers: Map<String, TrackingProvider>,
        private val priority: List<String> = providers.keys.toList(),
    ) : TrackingProviderRegistry {
        override fun priorityOrder(): List<String> = priority
        override fun isAvailable(providerId: String?): Boolean = priority.isNotEmpty()
        override fun provider(providerId: String?): TrackingProvider = providers[providerId] ?: providers.values.first()
    }

    private class FakeTrackingEventRepository(
        private val emailEventsByTrackingNumberId: Map<Long, Long> = emptyMap(),
        private val smsEventsByTrackingNumberId: Map<Long, Long> = emptyMap(),
        private val preseededEvents: Map<Long, TrackingEventData> = emptyMap(),
    ) : TrackingEventRepository {
        val appendedEvents = mutableListOf<Pair<Long, TrackingEventData>>()

        override fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>> = flowOf(emptyList())
        override suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>) {
            events.forEach { appendedEvents += trackingNumberId to it }
        }

        override suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long? =
            when (source) {
                EventSource.EMAIL -> trackingNumberIds.mapNotNull { emailEventsByTrackingNumberId[it] }.maxOrNull()
                EventSource.SMS -> trackingNumberIds.mapNotNull { smsEventsByTrackingNumberId[it] }.maxOrNull()
                EventSource.PROVIDER -> null
            }

        override suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData? {
            val fromPreseeded = trackingNumberIds.mapNotNull { preseededEvents[it] }
            val fromAppended = appendedEvents.filter { it.first in trackingNumberIds }.map { it.second }
            return (fromPreseeded + fromAppended).maxByOrNull { it.timestampEpochMillis }
        }
    }

    private class FakeProviderQuotaRepository(
        private val states: Map<String, ProviderQuotaState> = emptyMap(),
    ) : ProviderQuotaRepository {
        val recordedRegistrations = mutableListOf<String>()

        override fun observeState(providerId: String): Flow<ProviderQuotaState> = flowOf(states[providerId] ?: default())
        override suspend fun getState(providerId: String, nowEpochMillis: Long): ProviderQuotaState = states[providerId] ?: default()
        override suspend fun setLimit(providerId: String, limit: Int?) = Unit
        override suspend fun setUsed(providerId: String, used: Int) = Unit
        override suspend fun setNextRenewalDate(providerId: String, epochMillis: Long?) = Unit
        override suspend fun recordRegistration(providerId: String, nowEpochMillis: Long) {
            recordedRegistrations += providerId
        }

        private fun default() = ProviderQuotaState(used = 0, limit = null, renewalPolicy = QuotaRenewalPolicy.MONTHLY, nextRenewalEpochMillis = null)
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages)
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(emptyList())
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })
        override suspend fun getAllActive(userId: String): List<Package> = packages.toList()
        override suspend fun getAll(userId: String): List<Package> = packages.toList()
        override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? = null
        override suspend fun findByTrackingNumber(value: String): Package? =
            packages.firstOrNull { pkg -> pkg.trackingNumbers.any { it.value == value } }
        override suspend fun trackingNumberExists(value: String): Boolean =
            packages.any { pkg -> pkg.trackingNumbers.any { it.value == value } }
        override suspend fun findTrackingNumberId(value: String): Long? =
            packages.firstNotNullOfOrNull { pkg -> pkg.trackingNumbers.firstOrNull { it.value == value }?.id }
        override suspend fun getIncomplete(userId: String): List<Package> = emptyList()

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
        ): Long = 0L

        override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers + TrackingNumberRecord(existing.trackingNumbers.size + 1L, value, carrier, addedAtEpochMillis),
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

        override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) {
            val index = packages.indexOfFirst { pkg -> pkg.trackingNumbers.any { it.id == trackingNumberId } }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers.map { if (it.id == trackingNumberId) it.copy(carrier = carrier) else it },
            )
        }

        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit
        override suspend fun clearProductImage(packageId: Long) = Unit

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

        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }
}
