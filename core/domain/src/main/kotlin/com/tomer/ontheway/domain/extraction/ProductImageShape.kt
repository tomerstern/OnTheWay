package com.tomer.ontheway.domain.extraction

/**
 * Shared "does this look like a product photo, not a banner/logo" check, by pixel dimensions
 * alone. Used two places: [ProductImageUrlExtractor] applies it to whatever width/height an
 * email's HTML happens to advertise (attrs, inline style, or a "/WxHx.ext" URL segment) *before*
 * a candidate is ever downloaded; [com.tomer.ontheway.core.data.repository.OkHttpImageCacheRepository]
 * applies it again to the *real, decoded* pixel dimensions of whatever was actually downloaded.
 *
 * The second check is the one that actually matters for correctness: HTML-advertised dimensions
 * are sometimes missing or unreliable (a template can omit width/height on the real product photo
 * while a store's own brand logo - the one shape this exists to reject - keeps its dimensions
 * recoverable from its CDN filename, e.g. ".../360x86.png"), so a wrong pick can still slip past
 * the HTML-level check. Validating the real decoded bytes is what makes "never store a store logo
 * as a product image" an actual guarantee rather than a best-effort heuristic.
 */
object ProductImageShape {
    const val MIN_PRODUCT_DIMENSION_PX = 60
    private const val MIN_ASPECT_RATIO = 0.5
    private const val MAX_ASPECT_RATIO = 2.0

    fun looksLikeProductPhoto(width: Int, height: Int): Boolean {
        if (width < MIN_PRODUCT_DIMENSION_PX || height < MIN_PRODUCT_DIMENSION_PX) return false
        val ratio = width.toDouble() / height.toDouble()
        return ratio in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO
    }
}
