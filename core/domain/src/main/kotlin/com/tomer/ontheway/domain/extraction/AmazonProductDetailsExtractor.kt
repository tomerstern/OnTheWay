package com.tomer.ontheway.domain.extraction

import com.tomer.ontheway.domain.model.EmailMessage

/**
 * Amazon "shipped" emails usually don't name the product in the body at all - only an internal
 * order/shipment id and a link to Amazon's own tracker - but the subject line reliably follows
 * "Shipped N item(s): <description>" (or just "Your order has shipped: <description>").
 */
object AmazonProductDetailsExtractor : ProductDetailsExtractor {
    private val subjectRegex = Regex(
        "^(?:(?:shipped|ordered)\\s*(?:\\d+\\s*items?)?|your order has shipped)\\s*:\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )
    // Amazon wraps the item count in invisible direction marks: "Ordered: <LRI>1<PDI> Office item".
    private val bidiMarksRegex = Regex("[\\u200E\\u200F\\u2066-\\u2069]")
    private val orderNumberRegex = Regex("order\\s*#\\s*([0-9\\-]{8,25})", RegexOption.IGNORE_CASE)

    override fun extract(email: EmailMessage): ProductDetails {
        val productName = ExtractorTextUtils.firstMatch(subjectRegex, email.subject.replace(bidiMarksRegex, ""))
            ?.trim(' ', '"', '\'', '\u2018', '\u2019', '\u201C', '\u201D')
            ?.takeIf { it.isNotEmpty() }
        val orderNumber = ExtractorTextUtils.firstMatch(orderNumberRegex, email.bodyPlainText)
        val imageUrl = ProductImageUrlExtractor.extractBestImageUrl(email.bodyHtml)
        return ProductDetails(productName = productName, orderNumber = orderNumber, imageUrl = imageUrl)
    }
}
