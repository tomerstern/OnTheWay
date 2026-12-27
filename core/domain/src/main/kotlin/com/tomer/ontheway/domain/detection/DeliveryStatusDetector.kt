package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.EmailMessage

/**
 * Cheap keyword check for whether an email already reports a delivered shipment. Used so a
 * package never gets registered with the tracking provider (consuming paid/free quota) when the
 * email that created it already shows the shipment arrived - it's created DELIVERED locally
 * instead (SPEC.md section 7, quota conservation).
 */
object DeliveryStatusDetector {
    private val deliveredEnglish: List<String> = listOf(
        "has been delivered",
        "was delivered",
        "successfully delivered",
        "package was delivered",
        "delivered to",
        "delivered on",
    )

    private val deliveredHebrew: List<String> = listOf(
        "נמסר",
        "נמסרה",
        "נמסרה בהצלחה",
        "המשלוח נמסר",
        "החבילה נמסרה",
        "ההזמנה נמסרה",
        "ההזמנה הגיעה",
    )

    fun looksDelivered(email: EmailMessage): Boolean {
        val haystack = buildString {
            append(email.subject)
            append(' ')
            append(email.bodyPlainText)
            append(' ')
            append(HtmlUtils.stripTags(email.bodyHtml))
        }.lowercase()
        return (deliveredEnglish + deliveredHebrew).any { haystack.contains(it.lowercase()) }
    }
}
