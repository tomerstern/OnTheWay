package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.NormalizedStatus

/**
 * Amazon's own shipment-status emails (shipment-tracking@amazon.com / order-update@amazon.com) for
 * an Amazon-fulfilled/"Amazon Logistics" order carry no real external carrier tracking number at
 * all - confirmed against several real sample emails (test-emails/): the "Track package" link is
 * Amazon's own internal, login-gated progress-tracker page, keyed by Amazon's own order id and an
 * internal shipment id, never a conventional carrier tracking number. [com.tomer.ontheway.domain.usecase.ScanMailboxUseCase]
 * uses this only when the normal tracking-number-candidate pipeline finds nothing at all for an
 * email, so such an email still becomes/updates a package (keyed by order+shipment id, see
 * [com.tomer.ontheway.domain.usecase.AmazonOrderPackageSync]) instead of being silently ignored -
 * mirroring how a carrier with no supported tracking provider (e.g. [com.tomer.ontheway.domain.model.KnownStores.BAR_LTD])
 * is tracked purely from its own status emails.
 *
 * Amazon's own template changed the tracking-link's query parameters at some point between these
 * samples - older emails use `shiptrack/view.html?...orderID=...&orderingShipmentId=...&packageId=...`,
 * newer ones use `progress-tracker/package?...orderId=...&shipmentId=...&packageIndex=...` - so both
 * parameter names are checked, newer name first. These ids are extracted from the whole email (body
 * included), since they're just structured query-string data wherever the link happens to appear.
 *
 * **Status is classified from the subject line only, never the body** - confirmed against a real
 * sample (test-emails/): Amazon's plaintext body always renders its own 4-step "Ordered / Shipped /
 * Out for delivery / Delivered" progress tracker as literal text, with all four labels always
 * present regardless of the shipment's actual current stage (the real current-stage signal there is
 * CSS-only, invisible once stripped to plain text). Delegating to [EmailStatusDetector] - which
 * matches "out for delivery" anywhere in the body - against that body text means *every* Amazon
 * status email, including a plain "Shipped" one, false-matches as OUT_FOR_DELIVERY. The subject line
 * (e.g. "Shipped 2 items: ...", "Your Amazon package is out for delivery...", "Delivered: ...") is
 * always a clean, single-purpose status announcement with no such trap.
 */
object AmazonOrderEmailDetector {
    data class Match(
        val orderId: String,
        val shipmentId: String?,
        val packageIndex: Int?,
        val normalizedStatus: NormalizedStatus,
        val description: String,
    )

    private val orderIdRegex = Regex("""\b(\d{3}-\d{7}-\d{7})\b""")
    private val shipmentIdRegex = Regex("""shipmentId=([A-Za-z0-9]+)""")
    private val legacyShipmentIdRegex = Regex("""orderingShipmentId=([A-Za-z0-9]+)""")
    private val packageIndexRegex = Regex("""packageIndex=(\d+)""")
    private val legacyPackageIndexRegex = Regex("""packageId=(\d+)""")

    private val deliveredEnglish = listOf("delivered")
    private val deliveredHebrew = listOf("נמסר", "נמסרה")
    private val outForDeliveryEnglish = listOf("out for delivery")
    private val outForDeliveryHebrew = listOf("יצאה למסירה", "יצא למסירה")
    private val readyForPickupEnglish = listOf("ready for pickup", "available for pickup", "ready to collect")
    private val readyForPickupHebrew = listOf("מוכנה לאיסוף", "מוכן לאיסוף", "ממתינה לאיסוף")
    private val customsEnglish = listOf("customs")
    private val customsHebrew = listOf("מכס")
    private val arrivedEnglish = listOf("arrived in your country", "arrived in the destination country")
    private val arrivedHebrew = listOf("הגיע לארץ", "הגיעה לארץ")
    private val delayEnglish = listOf("delivery delay", "delayed", "running late", "problem with your delivery")
    private val delayHebrew = listOf("עיכוב במשלוח", "המשלוח מתעכב", "בעיה במשלוח")
    private val shippedEnglish = listOf("shipped", "your order has shipped")
    private val shippedHebrew = listOf("נשלח", "נשלחה", "המשלוח נשלח")

    private val orderedSubjectRegex = Regex("""^\s*ordered\b""")

    fun detect(email: EmailMessage): Match? {
        val idHaystack = buildString {
            append(email.subject)
            append(' ')
            append(email.bodyPlainText)
            append(' ')
            append(HtmlUtils.stripTags(email.bodyHtml))
        }
        val orderId = orderIdRegex.find(idHaystack)?.groupValues?.get(1) ?: return null
        val shipmentId = shipmentIdRegex.find(idHaystack)?.groupValues?.get(1)
            ?: legacyShipmentIdRegex.find(idHaystack)?.groupValues?.get(1)
        val packageIndex = (
            packageIndexRegex.find(idHaystack)?.groupValues?.get(1)
                ?: legacyPackageIndexRegex.find(idHaystack)?.groupValues?.get(1)
            )?.toIntOrNull()

        val subject = email.subject.lowercase()
        val normalizedStatus = when {
            anyMatches(subject, deliveredEnglish, deliveredHebrew) -> NormalizedStatus.DELIVERED
            anyMatches(subject, outForDeliveryEnglish, outForDeliveryHebrew) -> NormalizedStatus.OUT_FOR_DELIVERY
            anyMatches(subject, readyForPickupEnglish, readyForPickupHebrew) -> NormalizedStatus.READY_FOR_PICKUP
            anyMatches(subject, customsEnglish, customsHebrew) -> NormalizedStatus.CUSTOMS
            anyMatches(subject, arrivedEnglish, arrivedHebrew) -> NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY
            anyMatches(subject, delayEnglish, delayHebrew) -> NormalizedStatus.EXCEPTION
            anyMatches(subject, shippedEnglish, shippedHebrew) -> NormalizedStatus.IN_TRANSIT
            // The order confirmation itself ("Ordered: ..."), sent before anything has shipped.
            orderedSubjectRegex.containsMatchIn(subject) -> NormalizedStatus.INFO_RECEIVED
            else -> return null
        }
        return Match(orderId, shipmentId, packageIndex, normalizedStatus, email.subject.ifBlank { "Amazon order update" })
    }

    private fun anyMatches(subject: String, english: List<String>, hebrew: List<String>): Boolean =
        (english + hebrew).any { subject.contains(it.lowercase()) }
}
