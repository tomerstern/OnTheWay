package com.tomer.ontheway.domain.sms

import com.tomer.ontheway.domain.detection.EmailStatusDetector
import com.tomer.ontheway.domain.detection.TrackingPatterns
import com.tomer.ontheway.domain.detection.TrackingPatterns.isHighConfidenceMatch
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.OpeningHours

/**
 * Reads a shipment text message. Israel Post's wording is taken from real messages, and so are Cheetah's
 * ([CheetahSmsParser]), HFD's ([HfdSmsParser]) and Parcel Home's ([ParcelHomeSmsParser]); other couriers go through [EmailStatusDetector]'s phrase lists.
 *
 * The sender name of a text message can be faked, so the only link taken from one is the
 * courier's "confirm pickup" link, and only when it leads to an address that courier really uses.
 * It is kept for the user to press; the app never opens a message's link by itself.
 */
object ShipmentSmsParser {
    data class Match(
        /** Every token that could be a tracking number, most of which usually aren't. */
        val candidateNumbers: List<String>,
        val status: NormalizedStatus,
        val description: String,
        val pickup: Pickup?,
        /** The courier that sent it, when it is one whose messages are known: Israel Post, Cheetah, HFD or Parcel Home. */
        val courier: Carrier?,
        /** The number that may open a new package, if the app doesn't follow it yet. */
        val newPackageNumber: String?,
        /** The store the package comes from, when the message names one the app knows. */
        val storeId: String? = null,
        /** Set when the message names the package only by the link of its earlier pickup message. */
        val collectedLink: String? = null,
    )

    data class Pickup(
        val name: String,
        val address: String?,
        val shelfCode: String?,
        val confirmUrl: String? = null,
        val courier: Carrier = Carrier.ISRAEL_POST,
        val hours: OpeningHours? = null,
    )

    private val tokenRegex = Regex("[A-Za-z0-9]{8,30}")
    private val linkRegex = Regex("https?://\\S+")
    private val confirmLinkRegex = Regex("לאחר קבלת המשלוח[^\\n]{0,40}\\s{0,5}https://([a-z0-9.-]+)(/[A-Za-z0-9/_?=&%-]*)")
    private val whitespaceRegex = Regex("\\s+")
    private val waitingRegex = Regex("ממתי(?:ן|נה)\\s+ב-?\\s*([\\s\\S]+?)\\s*(?:\\.\\s*(?:\\n|$)|\\n\\s*\\n|למידע נוסף|$)")
    private val shelfRegex = Regex("^[א-ת]{1,2}[ -]?\\d{2,6}$")
    private val onTheWayRegex = Regex("בדרכ(?:ו|ה) לארץ")
    private val moreInfoMarkers = listOf("למידע נוסף", "למעקב אחר", "http")

    fun parse(message: SmsMessage): Match? {
        if (CheetahSmsParser.isCheetah(message.sender)) CheetahSmsParser.parse(message)?.let { return it }
        if (ParcelHomeSmsParser.isParcelHome(message.sender)) ParcelHomeSmsParser.parse(message)?.let { return it }
        if (HfdSmsParser.isHfd(message.sender)) HfdSmsParser.parse(message)?.let { return it }
        val text = linkRegex.replace(message.body, " ")
        val numbers = tokenRegex.findAll(text).map { it.value.uppercase() }.filter { token -> token.any(Char::isDigit) }.distinct().toList()
        if (numbers.isEmpty()) return null

        val fromIsraelPost = isIsraelPost(message.sender)
        val waiting = waitingRegex.find(text)
        val status = when {
            waiting != null -> NormalizedStatus.READY_FOR_PICKUP
            onTheWayRegex.containsMatchIn(text) -> NormalizedStatus.IN_TRANSIT
            else -> EmailStatusDetector.detect(asEmail(message, text))?.normalizedStatus ?: return null
        }
        return Match(
            candidateNumbers = numbers,
            status = status,
            description = describe(message.body, keepAll = waiting != null),
            pickup = if (fromIsraelPost && waiting != null) parsePickup(waiting.groupValues[1], text, message.body) else null,
            courier = if (fromIsraelPost) Carrier.ISRAEL_POST else null,
            // Only numbers recognizable by shape alone.
            newPackageNumber = if (fromIsraelPost) numbers.firstOrNull { TrackingPatterns.match(it)?.isHighConfidenceMatch(it) == true } else null,
        )
    }

    private fun isIsraelPost(sender: String): Boolean {
        val normalized = sender.lowercase().filter { it.isLetterOrDigit() }
        return normalized == "israelpost" || normalized == "דוארישראל"
    }

    /** "חנות לדוגמה (בית עסק) הרצל 1 תל אביב" - the place, its kind, then the address. */
    private fun parsePickup(place: String, text: String, body: String): Pickup? {
        val flat = place.replace(whitespaceRegex, " ").trim()
        val name = flat.substringBefore('(').trim()
        if (name.isEmpty()) return null
        return Pickup(
            name = name,
            address = flat.substringAfter(')', "").trim(' ', ',', '-', '.').ifEmpty { null },
            shelfCode = text.lines().map { it.trim() }.firstOrNull { shelfRegex.matches(it) },
            confirmUrl = confirmLinkRegex.find(body)?.destructured
                ?.let { (host, path) -> if (isTrustedHost(host)) "https://$host$path" else null },
        )
    }

    /** sop1.biz is the link shortener in Israel Post's real messages. */
    private fun isTrustedHost(host: String) = host == "sop1.biz" || host == "israelpost.co.il" || host.endsWith(".israelpost.co.il")

    /** The message itself without the greeting (which holds the user's name) and without its links. */
    private fun describe(body: String, keepAll: Boolean): String {
        val withoutGreeting = body.trim().lines().let { lines -> if (lines.first().trimStart().startsWith("שלום")) lines.drop(1) else lines }.joinToString("\n")
        val end = moreInfoMarkers.map { withoutGreeting.indexOf(it) }.filter { it > 0 }.minOrNull() ?: withoutGreeting.length
        val flat = withoutGreeting.substring(0, end).replace(whitespaceRegex, " ").trim()
        val sentence = if (keepAll) flat else flat.substringBefore(". ")
        return sentence.trim(' ', '.').take(MAX_DESCRIPTION_LENGTH)
    }

    private fun asEmail(message: SmsMessage, text: String) = EmailMessage(
        id = "",
        subject = "",
        senderEmail = "",
        senderName = message.sender,
        bodyPlainText = text,
        bodyHtml = "",
        receivedAtEpochMillis = message.receivedAtEpochMillis,
    )

    private const val MAX_DESCRIPTION_LENGTH = 200
}
