package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class PruneInvalidProductImagesUseCaseTest {

    @Test
    fun `clears an already-cached image that re-validation now rejects, e-g a store logo`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            add(id = 1, productImageLocalPath = "file:/cache/logo.png")
        }
        val imageCacheRepo = FakeImageCacheRepository(invalidPaths = setOf("file:/cache/logo.png"))
        val useCase = PruneInvalidProductImagesUseCase(packageRepo, imageCacheRepo)

        useCase.prune(USER_ID)

        assertThat(packageRepo.packages.single { it.id == 1L }.productImageLocalPath).isNull()
    }

    @Test
    fun `leaves a genuinely valid cached image alone`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            add(id = 1, productImageLocalPath = "file:/cache/real-photo.jpg")
        }
        val imageCacheRepo = FakeImageCacheRepository(invalidPaths = emptySet())
        val useCase = PruneInvalidProductImagesUseCase(packageRepo, imageCacheRepo)

        useCase.prune(USER_ID)

        assertThat(packageRepo.packages.single { it.id == 1L }.productImageLocalPath).isEqualTo("file:/cache/real-photo.jpg")
    }

    @Test
    fun `skips a package with no image at all without touching the image cache`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            add(id = 1, productImageLocalPath = null)
        }
        val imageCacheRepo = FakeImageCacheRepository(invalidPaths = emptySet())
        val useCase = PruneInvalidProductImagesUseCase(packageRepo, imageCacheRepo)

        useCase.prune(USER_ID)

        assertThat(imageCacheRepo.checkedPaths).isEmpty()
    }

    private class FakeImageCacheRepository(private val invalidPaths: Set<String>) : ImageCacheRepository {
        val checkedPaths = mutableListOf<String>()
        override suspend fun downloadAndCache(imageUrl: String): String? = null
        override suspend fun isValidProductImage(localPath: String): Boolean {
            checkedPaths += localPath
            return localPath !in invalidPaths
        }
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()

        fun add(id: Long, productImageLocalPath: String?) {
            packages += Package(
                id = id,
                userId = USER_ID,
                productName = "Some Product",
                storeId = "aliexpress",
                orderNumber = null,
                productImageLocalPath = productImageLocalPath,
                normalizedStatus = NormalizedStatus.INFO_RECEIVED,
                isArchived = false,
                isStale = false,
                createdAtEpochMillis = 0L,
                lastUpdateAtEpochMillis = 0L,
                lastUpdateDescription = null,
                sourceEmailMessageId = null,
                trackingNumbers = listOf(TrackingNumberRecord(id, "RS1234567890Z", Carrier.UNKNOWN, 0L)),
            )
        }

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages)
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(emptyList())
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })
        override suspend fun getAllActive(userId: String): List<Package> = packages.filter { !it.isArchived }
        override suspend fun getAll(userId: String): List<Package> = packages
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
        override suspend fun updateDetails(packageId: Long, productName: String?, storeId: String?, orderNumber: String?, productImageLocalPath: String?, externalTrackingUrl: String?) = Unit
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
}
