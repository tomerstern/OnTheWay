package com.tomer.ontheway.domain.extraction

import com.tomer.ontheway.domain.detection.HtmlUtils
import com.tomer.ontheway.domain.model.EmailMessage

/**
 * AliExpress shipment emails lay products out as "Package details . <name> x<qty>" (repeated per
 * item for multi-item orders) right before the shipping address. Only the first item's name is
 * kept - good enough for the package card; the full list isn't modeled yet.
 */
object AliExpressProductDetailsExtractor : ProductDetailsExtractor {
    private val productNameRegex = Regex(
        "Package details\\s*\\.\\s*(.+?)\\s+x\\d+",
        RegexOption.IGNORE_CASE,
    )
    // "Order confirmed"/"order shipped" emails have no "Package details" heading - the first item
    // directly follows the "Track order" button.
    private val orderEmailProductNameRegex = Regex("Track order\\s+(.+?)\\s+x\\d+\\b", RegexOption.IGNORE_CASE)
    private val orderNumberRegex = Regex(
        "(?:order\\s*(?:number|id|#)|מספר\\s*הזמנה)\\s*[:\\-#]?\\s*([A-Za-z0-9\\-]{4,30})",
        RegexOption.IGNORE_CASE,
    )

    override fun extract(email: EmailMessage): ProductDetails {
        val strippedHtml = HtmlUtils.stripTags(email.bodyHtml)
        val productName = ExtractorTextUtils.firstMatch(productNameRegex, strippedHtml, email.bodyPlainText)
            ?: ExtractorTextUtils.firstMatch(orderEmailProductNameRegex, strippedHtml)
        val orderNumber = ExtractorTextUtils.firstMatch(orderNumberRegex, strippedHtml, email.bodyPlainText)
        val imageUrl = ProductImageUrlExtractor.extractBestImageUrl(email.bodyHtml)
        return ProductDetails(productName = productName, orderNumber = orderNumber, imageUrl = imageUrl)
    }
}
