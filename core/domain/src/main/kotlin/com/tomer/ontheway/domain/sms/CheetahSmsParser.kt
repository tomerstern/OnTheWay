package com.tomer.ontheway.domain.sms

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus

/**
 * Cheetah's (צ'יטה) fixed wordings, taken from its real messages: on the way to Israel, waiting on a
 * shelf, and the reminder that it is still waiting. Its other messages ("confirm the pickup point",
 * "registered but not in Israel yet") say nothing new and give null.
 *
 * The number in brackets ("חבילה 104000001") is Cheetah's own and is never used as a tracking number.
 */
internal object CheetahSmsParser {
    private const val NUMBER = "([A-Za-z]{2,6}\\d{8,18}[A-Za-z]{0,2})"
    private val waitingRegex = Regex(
        "משלוח\\s+(?:מספר\\s+|שמספרו\\s+)?$NUMBER[^\\n]{0,60}?ממתין\\s+(?:לאיסוף\\s+)?במדף\\s+(\\d{1,6})\\s+(?:בנקודת המסירה|בחנות)\\s+" +
            "([^\\n]+?)(?=\\s*(?:,\\s*פרטים|\\.\\s|\\.?$|\\n|לשעות פתיחה|מומלץ))",
    )
    private val stillWaitingRegex = Regex("ביצענו ספירה בחנות\\s+([\\s\\S]+?)\\s+והמשלוח\\s+$NUMBER[^\\n]{0,40}?עדיין מחכה לך במדף\\s+(\\d{1,6})")
    private val onTheWayRegex = Regex("משלוח\\s+(?:מספר\\s+|שמספרו\\s+)?$NUMBER\\s+בדרכו לישראל")
    private val linkRegex = Regex("https://([a-z0-9.-]+)(/[A-Za-z0-9/_?=&%-]*)")
    private val whitespaceRegex = Regex("\\s+")

    fun isCheetah(sender: String): Boolean = sender.lowercase().filter { it.isLetterOrDigit() }.let { it == "cheetah" || it == "ציטה" }

    fun parse(message: SmsMessage): ShipmentSmsParser.Match? {
        val body = message.body
        waitingRegex.find(body)?.let { found ->
            val (number, shelf, place) = found.destructured
            return match(number, NormalizedStatus.READY_FOR_PICKUP, found.value, pickup(place, shelf, body))
        }
        stillWaitingRegex.find(body)?.let { found ->
            val (place, number, shelf) = found.destructured
            return match(number, NormalizedStatus.READY_FOR_PICKUP, "המשלוח $number עדיין מחכה לך במדף $shelf", pickup(place, shelf, body))
        }
        return onTheWayRegex.find(body)?.let { match(it.groupValues[1], NormalizedStatus.IN_TRANSIT, it.value, null) }
    }

    private fun match(number: String, status: NormalizedStatus, description: String, pickup: ShipmentSmsParser.Pickup?) = ShipmentSmsParser.Match(
        candidateNumbers = listOf(number.uppercase()),
        status = status,
        description = clean(description),
        pickup = pickup,
        courier = Carrier.CHEETAH,
        // The wording itself says which number is the shipment's, so its shape doesn't have to be a known one.
        newPackageNumber = number.uppercase(),
    )

    /** "צ'יטה שופס לדוגמה,*הרצל* 3 חולון" - the shop, then its address. Older messages add the opening hours after "פרטים:". */
    private fun pickup(place: String, shelf: String, body: String): ShipmentSmsParser.Pickup {
        val flat = clean(place.substringBefore("פרטים:"))
        return ShipmentSmsParser.Pickup(
            name = flat.substringBefore(',').trim(),
            address = flat.substringAfter(',', "").trim(' ', ',', '.').ifEmpty { null },
            shelfCode = shelf,
            confirmUrl = linkRegex.findAll(body).firstOrNull { isCheetahHost(it.groupValues[1]) }?.value,
            courier = Carrier.CHEETAH,
        )
    }

    private fun clean(text: String) = text.replace("*", "").replace(whitespaceRegex, " ").trim(' ', ',', '.')

    /** The link shortener in Cheetah's real messages. */
    private fun isCheetahHost(host: String) = host == "cheetahint.com" || host.endsWith(".cheetahint.com")
}
