package com.tomer.ontheway.domain.repository

/**
 * Downloads a product image and caches it locally so it survives after the source email's CDN
 * link goes stale (SPEC.md section 5.4). Implemented by :core:data with OkHttp + local storage.
 */
interface ImageCacheRepository {
    /**
     * Returns the local file path, or null if the download failed *or* the downloaded image's
     * real decoded pixel dimensions don't look like a product photo (see
     * [com.tomer.ontheway.domain.extraction.ProductImageShape]) - a store's own brand logo must
     * never be accepted here even if whatever picked [imageUrl] was fooled by it.
     */
    suspend fun downloadAndCache(imageUrl: String): String?

    /**
     * Re-checks an already-cached local image's real decoded pixel dimensions against
     * [com.tomer.ontheway.domain.extraction.ProductImageShape] - used by
     * [com.tomer.ontheway.domain.usecase.PruneInvalidProductImagesUseCase] to retroactively catch
     * an image that was cached before [downloadAndCache] started rejecting bad shapes on download.
     * Returns false (never true) if the file can't be read/decoded at all.
     */
    suspend fun isValidProductImage(localPath: String): Boolean
}
