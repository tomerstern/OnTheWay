package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"
private const val NOW = 1_700_000_000_000L
private val ONE_YEAR_MILLIS = RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS

class DeleteOldPackagesUseCaseTest {

    @Test
    fun `deletes a package whose last update is over a year old`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += testPackage(1L, lastUpdateAtEpochMillis = NOW - ONE_YEAR_MILLIS - 1)
        }
        val useCase = DeleteOldPackagesUseCase(packageRepo, FixedTimeProvider)

        val deletedCount = useCase.deleteOlderThanOneYear(USER_ID)

        assertThat(deletedCount).isEqualTo(1)
        assertThat(packageRepo.packages).isEmpty()
    }

    @Test
    fun `keeps a package whose last update is within the last year`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += testPackage(1L, lastUpdateAtEpochMillis = NOW - ONE_YEAR_MILLIS + 1)
        }
        val useCase = DeleteOldPackagesUseCase(packageRepo, FixedTimeProvider)

        val deletedCount = useCase.deleteOlderThanOneYear(USER_ID)

        assertThat(deletedCount).isEqualTo(0)
        assertThat(packageRepo.packages).hasSize(1)
    }

    @Test
    fun `deletes an old archived package too, not just active ones`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            packages += testPackage(1L, lastUpdateAtEpochMillis = NOW - ONE_YEAR_MILLIS - 1, isArchived = true)
        }
        val useCase = DeleteOldPackagesUseCase(packageRepo, FixedTimeProvider)

        val deletedCount = useCase.deleteOlderThanOneYear(USER_ID)

        assertThat(deletedCount).isEqualTo(1)
        assertThat(packageRepo.packages).isEmpty()
    }

    private fun testPackage(id: Long, lastUpdateAtEpochMillis: Long, isArchived: Boolean = false) = Package(
        id = id,
        userId = USER_ID,
        productName = "Old Phone Case",
        storeId = "aliexpress",
        orderNumber = null,
        productImageLocalPath = null,
        normalizedStatus = NormalizedStatus.DELIVERED,
        isArchived = isArchived,
        isStale = false,
        createdAtEpochMillis = lastUpdateAtEpochMillis,
        lastUpdateAtEpochMillis = lastUpdateAtEpochMillis,
        lastUpdateDescription = null,
        sourceEmailMessageId = "msg-1",
        trackingNumbers = listOf(TrackingNumberRecord(1L, "LP00123456789012", Carrier.ISRAEL_POST, lastUpdateAtEpochMillis)),
    )

    private object FixedTimeProvider : TimeProvider {
        override fun nowEpochMillis(): Long = NOW
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages.filter { !it.isArchived })
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(packages.filter { it.isArchived })
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })
        override suspend fun getAllActive(userId: String): List<Package> = packages.filter { !it.isArchived }
        override suspend fun getAll(userId: String): List<Package> = packages.toList()
        override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? = null
        override suspend fun findByTrackingNumber(value: String): Package? = null
        override suspend fun trackingNumberExists(value: String): Boolean = false
        override suspend fun findTrackingNumberId(value: String): Long? = null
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
        ) = Unit

        override suspend fun clearProductImage(packageId: Long) = Unit
        override suspend fun updateProductNameManually(packageId: Long, productName: String) = Unit
        override suspend fun markRegisteredForTracking(packageId: Long) = Unit
        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) = Unit
        override suspend fun markStale(packageId: Long) = Unit
        override suspend fun resumeTracking(packageId: Long) = Unit
        override suspend fun archive(packageId: Long) = Unit
        override suspend fun unarchive(packageId: Long) = Unit
        override suspend fun delete(packageId: Long) {
            packages.removeAll { it.id == packageId }
        }
    }
}
