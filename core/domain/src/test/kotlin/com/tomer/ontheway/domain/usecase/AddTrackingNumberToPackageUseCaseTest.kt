package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.ProviderQuotaState
import com.tomer.ontheway.domain.model.QuotaRenewalPolicy
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.resolver.DefaultCarrierResolver
import com.tomer.ontheway.domain.tracking.RegisteredTracker
import com.tomer.ontheway.domain.tracking.TrackingProvider
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"
private const val NOW = 1_700_000_000_000L

class AddTrackingNumberToPackageUseCaseTest {

    @Test
    fun `adds a tracking number to a package that hasn't had its first registration pass yet, without registering it`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = false)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap())
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.add(USER_ID, packageRepo.packages.single(), "1z999aa10123456784")

        assertThat(result).isEqualTo(AddTrackingNumberResult.Added)
        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value }).containsExactly("LP00123456789012", "1Z999AA10123456784")
        assertThat(provider.registerCalls).isEmpty()
    }

    @Test
    fun `adds and immediately registers a tracking number on a package already past its own registration pass`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = true)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "tracker-2"))
        val quotaRepo = FakeProviderQuotaRepository()
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), quotaRepo, FixedTimeProvider)

        val result = useCase.add(USER_ID, packageRepo.packages.single(), "1Z999AA10123456784")

        assertThat(result).isEqualTo(AddTrackingNumberResult.Added)
        assertThat(provider.registerCalls).containsExactly(listOf("1Z999AA10123456784"))
        val added = packageRepo.packages.single().trackingNumbers.single { it.value == "1Z999AA10123456784" }
        assertThat(added.trackerId).isEqualTo("tracker-2")
        assertThat(added.providerId).isEqualTo("fake")
        assertThat(quotaRepo.recordedRegistrations).containsExactly("fake")
    }

    @Test
    fun `never re-registers the package's existing tracking numbers when adding a new one`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = true)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "tracker-2"))
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.add(USER_ID, packageRepo.packages.single(), "1Z999AA10123456784")

        assertThat(provider.registerCalls).containsExactly(listOf("1Z999AA10123456784"))
        assertThat(provider.registerCalls.flatten()).doesNotContain("LP00123456789012")
    }

    @Test
    fun `does not register a new number on an already-registered package once it's DELIVERED`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = true, status = NormalizedStatus.DELIVERED)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = mapOf("1Z999AA10123456784" to "tracker-2"))
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.add(USER_ID, packageRepo.packages.single(), "1Z999AA10123456784")

        assertThat(result).isEqualTo(AddTrackingNumberResult.Added)
        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value }).contains("1Z999AA10123456784")
        assertThat(provider.registerCalls).isEmpty()
    }

    @Test
    fun `an obviously hand-typed test tracking number is never registered even on an already-registered package`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = true)
        }
        val provider = FakeTrackingProvider(trackerIdByNumber = emptyMap())
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), FakeProviderQuotaRepository(), FixedTimeProvider)

        useCase.add(USER_ID, packageRepo.packages.single(), "RS0000000001Z")

        assertThat(provider.registerCalls).isEmpty()
    }

    @Test
    fun `rejects a blank tracking number`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = false)
        }
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(FakeTrackingProvider(emptyMap())), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.add(USER_ID, packageRepo.packages.single(), "   ")

        assertThat(result).isEqualTo(AddTrackingNumberResult.InvalidInput)
        assertThat(packageRepo.packages.single().trackingNumbers).hasSize(1)
    }

    @Test
    fun `rejects a tracking number that already exists`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = false)
        }
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(FakeTrackingProvider(emptyMap())), FakeProviderQuotaRepository(), FixedTimeProvider)

        val result = useCase.add(USER_ID, packageRepo.packages.single(), "LP00123456789012")

        assertThat(result).isEqualTo(AddTrackingNumberResult.AlreadyExists)
        assertThat(packageRepo.packages.single().trackingNumbers).hasSize(1)
    }

    @Test
    fun `a failed registration keeps the number on the package`() = runTest {
        val packageRepo = FakePackageRepository().apply { packages += basePackage(1L, isRegistered = true) }
        val offline = object : TrackingProvider {
            override val id = "fake"
            override suspend fun register(trackingNumbers: List<String>) = throw java.io.IOException("offline")
            override suspend fun fetchStatus(trackerId: String) = throw UnsupportedOperationException()
        }
        val useCase = AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(offline), FakeProviderQuotaRepository(), FixedTimeProvider)

        assertThat(useCase.add(USER_ID, packageRepo.packages.single(), "RS1740283956Y")).isEqualTo(AddTrackingNumberResult.Added)
        assertThat(packageRepo.packages.single().trackingNumbers).hasSize(2)
    }

    private val approvedIds = mutableListOf<Long>()

    private fun linkUseCase(packageRepo: PackageRepository, provider: TrackingProvider) = LinkSuggestionToPackageUseCase(
        AddTrackingNumberToPackageUseCase(packageRepo, DefaultCarrierResolver(), fakeRegistry(provider), FakeProviderQuotaRepository(), FixedTimeProvider),
        packageRepo,
        object : SuggestionRepository {
            override fun observePending(userId: String): Flow<List<Suggestion>> = flowOf(emptyList())
            override suspend fun getPending(userId: String): List<Suggestion> = emptyList()
            override suspend fun isRejected(userId: String, value: String) = false
            override suspend fun existsPendingOrApproved(userId: String, value: String) = false
            override suspend fun getById(suggestionId: Long): Suggestion? = null
            override suspend fun create(userId: String, value: String, carrier: Carrier, storeId: String?, sourceEmailMessageId: String, snippet: String, createdAtEpochMillis: Long) = 0L
            override suspend fun markApproved(suggestionId: Long) { approvedIds += suggestionId }
            override suspend fun markRejected(suggestionId: Long) = Unit
            override suspend fun updateStoreId(suggestionId: Long, storeId: String) = Unit
        },
    )

    @Test
    fun `linking an order suggestion adds it to the chosen package, fills its order number and registers nothing`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += basePackage(1L, isRegistered = true)
            packages += basePackage(2L, isRegistered = true).copy(trackingNumbers = emptyList())
        }
        val provider = FakeTrackingProvider(emptyMap())

        linkUseCase(packageRepo, provider).link(
            USER_ID, Suggestion(7L, "ORDER:SMALLSHOP.EXAMPLE:21874", Carrier.STORE_ORDER, null, "msg-2", "Small Shop\nOrder", NOW), packageRepo.packages[1],
        )

        assertThat(packageRepo.packages).hasSize(2)
        assertThat(packageRepo.packages[0].trackingNumbers).hasSize(1)
        assertThat(packageRepo.packages[1].trackingNumbers.single().carrier).isEqualTo(Carrier.STORE_ORDER)
        assertThat(packageRepo.packages[1].orderNumber).isEqualTo("21874")
        assertThat(packageRepo.packages[1].storeId).isEqualTo("aliexpress")
        assertThat(provider.registerCalls).isEmpty()
        assertThat(approvedIds).containsExactly(7L)
    }

    @Test
    fun `linking keeps the carrier known from the sender and the package's own order number`() = runTest {
        val packageRepo = FakePackageRepository().apply { packages += basePackage(1L, isRegistered = true).copy(orderNumber = "555") }
        val provider = FakeTrackingProvider(emptyMap())

        linkUseCase(packageRepo, provider).link(USER_ID, Suggestion(8L, "104739285162", Carrier.FEDEX, "bar_ltd", "msg-3", "", NOW), packageRepo.packages.single())

        val pkg = packageRepo.packages.single()
        assertThat(pkg.trackingNumbers.last().carrier).isEqualTo(Carrier.BAR_LTD)
        assertThat(pkg.orderNumber).isEqualTo("555")
        assertThat(provider.registerCalls).isEmpty()
        assertThat(approvedIds).containsExactly(8L)
    }

    private fun basePackage(id: Long, isRegistered: Boolean, status: NormalizedStatus = NormalizedStatus.IN_TRANSIT) = Package(
        id = id,
        userId = USER_ID,
        productName = "Phone Case",
        storeId = "aliexpress",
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
        trackingNumbers = listOf(TrackingNumberRecord(1L, "LP00123456789012", Carrier.ISRAEL_POST, NOW, trackerId = if (isRegistered) "tracker-1" else null, providerId = if (isRegistered) "fake" else null)),
    )

    private fun fakeRegistry(provider: TrackingProvider): TrackingProviderRegistry = FakeTrackingProviderRegistry(mapOf("fake" to provider))

    private object FixedTimeProvider : TimeProvider {
        override fun nowEpochMillis(): Long = NOW
    }

    private class FakeTrackingProvider(private val trackerIdByNumber: Map<String, String>) : TrackingProvider {
        override val id: String = "fake"
        val registerCalls = mutableListOf<List<String>>()

        override suspend fun register(trackingNumbers: List<String>): List<RegisteredTracker> {
            registerCalls += trackingNumbers
            return trackingNumbers.mapNotNull { number -> trackerIdByNumber[number]?.let { RegisteredTracker(number, it) } }
        }

        override suspend fun fetchStatus(trackerId: String) = throw UnsupportedOperationException("not used by this use case")
    }

    private class FakeTrackingProviderRegistry(
        private val providers: Map<String, TrackingProvider>,
        private val priority: List<String> = providers.keys.toList(),
    ) : TrackingProviderRegistry {
        override fun priorityOrder(): List<String> = priority
        override fun isAvailable(providerId: String?): Boolean = priority.isNotEmpty()
        override fun provider(providerId: String?): TrackingProvider = providers[providerId] ?: providers.values.first()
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
            val nextTrackingId = (existing.trackingNumbers.maxOfOrNull { it.id } ?: 0L) + 1L
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers + TrackingNumberRecord(nextTrackingId, value, carrier, addedAtEpochMillis),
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

        override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) = Unit
        override suspend fun updateDetails(
            packageId: Long,
            productName: String?,
            storeId: String?,
            orderNumber: String?,
            productImageLocalPath: String?,
            externalTrackingUrl: String?,
        ) {
            packages.replaceAll { if (it.id == packageId) it.copy(storeId = storeId ?: it.storeId, orderNumber = orderNumber ?: it.orderNumber) else it }
        }

        override suspend fun clearProductImage(packageId: Long) = Unit
        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit
        override suspend fun markRegisteredForTracking(packageId: Long) = Unit
        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) = Unit
        override suspend fun markStale(packageId: Long) = Unit
        override suspend fun resumeTracking(packageId: Long) = Unit
        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }
}
