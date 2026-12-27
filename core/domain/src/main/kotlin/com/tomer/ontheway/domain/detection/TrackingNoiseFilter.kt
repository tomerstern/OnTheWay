package com.tomer.ontheway.domain.detection

/**
 * Shared "is this actually noise" rules, used both at detection time
 * ([DefaultTrackingNumberDetector]) and to retroactively prune already-stored suggestions
 * ([com.tomer.ontheway.domain.usecase.PruneStaleSuggestionsUseCase]) once a sender's real-world
 * emails turn out to trip them - a bare ambiguous digit string with no tracking context is noise
 * regardless of whether it was just detected or was suggested before this rule existed.
 */
object TrackingNoiseFilter {

    /**
     * A non-distinctive, purely-numeric 9-10 digit match (the only ambiguous-length patterns -
     * [TrackingPatterns.GENERIC_LOCAL_COURIER], [TrackingPatterns.DHL_NUMERIC]) is indistinguishable
     * from a URL node id, a ZIP+4, an order number, etc. without *some* positive tracking-context
     * keyword nearby - without one, it must never become even a LOW suggestion.
     */
    fun isBareAmbiguousDigitNoise(value: String, pattern: CarrierPattern, hasPositiveContext: Boolean): Boolean {
        val isBareAmbiguousDigits = !pattern.distinctiveFormat && value.length in 9..10 && value.all { it.isDigit() }
        return isBareAmbiguousDigits && !hasPositiveContext
    }

    /**
     * A bare numeric match *outside* [isBareAmbiguousDigitNoise]'s 9-10-digit range - FedEx's 12/15-digit
     * shapes, Israel Post's 13-digit domestic shape - is just as easily a receipt/invoice/order number
     * as those shorter lengths, but dropping it unconditionally the same way would also wipe out two
     * already-relied-on legitimate cases: a *recognized* store's own ambiguous order number (SPEC.md
     * 5.1 - a known sender gets the benefit of the doubt on an otherwise-ambiguous shape), and an
     * unrecognized sender's email that still names a real carrier in the text (e.g. a Bar Ltd shipment
     * naming "בר כל הארץ" with no formal tracking-context phrase nearby). So this only fires when the
     * sender is unrecognized *and* nothing in the match's own hits amounts to a real shipping signal -
     * e.g. a payment receipt/invoice number, from an unrecognized biller, with nothing shipping-related
     * said about it anywhere.
     */
    fun isUnrecognizedLongNumericNoise(
        value: String,
        pattern: CarrierPattern,
        hasKnownSender: Boolean,
        hasShippingSignal: Boolean,
    ): Boolean {
        if (hasKnownSender || hasShippingSignal) return false
        return !pattern.distinctiveFormat && value.length !in 9..10 && value.all { it.isDigit() }
    }

    /** [lookback] is the text immediately before the match (e.g. "...?nodeId="). */
    fun isUninterestingUrlQueryParamValue(lookback: String): Boolean {
        val paramName = urlParamNameAtEnd.find(lookback)?.groupValues?.get(1)?.lowercase() ?: return false
        return paramName !in HrefTrackingExtractor.interestingParamNames
    }

    private val urlParamNameAtEnd = Regex("""[?&;#]([A-Za-z_][\w\-]{0,40})=$""")
}
