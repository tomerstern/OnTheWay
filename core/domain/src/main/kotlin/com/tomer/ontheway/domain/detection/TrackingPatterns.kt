package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.Carrier

/**
 * One known tracking-number shape. [distinctiveFormat] means the prefix/length is unambiguous
 * enough (e.g. UPS's "1Z", Amazon's "TBA") that a pattern match alone is high confidence; plain
 * numeric formats (FedEx, generic local couriers, Israel Post domestic) are ambiguous with order
 * numbers, phone numbers etc., so they need corroborating context before being trusted
 * (SPEC.md section 5.1/5.2). [checkDigitValidator], when present, receives the full matched
 * token and must also pass for the match to count as a distinctive/high-confidence pattern.
 */
data class CarrierPattern(
    val carrier: Carrier,
    val regex: Regex,
    val distinctiveFormat: Boolean,
    val checkDigitValidator: ((String) -> Boolean)? = null,
)

/**
 * The minimum pattern set required by SPEC.md section 5.1. Extend [all] to recognize a new
 * carrier format - lengths/prefixes are kept mutually exclusive by construction so a token
 * matches at most one pattern.
 */
object TrackingPatterns {
    val UPU_S10 = CarrierPattern(
        carrier = Carrier.UPU_POST,
        regex = Regex("^[A-Z]{2}\\d{9}[A-Z]{2}$"),
        distinctiveFormat = false,
        checkDigitValidator = { token -> S10Checksum.isValid(token.substring(2, 11)) },
    )
    /**
     * Non-standard tracking-number format seen in practice on AliExpress/Cainiao shipments to
     * Israel (e.g. "RS1740283956Y", "RU0174820356Z"): verified shape is exactly 2 letters +
     * 10 digits + 1 letter, 13 chars total - one digit longer and one trailing letter shorter
     * than UPU S10, so no token can match both patterns. No check-digit scheme is known for it.
     * Carrier is deliberately left [Carrier.UNKNOWN]: this shape alone doesn't tell you which
     * carrier actually handles it (could be Cainiao, Yanwen, a regional partner, ...) - per
     * SPEC.md section 7, that's the tracking provider's auto-detect to resolve, not ours to guess.
     * Still treated as distinctive/high-confidence, since the exact shape has low collision risk.
     */
    val CAINIAO_ALIEXPRESS_IL = CarrierPattern(
        carrier = Carrier.UNKNOWN,
        regex = Regex("^[A-Z]{2}\\d{10}[A-Z]$"),
        distinctiveFormat = true,
    )
    val UPS = CarrierPattern(
        carrier = Carrier.UPS,
        regex = Regex("^1Z[0-9A-Z]{16}$"),
        distinctiveFormat = true,
    )
    val AMAZON = CarrierPattern(
        carrier = Carrier.AMAZON_LOGISTICS,
        regex = Regex("^TBA\\d{12}$"),
        distinctiveFormat = true,
    )
    val CAINIAO_LP = CarrierPattern(
        carrier = Carrier.CAINIAO,
        regex = Regex("^LP\\d{14}$"),
        distinctiveFormat = true,
    )
    val CAINIAO_CN = CarrierPattern(
        carrier = Carrier.CAINIAO,
        regex = Regex("^CN\\d{13,15}$"),
        distinctiveFormat = true,
    )
    val YANWEN = CarrierPattern(
        carrier = Carrier.YANWEN,
        regex = Regex("^YT\\d{15,18}$"),
        distinctiveFormat = true,
    )
    val DHL_ECOMMERCE = CarrierPattern(
        carrier = Carrier.DHL,
        regex = Regex("^JJD\\d{14,18}$"),
        distinctiveFormat = true,
    )
    val DHL_NUMERIC = CarrierPattern(
        carrier = Carrier.DHL,
        regex = Regex("^\\d{10}$"),
        distinctiveFormat = false,
    )
    val FEDEX_12 = CarrierPattern(
        carrier = Carrier.FEDEX,
        regex = Regex("^\\d{12}$"),
        distinctiveFormat = false,
    )
    val FEDEX_15 = CarrierPattern(
        carrier = Carrier.FEDEX,
        regex = Regex("^\\d{15}$"),
        distinctiveFormat = false,
    )
    val USPS = CarrierPattern(
        carrier = Carrier.USPS,
        regex = Regex("^(91|92|93|94|95|96)\\d{20}$"),
        distinctiveFormat = true,
    )
    val ISRAEL_POST_DOMESTIC = CarrierPattern(
        carrier = Carrier.ISRAEL_POST,
        regex = Regex("^\\d{13}$"),
        distinctiveFormat = false,
    )
    val GENERIC_LOCAL_COURIER = CarrierPattern(
        carrier = Carrier.UNKNOWN,
        regex = Regex("^\\d{9}$"),
        distinctiveFormat = false,
    )

    val all: List<CarrierPattern> = listOf(
        UPU_S10, CAINIAO_ALIEXPRESS_IL, UPS, AMAZON, CAINIAO_LP, CAINIAO_CN, YANWEN, DHL_ECOMMERCE,
        DHL_NUMERIC, FEDEX_12, FEDEX_15, USPS, ISRAEL_POST_DOMESTIC, GENERIC_LOCAL_COURIER,
    )

    /** First pattern (in declaration order) whose shape matches [normalizedToken], or null. */
    fun match(normalizedToken: String): CarrierPattern? =
        all.firstOrNull { it.regex.matches(normalizedToken) }

    /** A match counts as high-confidence-by-pattern-alone: distinctive format, and check digit (if any) passes. */
    fun CarrierPattern.isHighConfidenceMatch(token: String): Boolean {
        if (checkDigitValidator != null) return checkDigitValidator.invoke(token)
        return distinctiveFormat
    }
}
