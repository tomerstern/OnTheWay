package com.tomer.ontheway.domain.privacy

import com.tomer.ontheway.domain.detection.PhoneNumberFilter

/**
 * Masks personal identifiers out of raw email text before it's ever stored as a
 * [com.tomer.ontheway.domain.model.Suggestion.snippet] - a carrier/order-confirmation email snippet
 * can legitimately contain the recipient's Israeli ID number (ת.ז, required by some couriers for
 * customs/pickup), phone number, email address, or street address, none of which this app has any
 * reason to retain or display. Best-effort, like this project's other free-text heuristics
 * (CarrierResolver, StoreMatcher): a street address in particular has no reliable universal pattern,
 * Hebrew or English, so this catches the common "<street-prefix> <name> <number>" shape and no more.
 */
object PiiMasker {

    private const val ID_MASK = "•••••••••"
    private const val PHONE_MASK = "•••-•••••••"
    private const val EMAIL_MASK = "•••@•••"
    private const val ADDRESS_MASK = "[כתובת הוסתרה]"

    // ת.ז / ת"ז / תז / תעודת זהות, in either letter-spacing, followed (within a short gap that
    // covers "מספר ת.ז :") by a bare 9-digit number - or an ASCII "ID" label (word-boundaried,
    // so it doesn't match inside "Valid", "Android", ...).
    private val idLabel = """(?:ת\s*["׳.]?\s*ז(?:\s*הות)?|תעודת\s+זהות|\bID\b)"""
    private val idAfterLabel = Regex("(?i)$idLabel[^\\d]{0,20}(\\d{9})(?!\\d)")
    private val idBeforeLabel = Regex("(?i)(?<!\\d)(\\d{9})[^\\d]{0,20}$idLabel")

    // Phone candidates: a run of digits, spaces, dots or dashes long enough to be a phone number:
    // stripped of separators and matched against the same Israeli phone shapes the tracking-number
    // detector itself uses (PhoneNumberFilter), so the two stay consistent.
    private val phoneCandidate = Regex("(?<!\\d)(\\+?\\d[\\d\\-.\\s]{7,13}\\d)(?!\\d)")

    private val email = Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b")

    // Hebrew street prefix + up to 3 name words + a house number; English house number + up to 3
    // name words + a street-type suffix.
    private val hebrewAddress = Regex(
        """(?:רחוב|רח['׳]|שדרות|שד['׳]|דרך|סמטת)\s+[\p{L}'"׳\-]+(?:\s+[\p{L}'"׳\-]+){0,2}\s+\d{1,4}\b""",
    )
    private val englishAddress = Regex(
        """(?i)\b\d{1,4}\s+[A-Za-z]+(?:\s[A-Za-z]+){0,2}\s+(?:Street|St\.?|Avenue|Ave\.?|Road|Rd\.?|Boulevard|Blvd\.?|Lane|Ln\.?)\b""",
    )

    fun mask(text: String): String {
        var result = text
        result = idAfterLabel.replace(result) { m -> m.value.replace(m.groupValues[1], ID_MASK) }
        result = idBeforeLabel.replace(result) { m -> m.value.replace(m.groupValues[1], ID_MASK) }
        result = phoneCandidate.replace(result) { m ->
            val digitsOnly = m.value.filter { it.isDigit() }
            if (PhoneNumberFilter.isIsraeliPhoneNumber(digitsOnly)) PHONE_MASK else m.value
        }
        result = email.replace(result, EMAIL_MASK)
        result = hebrewAddress.replace(result, ADDRESS_MASK)
        result = englishAddress.replace(result, ADDRESS_MASK)
        return result
    }
}
