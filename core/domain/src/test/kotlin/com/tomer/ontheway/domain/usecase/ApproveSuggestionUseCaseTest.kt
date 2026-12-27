package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class ApproveSuggestionUseCaseTest {

    @Test
    fun `approving a suggestion creates a package and marks it approved`() = runTest {
        val packageRepo = FakePackageRepository()
        val suggestionRepo = FakeSuggestionRepository()
        val useCase = ApproveSuggestionUseCase(packageRepo, suggestionRepo, FixedTimeProvider)
        val suggestion = Suggestion(1L, "123456789012", Carrier.FEDEX, null, "msg-1", "snippet", 0L)

        useCase.approve(USER_ID, suggestion)

        assertThat(packageRepo.packages.single().trackingNumbers.single().value).isEqualTo("123456789012")
        assertThat(suggestionRepo.approvedIds).containsExactly(1L)
    }

    @Test
    fun `approving a suggestion whose tracking number already has a package only marks it approved`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Existing", "fedex", null, null, "msg-0", 0L, "123456789012", Carrier.FEDEX, NormalizedStatus.INFO_RECEIVED)
        }
        val suggestionRepo = FakeSuggestionRepository()
        val useCase = ApproveSuggestionUseCase(packageRepo, suggestionRepo, FixedTimeProvider)
        val suggestion = Suggestion(1L, "123456789012", Carrier.FEDEX, null, "msg-1", "snippet", 0L)

        useCase.approve(USER_ID, suggestion)

        assertThat(packageRepo.packages).hasSize(1)
        assertThat(suggestionRepo.approvedIds).containsExactly(1L)
    }

    @Test
    fun `approving an unrecognized store's order opens a package with its order number and no real tracking number`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = ApproveSuggestionUseCase(packageRepo, FakeSuggestionRepository(), FixedTimeProvider)
        val suggestion = Suggestion(1L, "ORDER:SMALLSHOP.EXAMPLE:21874", Carrier.STORE_ORDER, null, "msg-1", "Small Shop\nOrder confirmation", 0L)

        useCase.approve(USER_ID, suggestion)

        val pkg = packageRepo.packages.single()
        assertThat(pkg.orderNumber).isEqualTo("21874")
        assertThat(pkg.trackingNumbers.single().carrier).isEqualTo(Carrier.STORE_ORDER)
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
        override suspend fun getAllActive(userId: String): List<Package> = packages
        override suspend fun getAll(userId: String): List<Package> = packages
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
        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit
        override suspend fun clearProductImage(packageId: Long) = Unit
        override suspend fun markRegisteredForTracking(packageId: Long) = Unit
        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) = Unit
        override suspend fun markStale(packageId: Long) = Unit
        override suspend fun resumeTracking(packageId: Long) = Unit
        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) = Unit
    }

    private class FakeSuggestionRepository : SuggestionRepository {
        val approvedIds = mutableListOf<Long>()
        val rejectedIds = mutableListOf<Long>()

        override fun observePending(userId: String): Flow<List<Suggestion>> = flowOf(emptyList())
        override suspend fun getPending(userId: String): List<Suggestion> = emptyList()
        override suspend fun isRejected(userId: String, value: String): Boolean = false
        override suspend fun existsPendingOrApproved(userId: String, value: String): Boolean = false
        override suspend fun getById(suggestionId: Long): Suggestion? = null
        override suspend fun create(userId: String, value: String, carrier: Carrier, storeId: String?, sourceEmailMessageId: String, snippet: String, createdAtEpochMillis: Long): Long = 0L
        override suspend fun markApproved(suggestionId: Long) {
            approvedIds += suggestionId
        }
        override suspend fun markRejected(suggestionId: Long) {
            rejectedIds += suggestionId
        }
        override suspend fun updateStoreId(suggestionId: Long, storeId: String) = Unit
    }
}
