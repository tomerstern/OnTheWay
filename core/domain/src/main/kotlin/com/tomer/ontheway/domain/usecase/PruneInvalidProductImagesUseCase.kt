package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository

/**
 * Retroactively clears an already-cached product image that turns out, on re-validation, to not
 * actually be a product photo (e.g. a store's brand logo). [OkHttpImageCacheRepository]'s
 * [ImageCacheRepository.downloadAndCache] now rejects such shapes for every *new* download, but
 * that alone doesn't fix a package whose image was cached before that check existed - clearing it
 * here makes the package eligible for [EnrichPackageDetailsUseCase] to find a real photo instead,
 * on the next scan. Run after every scan, same best-effort/non-fatal pattern as
 * [EnrichPackageDetailsUseCase]/[PruneStaleSuggestionsUseCase].
 */
class PruneInvalidProductImagesUseCase(
    private val packageRepository: PackageRepository,
    private val imageCacheRepository: ImageCacheRepository,
) {
    suspend fun prune(userId: String) {
        for (pkg in packageRepository.getAllActive(userId)) {
            val path = pkg.productImageLocalPath ?: continue
            if (!imageCacheRepository.isValidProductImage(path)) {
                packageRepository.clearProductImage(pkg.id)
            }
        }
    }
}
