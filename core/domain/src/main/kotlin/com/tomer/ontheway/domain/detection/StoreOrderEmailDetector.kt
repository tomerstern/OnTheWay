package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.StoreDefinition
import com.tomer.ontheway.domain.model.StoreOrderReference

/**
 * Recognizes a store's own order emails ("order confirmed", "order shipped", ...) that name only an
 * order number - usually sent days before any tracking number exists (SPEC.md section 5.2.2).
 * Amazon has its own [AmazonOrderEmailDetector].
 *
 * Status is read from the subject only, for the reason documented there: bodies routinely spell out
 * every stage of the process regardless of the current one.
 */
object StoreOrderEmailDetector {
    data class Match(
        /** See [StoreOrderReference]. */
        val referenceValue: String,
        val orderNumber: String,
        val normalizedStatus: NormalizedStatus,
        val description: String,
        /** Null for a sender that isn't in [KnownStores] - only ever good enough for a suggestion. */
        val store: StoreDefinition?,
        /** Whether this email may start tracking a new order. False for "delivered"/"cancelled", which only update a known one. */
        val opensOrder: Boolean,
    )

    // "Order 1124000000000001: order shipped"
    private val aliExpressSubjectRegex = Regex("""\b(\d{15,17})\b""")
    // AliExpress's "Package RS...Y ..." emails name their order(s) only inside links.
    private val aliExpressLinkOrderIdsRegex = Regex("""\b(?:o_ids|orderIds?)=((?:\d{15,17}(?:,|%2C)?)+)""", RegexOption.IGNORE_CASE)
    private val aliExpressOrderIdRegex = Regex("""\d{15,17}""")

    private val replyOrForwardRegex = Regex("""^\s*(?:re|fw|fwd|השב|הועבר)\s*:""", RegexOption.IGNORE_CASE)

    private val cancelledPhrases = listOf("cancel", "order closed", "refund", "בוטלה", "ביטול", "זיכוי", "החזר כספי")
    private val shippedPhrases = listOf(
        "shipped", "on its way", "on the way", "dispatched", "collected by the carrier", "sorting center", "left warehouse", "left the warehouse",
        "נשלחה", "בדרך אליך", "בדרך לנקודת", "יצאה לדרך", "נמסרה לחברת",
    )
    private val deliveredPhrases = listOf("been delivered", "was delivered", "order delivered", ": delivered", "how did it go", "נמסרה", "סופקה")
    private val confirmedPhrases = listOf(
        "order confirmed", "order confirmation", "confirmation of your order", "thank you for your order", "thanks for your order",
        "order received", "received your order", "order has been placed", "order placed", "your order is confirmed",
        "אישור הזמנה", "אישור ההזמנה", "הזמנתך", "ההזמנה שלך", "הזמנה מספר", "הזמנה מס", "התקבלה הזמנה",
    )
    private val orderWords = listOf("order", "הזמנ")

    private val orderNumberRegex = Regex(
        """(?:order\s*(?:number|no\.?|id|#)|(?:הזמנה|הזמנתך)\s*(?:מספר|מס['׳]?|#)|(?:מספר|מס['׳]?|קוד)\s*ה?הזמנה)\s*(?:is\b)?[\s:\-#(]*([A-Za-z0-9][A-Za-z0-9\-]{3,29})""",
        RegexOption.IGNORE_CASE,
    )
    private val subjectTrailingNumberRegex = Regex("""(?:order|הזמנת?ך?)\D{0,40}?(\d{5,20})\b""", RegexOption.IGNORE_CASE)

    private val shippingSignals = listOf(
        "shipping address", "delivery address", "ship to", "deliver to", "shipping method", "shipment",
        "משלוח", "שליח", "נקודת איסוף", "נקודת האיסוף", "לוקר",
    )
    // Order confirmations for things that never arrive in a parcel.
    private val nonParcelSignals = listOf(
        "e-ticket", "eticket", "your ticket", "your tickets", "boarding", "flight", "hotel", "check-in", "reservation", "booking", "restaurant",
        "כרטיסים", "קולנוע", "תיאטרון", "טיסה", "מלון", "צ'ק אין", "מסעדה",
    )

    /** Cheap subject-only check deciding whether an email from an unrecognized sender deserves a full fetch. */
    fun subjectLooksLikeOrder(subject: String): Boolean = statusFromSubject(subject) != null

    fun detect(email: EmailMessage): Match? {
        val store = StoreMatcher.match(email.senderEmail, email.senderName)
        if (store?.category == StoreCategory.CARRIER || store?.id == KnownStores.AMAZON.id) return null
        val status = statusFromSubject(email.subject) ?: return null
        val opensOrder = status == NormalizedStatus.INFO_RECEIVED || status == NormalizedStatus.IN_TRANSIT

        val orderNumber: String
        if (store?.id == KnownStores.ALIEXPRESS.id) {
            orderNumber = aliExpressSubjectRegex.find(email.subject)?.groupValues?.get(1) ?: return null
        } else {
            val body = email.bodyPlainText + " " + HtmlUtils.stripTags(email.bodyHtml)
            orderNumber = findOrderNumber(email.subject) ?: findOrderNumber(body)
                ?: subjectTrailingNumberRegex.find(email.subject)?.groupValues?.get(1)
                ?: return null
            if (store == null && !looksLikeParcelOrder(email.subject + " " + body)) return null
        }

        val storeKey = store?.id ?: senderDomain(email.senderEmail) ?: return null
        return Match(
            referenceValue = StoreOrderReference.value(storeKey, orderNumber),
            orderNumber = orderNumber,
            normalizedStatus = status,
            description = email.subject.trim(),
            store = store,
            opensOrder = opensOrder,
        )
    }

    /**
     * Order numbers a store's *package* email (one that names a real tracking number) belongs to, so
     * the number can join the package already opened from the order. Several orders can share one parcel.
     */
    fun referencedOrderNumbers(email: EmailMessage): List<String> {
        if (StoreMatcher.match(email.senderEmail, email.senderName)?.id != KnownStores.ALIEXPRESS.id) return emptyList()
        return aliExpressLinkOrderIdsRegex.findAll(email.bodyHtml + " " + email.bodyPlainText)
            .flatMap { match -> aliExpressOrderIdRegex.findAll(match.groupValues[1].replace("%2C", ",", ignoreCase = true)).map { it.value } }
            .distinct()
            .toList()
    }

    private fun statusFromSubject(rawSubject: String): NormalizedStatus? {
        val subject = rawSubject.lowercase()
        if (replyOrForwardRegex.containsMatchIn(subject) || orderWords.none { it in subject }) return null
        return when {
            cancelledPhrases.any { it in subject } -> NormalizedStatus.EXCEPTION
            shippedPhrases.any { it in subject } -> NormalizedStatus.IN_TRANSIT
            deliveredPhrases.any { it in subject } -> NormalizedStatus.DELIVERED
            confirmedPhrases.any { it in subject } -> NormalizedStatus.INFO_RECEIVED
            else -> null
        }
    }

    private fun findOrderNumber(text: String): String? =
        orderNumberRegex.findAll(text).map { it.groupValues[1].trimEnd('-') }.firstOrNull { candidate -> candidate.any(Char::isDigit) }

    private fun looksLikeParcelOrder(text: String): Boolean {
        val lower = text.lowercase()
        return shippingSignals.any { it in lower } && nonParcelSignals.none { it in lower }
    }

    private fun senderDomain(senderEmail: String): String? =
        senderEmail.substringAfterLast('@', "").trim(' ', '>').takeIf { it.isNotEmpty() }
}
