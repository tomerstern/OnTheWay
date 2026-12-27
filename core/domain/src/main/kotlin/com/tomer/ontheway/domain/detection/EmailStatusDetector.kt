package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.NormalizedStatus

/**
 * Extracts a milestone status directly from a shipment email's own text, at zero provider-quota
 * cost (SPEC.md section 7: Israel Post and AliExpress/Cainiao send an email for most stages, so a
 * provider poll is only needed when no such email covers the gap). Deliberately only recognizes
 * the handful of discrete, unambiguous milestones these senders actually phrase this way - never
 * IN_TRANSIT, since that would fire on almost any shipping email and add noise rather than signal.
 *
 * Phrases are grounded in real sample emails (test-emails/): the AliExpress "in your country/region"
 * and "has been delivered" templates, and Israel Post's "הגיע לארץ ובדרכו אליך" notice. The
 * out-for-delivery/ready-for-pickup/customs phrases have no real sample yet and are best-effort.
 */
object EmailStatusDetector {
    data class Match(val normalizedStatus: NormalizedStatus, val description: String)

    private val outForDeliveryEnglish = listOf("out for delivery", "courier is on the way")
    private val outForDeliveryHebrew = listOf("יצאה למסירה", "יצא למסירה", "השליח בדרך")

    private val readyForPickupEnglish = listOf("ready for pickup", "available for pickup", "ready to collect", "available for collection")
    private val readyForPickupHebrew = listOf("מוכנה לאיסוף", "מוכן לאיסוף", "ממתינה לאיסוף", "ניתן לאסוף")

    private val customsEnglish = listOf("in customs", "customs clearance", "held at customs", "clearing customs")
    private val customsHebrew = listOf("בבדיקה במכס", "עוכב במכס", "בהליכי שחרור מכס")

    private val arrivedEnglish = listOf("arrived in your country", "arrived in the destination country", "has arrived in")
    private val arrivedHebrew = listOf("הגיע לארץ", "הגיעה לארץ", "החבילה הגיעה לארץ")

    fun detect(email: EmailMessage): Match? {
        val haystack = buildString {
            append(email.subject)
            append(' ')
            append(email.bodyPlainText)
            append(' ')
            append(HtmlUtils.stripTags(email.bodyHtml))
        }.lowercase()

        if (DeliveryStatusDetector.looksDelivered(email)) {
            return Match(NormalizedStatus.DELIVERED, email.subject.ifBlank { "Package delivered" })
        }
        if (anyMatches(haystack, outForDeliveryEnglish, outForDeliveryHebrew)) {
            return Match(NormalizedStatus.OUT_FOR_DELIVERY, email.subject.ifBlank { "Out for delivery" })
        }
        if (anyMatches(haystack, readyForPickupEnglish, readyForPickupHebrew)) {
            return Match(NormalizedStatus.READY_FOR_PICKUP, email.subject.ifBlank { "Ready for pickup" })
        }
        if (anyMatches(haystack, customsEnglish, customsHebrew)) {
            return Match(NormalizedStatus.CUSTOMS, email.subject.ifBlank { "In customs" })
        }
        if (anyMatches(haystack, arrivedEnglish, arrivedHebrew)) {
            return Match(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY, email.subject.ifBlank { "Arrived in destination country" })
        }
        return null
    }

    private fun anyMatches(haystack: String, english: List<String>, hebrew: List<String>): Boolean =
        (english + hebrew).any { haystack.contains(it.lowercase()) }
}
