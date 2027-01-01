package com.tomer.ontheway.domain.sms

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.OpeningHours

/**
 * Parcel Home's "waiting to be collected" message and its reminder, taken from real messages. Each
 * detail is on a labelled line, and it is the only courier whose message holds the opening hours.
 * Its link only explains how to collect, so it isn't kept (user-requested).
 */
internal object ParcelHomeSmsParser {
    private val numberRegex = Regex("משלוח מספר:\\s*([A-Za-z]{2}\\d{8,14})(?![\\dA-Za-z])")
    private val codeRegex = Regex("קוד איסוף:\\s*(\\d{1,4}(?:-\\d{1,6}){1,4})")
    private val addressRegex = Regex("כתובת:\\s*([^\\n]+)")
    private val placeInBracketsRegex = Regex("\\(([^()]+)\\)\\s*$")
    private val hoursLineRegex = Regex("שעות פתיחה:\\s*([^\\n]+)")
    private val hoursRegex = Regex("([א-ת]+)(?:-([א-ת]+))?\\s+(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})")
    private val days = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")

    fun isParcelHome(sender: String): Boolean = sender.lowercase().filter { it.isLetterOrDigit() } == "parcelhome"

    fun parse(message: SmsMessage): ShipmentSmsParser.Match? {
        val body = message.body
        val number = numberRegex.find(body)?.groupValues?.get(1)?.uppercase() ?: return null
        val code = codeRegex.find(body)?.groupValues?.get(1) ?: return null
        val address = addressRegex.find(body)?.groupValues?.get(1)?.replace("*", "")?.trim().orEmpty()
        // "הרצל 5 חולון (סופרטל)" - the shop's name would only confuse a navigation app.
        val shop = placeInBracketsRegex.find(address)
        return ShipmentSmsParser.Match(
            candidateNumbers = listOf(number),
            status = NormalizedStatus.READY_FOR_PICKUP,
            description = "משלוח $number ממתין לאיסוף ב-Parcel Home" + if ("תוך 2 ימי עסקים" in body) ", לאסוף תוך 2 ימי עסקים" else "",
            pickup = ShipmentSmsParser.Pickup(
                name = listOfNotNull("Parcel Home", shop?.groupValues?.get(1)?.trim()).joinToString(", "),
                address = (if (shop != null) address.removeRange(shop.range) else address).trim().ifEmpty { null },
                shelfCode = code,
                courier = Carrier.PARCEL_HOME,
                hours = parseHours(body),
            ),
            courier = Carrier.PARCEL_HOME,
            newPackageNumber = number,
        )
    }

    /** "ראשון 14:00-19:00 שני-חמישי 11:00-19:00 שישי 09:00-13:00". A day that isn't listed stays unknown. */
    private fun parseHours(body: String): OpeningHours? {
        val line = hoursLineRegex.find(body)?.groupValues?.get(1) ?: return null
        val ranges = mutableMapOf<Int, List<OpeningHours.Range>>()
        for (found in hoursRegex.findAll(line)) {
            val (from, to, openHour, openMinute, closeHour, closeMinute) = found.destructured
            val first = days.indexOf(from) + 1
            val last = if (to.isEmpty()) first else days.indexOf(to) + 1
            val range = OpeningHours.Range(openHour.toInt() * 60 + openMinute.toInt(), closeHour.toInt() * 60 + closeMinute.toInt())
            if (first == 0 || last < first || range.closesAt <= range.opensAt || range.closesAt > 24 * 60) continue
            for (day in first..last) ranges[day] = ranges[day].orEmpty() + range
        }
        return ranges.takeIf { it.isNotEmpty() }?.let(::OpeningHours)
    }
}
