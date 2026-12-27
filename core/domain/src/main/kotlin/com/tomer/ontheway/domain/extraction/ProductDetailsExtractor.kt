package com.tomer.ontheway.domain.extraction

import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.StoreDefinition

/** A dedicated parser for one store, or the generic fallback (SPEC.md section 5.4). */
interface ProductDetailsExtractor {
    fun extract(email: EmailMessage): ProductDetails
}

/** Shared text helpers for extractors working on tag-stripped/plain email bodies. */
internal object ExtractorTextUtils {
    private val whitespaceRegex = Regex("\\s+")

    fun collapseWhitespace(text: String): String = text.replace(whitespaceRegex, " ").trim()

    /** First regex group match across [texts], in order, or null. */
    fun firstMatch(regex: Regex, vararg texts: String): String? {
        for (text in texts) {
            val match = regex.find(collapseWhitespace(text))
            if (match != null) return match.groupValues[1].trim()
        }
        return null
    }
}

/**
 * Picks a store-specific extractor by [StoreDefinition.id], or [GenericProductDetailsExtractor]
 * when the sender isn't a known store or has no dedicated parser yet. Add an entry here when a
 * new store needs its own parser - the generic fallback otherwise keeps working for it.
 */
object ProductDetailsExtractors {
    private val byStoreId: Map<String, ProductDetailsExtractor> = mapOf(
        "aliexpress" to AliExpressProductDetailsExtractor,
        "amazon" to AmazonProductDetailsExtractor,
    )

    fun forStore(store: StoreDefinition?): ProductDetailsExtractor =
        byStoreId[store?.id] ?: GenericProductDetailsExtractor
}
