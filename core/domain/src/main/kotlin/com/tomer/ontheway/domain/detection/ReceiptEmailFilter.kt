package com.tomer.ontheway.domain.detection

/**
 * Whole-email classification for a payment receipt / invoice / subscription confirmation (Anthropic,
 * Stripe, Paddle, PayPal, app-store purchases, SaaS subscriptions, ...). These routinely contain a
 * bare numeric "receipt number"/"invoice number"/payment id that happens to match one of
 * [TrackingPatterns]' ambiguous all-digit shapes (FedEx-12/15, Israel Post's domestic 13-digit shape,
 * a generic 9-digit local-courier id, ...) with no shipment ever involved. Unlike
 * [TrackingNoiseFilter], which only looks at the few dozen characters immediately around one specific
 * match, this checks the email's subject and body as a whole - a more reliable signal for "this
 * entire email is a receipt," independent of what happens to sit right next to any one token.
 */
object ReceiptEmailFilter {
    private val signalsEnglish: List<String> = listOf(
        "receipt",
        "invoice",
        "tax invoice",
        "payment receipt",
        "payment confirmation",
        "payment successful",
        "payment method",
        "amount charged",
        "charged to your",
        "your subscription",
        "subscription renewed",
        "subscription confirmation",
        "subscription receipt",
        "billing receipt",
    )

    private val signalsHebrew: List<String> = listOf(
        "קבלה",
        "חשבונית",
        "אישור תשלום",
        "התשלום בוצע",
        "אישור חיוב",
        "חידוש מנוי",
    )

    /**
     * True when [subject] or the start of [bodyText] clearly reads as a payment receipt/invoice/
     * subscription confirmation rather than a shipment notice. Only a prefix of the body is checked
     * (not the whole thing) - a receipt/invoice heading appears near the top of these emails, so a
     * long, unrelated email that merely mentions "invoice" in passing far down (e.g. in a footer)
     * shouldn't trip this.
     */
    fun looksLikeReceiptEmail(subject: String, bodyText: String): Boolean {
        val subjectLower = subject.lowercase()
        if (signalsEnglish.any { subjectLower.contains(it) }) return true
        if (signalsHebrew.any { subject.contains(it) }) return true
        val bodyPrefix = bodyText.take(BODY_PREFIX_CHARS)
        val bodyPrefixLower = bodyPrefix.lowercase()
        if (signalsEnglish.any { bodyPrefixLower.contains(it) }) return true
        if (signalsHebrew.any { bodyPrefix.contains(it) }) return true
        return false
    }

    private const val BODY_PREFIX_CHARS = 600
}
