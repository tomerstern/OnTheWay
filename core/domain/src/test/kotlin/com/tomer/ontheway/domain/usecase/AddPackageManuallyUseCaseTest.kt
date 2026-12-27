package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.resolver.DefaultCarrierResolver
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class AddPackageManuallyUseCaseTest {

    @Test
    fun `adds a package with the normalized tracking number and resolved carrier`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = AddPackageManuallyUseCase(packageRepo, DefaultCarrierResolver(), FixedTimeProvider)

        val result = useCase.add(USER_ID, "  1z999aa10123456784  ", "My Order", "amazon")

        assertThat(result).isEqualTo(AddPackageResult.Added)
        val created = packageRepo.packages.single()
        assertThat(created.trackingNumbers.single().value).isEqualTo("1Z999AA10123456784")
        assertThat(created.trackingNumbers.single().carrier).isEqualTo(Carrier.UPS)
        assertThat(created.productName).isEqualTo("My Order")
    }

    @Test
    fun `rejects a blank tracking number`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = AddPackageManuallyUseCase(packageRepo, DefaultCarrierResolver(), FixedTimeProvider)

        val result = useCase.add(USER_ID, "   ", null, null)

        assertThat(result).isEqualTo(AddPackageResult.InvalidInput)
        assertThat(packageRepo.packages).isEmpty()
    }

    @Test
    fun `rejects a tracking number that already exists`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, null, null, null, null, null, 0L, "1Z999AA10123456784", Carrier.UPS, NormalizedStatus.INFO_RECEIVED)
        }
        val useCase = AddPackageManuallyUseCase(packageRepo, DefaultCarrierResolver(), FixedTimeProvider)

        val result = useCase.add(USER_ID, "1Z999AA10123456784", null, null)

        assertThat(result).isEqualTo(AddPackageResult.AlreadyExists)
        assertThat(packageRepo.packages).hasSize(1)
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
        override suspend fun findByTrackingNumber(value: String): Package? = null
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
}
