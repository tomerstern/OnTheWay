package com.tomer.ontheway.domain.extraction

import com.tomer.ontheway.domain.detection.HtmlUtils
import com.tomer.ontheway.domain.model.EmailMessage

/** Fallback used for senders with no dedicated parser (SPEC.md section 5.4). */
object GenericProductDetailsExtractor : ProductDetailsExtractor {
    private val productLabelRegex = Regex(
        "(?:product|item|מוצר)\\s*[:\\-]\\s*([^.\\n]{2,80})",
        RegexOption.IGNORE_CASE,
    )
    // WooCommerce's order table, which many small stores send as is: headings, then the first item and its quantity and price.
    private val orderTableRegex = Regex(
        "(?:product\\s+quantity\\s+price|מוצר\\s+כמות\\s+מחיר)\\s+(.{2,120}?)\\s+\\d+\\s+(?:₪|[$€£]|ILS|\\d)",
        RegexOption.IGNORE_CASE,
    )
    private val orderNumberRegex = Regex(
        "(?:order\\s*(?:number|id|#)|מספר\\s*הזמנה)\\s*[:\\-#]?\\s*([A-Za-z0-9\\-]{4,30})",
        RegexOption.IGNORE_CASE,
    )

    override fun extract(email: EmailMessage): ProductDetails {
        val strippedHtml = HtmlUtils.stripTags(email.bodyHtml)
        val productName = ExtractorTextUtils.firstMatch(orderTableRegex, email.bodyPlainText, strippedHtml)
            ?: ExtractorTextUtils.firstMatch(productLabelRegex, email.bodyPlainText, strippedHtml)
        val orderNumber = ExtractorTextUtils.firstMatch(orderNumberRegex, email.bodyPlainText, strippedHtml)
        val imageUrl = ProductImageUrlExtractor.extractBestImageUrl(email.bodyHtml)
        return ProductDetails(productName = productName, orderNumber = orderNumber, imageUrl = imageUrl)
    }
}
