package com.tomer.ontheway.core.data.repository

import androidx.room.withTransaction
import com.tomer.ontheway.core.data.local.AppDatabase
import com.tomer.ontheway.core.data.local.dao.PackageDao
import com.tomer.ontheway.core.data.local.dao.TrackingNumberDao
import com.tomer.ontheway.core.data.local.entity.PackageEntity
import com.tomer.ontheway.core.data.local.entity.TrackingNumberEntity
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomPackageRepository @Inject constructor(
    private val database: AppDatabase,
    private val packageDao: PackageDao,
    private val trackingNumberDao: TrackingNumberDao,
    private val timeProvider: TimeProvider,
) : PackageRepository {

    override fun observeActive(userId: String): Flow<List<Package>> =
        packageDao.observeActive(userId).map { entities -> entities.map { toDomain(it) } }

    override fun observeArchived(userId: String): Flow<List<Package>> =
        packageDao.observeArchived(userId).map { entities -> entities.map { toDomain(it) } }

    override fun observeById(id: Long): Flow<Package?> =
        packageDao.observeById(id).map { it?.let { entity -> toDomain(entity) } }

    override suspend fun getAllActive(userId: String): List<Package> =
        packageDao.getAllActive(userId).map { toDomain(it) }

    override suspend fun getAll(userId: String): List<Package> =
        packageDao.getAll(userId).map { toDomain(it) }

    override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? =
        packageDao.findByOrderNumber(userId, storeId, orderNumber)?.let { toDomain(it) }

    override suspend fun findByTrackingNumber(value: String): Package? =
        packageDao.findByTrackingNumberValue(value)?.let { toDomain(it) }

    override suspend fun trackingNumberExists(value: String): Boolean = trackingNumberDao.exists(value)

    override suspend fun findTrackingNumberId(value: String): Long? = trackingNumberDao.getByValue(value)?.id

    override suspend fun getIncomplete(userId: String): List<Package> =
        packageDao.getIncomplete(userId).map { toDomain(it) }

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
    ): Long = database.withTransaction {
        val packageId = packageDao.insert(
            PackageEntity(
                userId = userId,
                productName = productName,
                storeId = storeId,
                orderNumber = orderNumber,
                productImageLocalPath = productImageLocalPath,
                normalizedStatus = initialNormalizedStatus.name,
                createdAtEpochMillis = createdAtEpochMillis,
                lastUpdateAtEpochMillis = createdAtEpochMillis,
                lastUpdateDescription = null,
                sourceEmailMessageId = sourceEmailMessageId,
                externalTrackingUrl = externalTrackingUrl,
            ),
        )
        trackingNumberDao.insert(
            TrackingNumberEntity(
                userId = userId,
                packageId = packageId,
                value = initialTrackingNumber,
                carrier = initialCarrier.name,
                addedAtEpochMillis = createdAtEpochMillis,
            ),
        )
        packageId
    }

    override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) {
        trackingNumberDao.insert(
            TrackingNumberEntity(
                userId = userId,
                packageId = packageId,
                value = value,
                carrier = carrier.name,
                addedAtEpochMillis = addedAtEpochMillis,
            ),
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
        val existing = packageDao.getById(packageId) ?: return
        packageDao.update(
            existing.copy(
                productName = productName ?: existing.productName,
                storeId = storeId ?: existing.storeId,
                orderNumber = orderNumber ?: existing.orderNumber,
                productImageLocalPath = productImageLocalPath ?: existing.productImageLocalPath,
                externalTrackingUrl = externalTrackingUrl ?: existing.externalTrackingUrl,
            ),
        )
    }

    override suspend fun clearProductImage(packageId: Long) {
        val existing = packageDao.getById(packageId) ?: return
        packageDao.update(existing.copy(productImageLocalPath = null))
    }

    override suspend fun updateProductNameManually(packageId: Long, productName: String) =
        packageDao.updateProductName(packageId, productName)

    override suspend fun setTrackerId(trackingNumberId: Long, providerId: String, trackerId: String) =
        trackingNumberDao.setTrackerId(trackingNumberId, providerId, trackerId)

    override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) =
        trackingNumberDao.updateCarrier(trackingNumberId, carrier.name)

    override suspend fun markRegisteredForTracking(packageId: Long) = packageDao.markRegisteredForTracking(packageId)

    override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) =
        packageDao.applyStatusUpdate(packageId, normalizedStatus.name, lastUpdateDescription, lastUpdateAtEpochMillis)

    override suspend fun markStale(packageId: Long) = packageDao.markStale(packageId)

    override suspend fun resumeTracking(packageId: Long) = packageDao.resumeTracking(packageId)

    override suspend fun archive(packageId: Long) = packageDao.archive(packageId, timeProvider.nowEpochMillis())

    override suspend fun unarchive(packageId: Long) = packageDao.unarchive(packageId)

    override suspend fun delete(packageId: Long) = packageDao.deleteById(packageId)

    private suspend fun toDomain(entity: PackageEntity): Package {
        val trackingNumbers = trackingNumberDao.getForPackage(entity.id).map {
            TrackingNumberRecord(
                id = it.id,
                value = it.value,
                carrier = runCatching { Carrier.valueOf(it.carrier) }.getOrDefault(Carrier.UNKNOWN),
                addedAtEpochMillis = it.addedAtEpochMillis,
                trackerId = it.trackerId,
                providerId = it.trackingProviderId,
            )
        }
        return Package(
            id = entity.id,
            userId = entity.userId,
            productName = entity.productName,
            storeId = entity.storeId,
            orderNumber = entity.orderNumber,
            productImageLocalPath = entity.productImageLocalPath,
            normalizedStatus = runCatching { NormalizedStatus.valueOf(entity.normalizedStatus) }.getOrDefault(NormalizedStatus.INFO_RECEIVED),
            isArchived = entity.isArchived,
            isStale = entity.isStale,
            createdAtEpochMillis = entity.createdAtEpochMillis,
            lastUpdateAtEpochMillis = entity.lastUpdateAtEpochMillis,
            lastUpdateDescription = entity.lastUpdateDescription,
            sourceEmailMessageId = entity.sourceEmailMessageId,
            isRegisteredForTracking = entity.isRegisteredForTracking,
            trackingNumbers = trackingNumbers,
            externalTrackingUrl = entity.externalTrackingUrl,
        )
    }
}
