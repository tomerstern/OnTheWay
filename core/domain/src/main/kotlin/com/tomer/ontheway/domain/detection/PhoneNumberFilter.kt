package com.tomer.ontheway.domain.detection

/**
 * Suppresses Israeli phone numbers entirely so they never become a candidate - not even a LOW
 * one. A LOW candidate still produces a Suggestion the user has to approve or reject, so a phone
 * number that merely *resembles* an ambiguous carrier pattern (10-digit DHL, 9-digit local
 * courier, 12-digit FedEx, ...) is not harmless noise; it must be filtered out before a
 * [com.tomer.ontheway.domain.model.TrackingCandidate] is ever created for it.
 */
object PhoneNumberFilter {

    // Domestic mobile/VOIP: 0 + {5,7} + 8 digits = 10 digits total (e.g. 050-1234567, 072-1234567).
    private val domesticMobileOrVoip = Regex("^0[57]\\d{8}$")

    // Domestic landline: 0 + area code digit {2,3,4,8,9} + 7 digits = 9 digits total (e.g. 03-1234567).
    private val domesticLandline = Regex("^0[23489]\\d{7}$")

    // International, no leading '+' (stripped by tokenization): 972 + mobile/VOIP prefix + 8 digits = 12 digits.
    private val internationalMobileOrVoip = Regex("^972[57]\\d{8}$")

    // International landline: 972 + area code digit + 7 digits = 11 digits.
    private val internationalLandline = Regex("^972[23489]\\d{7}$")

    /** [normalizedToken] is digits-only or already stripped of '+'/dashes, as produced by the detector's tokenizer. */
    fun isIsraeliPhoneNumber(normalizedToken: String): Boolean {
        if (!normalizedToken.all { it.isDigit() }) return false
        return domesticMobileOrVoip.matches(normalizedToken) ||
            domesticLandline.matches(normalizedToken) ||
            internationalMobileOrVoip.matches(normalizedToken) ||
            internationalLandline.matches(normalizedToken)
    }

    // Keywords long/specific enough to match as plain substrings without false-triggering on
    // unrelated words.
    private val contextSubstrings = listOf("טלפון", "נייד", "phone", "mobile")

    // "tel" alone is too short/common (hotel, intel, cartel, ...) for substring matching - require
    // it not be glued to other Latin letters on either side.
    private val telWordBoundary = Regex("(?i)(?<![a-zA-Z])tel(?![a-zA-Z])")

    fun containsPhoneContext(window: String): Boolean {
        val lower = window.lowercase()
        if (contextSubstrings.any { lower.contains(it.lowercase()) }) return true
        return telWordBoundary.containsMatchIn(window)
    }
}
