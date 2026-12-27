package com.tomer.ontheway.domain.extraction

/** Extensible list of store CDN domains whose images are worth keeping (SPEC.md section 5.4). */
object KnownImageCdns {
    val domains: List<String> = listOf(
        "alicdn.com",
        // AliExpress's current transactional-email template serves product thumbnails from here
        // (e.g. "https://ae-pic-a1.aliexpress-media.com/kf/<id>.jpg") - verified against a real
        // "package delivered" notification, not assumed; alicdn.com alone missed every real image.
        "aliexpress-media.com",
        "m.media-amazon.com",
        "images-na.ssl-images-amazon.com",
        "img.kwcdn.com",
        "img.ltwebstatic.com",
        "img.ichibay.com",
        "ssl-images-amazon.com",
    )
}

/**
 * Picks the most likely product image out of an email's `<img>` tags: one whose `src` points at a
 * known store CDN (SPEC.md section 5.4), preferring one whose dimensions look like an actual
 * product photo. Deliberately not a full HTML parser - see
 * [com.tomer.ontheway.domain.detection.HtmlUtils] for why :core:domain avoids one.
 *
 * A real AliExpress transactional template (verified, not assumed) serves its brand logo from the
 * *same* CDN, appearing *before* the actual product photo in document order - picking the first
 * CDN match alone, or trying to spot a "productImage"-labeled wrapper nearby in the raw markup,
 * both land on the logo there (class names like that one turned out to be reused inconsistently
 * across the template, not reliably marking the real photo). The logo is a thin wide strip
 * (e.g. 360x86) or a tiny icon; the product photo is close to square and substantially bigger
 * (e.g. 136x136) - that's a far more reliable signal than anything in the surrounding markup text.
 */
object ProductImageUrlExtractor {
    private val imgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val srcRegex = Regex("""src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val widthAttrRegex = Regex("""\bwidth\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val heightAttrRegex = Regex("""\bheight\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val styleWidthRegex = Regex("""width\s*:\s*(\d+)px""", RegexOption.IGNORE_CASE)
    private val styleHeightRegex = Regex("""height\s*:\s*(\d+)px""", RegexOption.IGNORE_CASE)
    private val urlDimensionRegex = Regex("""/(\d+)x(\d+)\.\w+""")

    fun extractBestImageUrl(bodyHtml: String): String? {
        if (bodyHtml.isBlank()) return null

        val candidates = imgTagRegex.findAll(bodyHtml).mapNotNull { tagMatch ->
            val tag = tagMatch.value
            val src = srcRegex.find(tag)?.groupValues?.get(1) ?: return@mapNotNull null
            if (KnownImageCdns.domains.none { src.contains(it, ignoreCase = true) }) return@mapNotNull null
            val urlDimensions = urlDimensionRegex.find(src)
            val width = widthAttrRegex.find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: styleWidthRegex.find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: urlDimensions?.groupValues?.get(1)?.toIntOrNull()
            val height = heightAttrRegex.find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: styleHeightRegex.find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: urlDimensions?.groupValues?.get(2)?.toIntOrNull()
            Candidate(src, width, height)
        }.toList()
        if (candidates.isEmpty()) return null

        val plausibleProduct = candidates.filter { c ->
            val width = c.width
            val height = c.height
            // No size info at all - don't exclude it, just can't judge it; still eligible below.
            // This is only a best-effort pre-filter: OkHttpImageCacheRepository re-validates the
            // real downloaded pixel dimensions before ever accepting a candidate as a product photo,
            // so a wrong pick that slips past this HTML-level guess still can't get stored.
            width == null || height == null || ProductImageShape.looksLikeProductPhoto(width, height)
        }
        val pool = plausibleProduct.ifEmpty { candidates }
        return pool.maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }?.url
    }

    private data class Candidate(val url: String, val width: Int?, val height: Int?)
}
