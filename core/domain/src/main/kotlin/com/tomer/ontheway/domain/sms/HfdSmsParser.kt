package com.tomer.ontheway.domain.sms

import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.NormalizedStatus

/**
 * HFD's fixed wordings, taken from its real messages. Most are signed "Epost", its pickup-point service.
 *
 * A message can name several numbers for one package ("AP00100200000001 004800001 99400001"). Only
 * HFD's own, the 8 digits that come last, is in all of them, so that is the one a package is opened by.
 */
internal object HfdSmsParser {
    private const val PHONE = "529997777"
    private val numbersRegex = Regex("(?:מספר(?:\\s+המשלוח הוא)?|שמספרו|שמספרה|משלוח)\\s+((?:[A-Za-z]{0,3}\\d{5,20}(?![\\dA-Za-z])\\s*)+)")
    private val tokenRegex = Regex("[A-Za-z]{0,3}\\d{5,20}")
    private val ownNumberRegex = Regex("\\d{8}")
    private val waitingRegex = Regex("ממתין לאיסופך\\s+(?:מנקודת החלוקה\\s+|מ)(?:(?:עמדה|חנות):\\s*)?([^\\n]+?)\\s*\\.?\\s*קוד לקבלת החבילה:\\s*(\\d{3,8})")
    private val addressRegex = Regex("בכתובת\\s+([^\\n]+?)\\s+פרטים:")
    private val storeRegex = Regex("מחברת\\s+([^\\n]{1,40}?)\\s+(?:ממתין|ינותב)|ההזמנה שלך מ([^\\n]{1,40}?)\\s+שמספרה")
    private val linkRegex = Regex("https?://hfd\\.sh/[A-Za-z0-9]+")
    private val whitespaceRegex = Regex("\\s+")

    /** Sent from a phone number, and some from "HFD". */
    fun isHfd(sender: String): Boolean {
        val normalized = sender.lowercase().filter { it.isLetterOrDigit() }
        return normalized == "hfd" || normalized == "epost" || normalized == "0$PHONE" || normalized == "972$PHONE"
    }

    fun parse(message: SmsMessage): ShipmentSmsParser.Match? {
        val body = message.body
        val link = linkRegex.find(body)?.value
        // The survey sent right after collecting names no number, only the same link as the pickup message.
        if ("לאחרונה קיבלת משלוח" in body) {
            return link?.let { match(emptyList(), null, NormalizedStatus.DELIVERED, "המשלוח נאסף מנקודת החלוקה", body, collectedLink = it) }
        }
        val numbers = numbersRegex.findAll(body).flatMap { tokenRegex.findAll(it.groupValues[1]) }.map { it.value.uppercase() }.distinct().toList()
        val own = numbers.lastOrNull { ownNumberRegex.matches(it) } ?: return null
        waitingRegex.find(body)?.let { found ->
            val name = found.groupValues[1].replace(whitespaceRegex, " ").trim()
            val pickup = ShipmentSmsParser.Pickup(
                name = name,
                address = addressRegex.find(body)?.groupValues?.get(1)?.replace(whitespaceRegex, " ")?.trim(),
                shelfCode = found.groupValues[2],
                confirmUrl = link,
                courier = Carrier.HFD,
            )
            return match(numbers, own, NormalizedStatus.READY_FOR_PICKUP, "משלוח $own ממתין לאיסוף: $name", body, pickup)
        }
        // Written here rather than copied, because the messages themselves hold the user's address.
        return when {
            "נמסר הרגע" in body -> match(numbers, null, NormalizedStatus.DELIVERED, "משלוח $own נמסר", body)
            "תסופק במהלך היום" in body -> match(numbers, own, NormalizedStatus.OUT_FOR_DELIVERY, "משלוח $own יימסר במהלך היום", body)
            "ינותב לנקודת החלוקה" in body -> match(numbers, own, NormalizedStatus.IN_TRANSIT, "משלוח $own בדרך לנקודת החלוקה", body)
            "הועברה לחברת המשלוחים" in body -> match(numbers, own, NormalizedStatus.IN_TRANSIT, "משלוח $own הועבר ל-HFD ויצא להפצה בקרוב", body)
            "בדרכו לישראל" in body -> match(numbers, own, NormalizedStatus.IN_TRANSIT, "משלוח $own בדרכו לישראל", body)
            else -> null
        }
    }

    private fun match(
        numbers: List<String>,
        newPackageNumber: String?,
        status: NormalizedStatus,
        description: String,
        body: String,
        pickup: ShipmentSmsParser.Pickup? = null,
        collectedLink: String? = null,
    ) = ShipmentSmsParser.Match(
        candidateNumbers = numbers,
        status = status,
        description = description,
        pickup = pickup,
        courier = Carrier.HFD,
        newPackageNumber = newPackageNumber,
        storeId = storeRegex.find(body)?.let { storeIdOf(it.groupValues[1] + it.groupValues[2]) },
        collectedLink = collectedLink,
    )

    private fun storeIdOf(name: String): String? =
        if ("עלי אקספרס" in name) KnownStores.ALIEXPRESS.id else StoreMatcher.matchStoreInText(name)?.id
}
