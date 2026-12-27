package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.detection.TrackingPatterns.isHighConfidenceMatch
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.ConfidenceLevel
import com.tomer.ontheway.domain.model.DetectionSource
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.StoreDefinition
import com.tomer.ontheway.domain.model.TrackingCandidate
import com.tomer.ontheway.domain.privacy.PiiMasker

/**
 * Regex + heuristic tracking-number detector (SPEC.md section 5). Candidates are extracted from
 * the subject, plain-text body, tag-stripped HTML body, and tracking-link query parameters, then
 * deduplicated per email and scored: a distinctive pattern (and valid check digit, for UPU S10)
 * is high confidence on its own; an ambiguous numeric pattern needs a positive context keyword
 * next to the token *and* a recognized sender to be upgraded to high confidence, otherwise it's
 * left low confidence for manual approval. Tokens that look like Israeli phone numbers, or that
 * sit next to phone-context words, are dropped before a candidate is ever created for them - see
 * [PhoneNumberFilter] - since even a LOW candidate becomes a Suggestion the user has to act on.
 * Likewise dropped entirely (see [TrackingNoiseFilter]): a number glued to a URL query parameter
 * that isn't a recognized tracking param (e.g. "...?nodeId=201889920"), a bare all-digit number with
 * no positive tracking-context keyword nearby and no sender/carrier naming it (a ZIP+4, an order id,
 * a URL node id, a payment receipt/invoice number, ...), and any ambiguous (non-distinctive-pattern)
 * number at all from an unrecognized sender when the whole email reads as a payment receipt/invoice/
 * subscription confirmation (see [ReceiptEmailFilter]).
 */
class DefaultTrackingNumberDetector : TrackingNumberDetector {

    override fun detect(email: EmailMessage): List<TrackingCandidate> {
        val matchedStore = StoreMatcher.match(email.senderEmail, email.senderName)
        val strippedHtml = HtmlUtils.stripTags(email.bodyHtml)
        val hrefs = HtmlUtils.extractHrefs(email.bodyHtml)
        val looksLikeReceiptEmail = ReceiptEmailFilter.looksLikeReceiptEmail(email.subject, "${email.bodyPlainText}\n$strippedHtml")

        val hits = buildList {
            addAll(scanText(email.subject, DetectionSource.SUBJECT))
            addAll(scanText(email.bodyPlainText, DetectionSource.BODY_TEXT))
            addAll(scanText(strippedHtml, DetectionSource.BODY_HTML))
            addAll(scanHrefs(hrefs))
        }

        return hits
            .groupBy { it.normalizedValue }
            .mapNotNull { (normalizedValue, group) -> merge(normalizedValue, group, matchedStore, looksLikeReceiptEmail) }
    }

    private data class Hit(
        val rawValue: String,
        val normalizedValue: String,
        val pattern: CarrierPattern,
        val source: DetectionSource,
        val snippet: String,
        val hasPositiveContext: Boolean,
        val hasNegativeContext: Boolean,
        /** A known carrier explicitly named in the text around this match (e.g. "via FedEx"), if any - see [resolveCarrier]. */
        val mentionedCarrierStore: StoreDefinition?,
    )

    private fun scanText(text: String, source: DetectionSource): List<Hit> {
        if (text.isBlank()) return emptyList()
        // Also scan a dehyphenated copy to catch numbers written with dash separators
        // (e.g. "1Z-999-AA1-012-345-6784"); plain word-boundary splitting is left alone since
        // Hebrew characters already aren't part of the [A-Za-z0-9] token alphabet.
        val variants = setOf(text, text.replace("-", ""))
        val hits = mutableListOf<Hit>()
        for (variant in variants) {
            for (match in TOKEN_REGEX.findAll(variant)) {
                val normalized = match.value.uppercase()
                val pattern = TrackingPatterns.match(normalized) ?: continue
                if (PhoneNumberFilter.isIsraeliPhoneNumber(normalized)) continue
                // A number glued to a URL query param that isn't a recognized tracking param is
                // URL plumbing (a node id, an analytics id, ...), not a tracking number - this
                // catches a raw link shown as visible text, not just a structured href attribute.
                val lookback = variant.substring(maxOf(0, match.range.first - URL_PARAM_LOOKBACK_CHARS), match.range.first)
                if (TrackingNoiseFilter.isUninterestingUrlQueryParamValue(lookback)) continue
                val window = windowAround(variant, match.range)
                if (PhoneNumberFilter.containsPhoneContext(window)) continue
                hits += Hit(
                    rawValue = match.value,
                    normalizedValue = normalized,
                    pattern = pattern,
                    source = source,
                    // Masked for storage/display only - context-keyword detection above still
                    // runs against the raw window, since masking must never affect detection.
                    snippet = PiiMasker.mask(window),
                    hasPositiveContext = ContextKeywords.containsPositive(window),
                    hasNegativeContext = ContextKeywords.containsNegative(window),
                    mentionedCarrierStore = StoreMatcher.matchCarrierInText(window),
                )
            }
        }
        return hits
    }

    private fun scanHrefs(hrefs: List<String>): List<Hit> = buildList {
        for (href in hrefs) {
            for (rawValue in HrefTrackingExtractor.extractValues(href)) {
                val normalized = rawValue.uppercase()
                val pattern = TrackingPatterns.match(normalized) ?: continue
                if (PhoneNumberFilter.isIsraeliPhoneNumber(normalized)) continue
                add(
                    Hit(
                        rawValue = rawValue,
                        normalizedValue = normalized,
                        pattern = pattern,
                        source = DetectionSource.LINK_HREF,
                        snippet = PiiMasker.mask(href),
                        // the tracking-param name itself (tracking=, nums=, ...) is the strong signal
                        hasPositiveContext = true,
                        hasNegativeContext = false,
                        mentionedCarrierStore = null,
                    ),
                )
            }
        }
    }

    private fun windowAround(text: String, range: IntRange): String {
        val start = maxOf(0, range.first - WINDOW_RADIUS)
        val end = minOf(text.length, range.last + 1 + WINDOW_RADIUS)
        return text.substring(start, end)
    }

    /** Returns null (drop entirely, not even LOW) when every hit for this value is noise - see [TrackingNoiseFilter] and [ReceiptEmailFilter]. */
    private fun merge(normalizedValue: String, group: List<Hit>, matchedStore: StoreDefinition?, looksLikeReceiptEmail: Boolean): TrackingCandidate? {
        val hasAnyPositiveContext = group.any { it.hasPositiveContext }
        val pattern = group.first().pattern
        if (TrackingNoiseFilter.isBareAmbiguousDigitNoise(normalizedValue, pattern, hasAnyPositiveContext)) return null

        val hasKnownSender = matchedStore != null
        val mentionsKnownCarrier = group.any { it.mentionedCarrierStore != null }
        val hasShippingSignal = hasAnyPositiveContext || mentionsKnownCarrier
        if (TrackingNoiseFilter.isUnrecognizedLongNumericNoise(normalizedValue, pattern, hasKnownSender, hasShippingSignal)) return null
        if (!hasKnownSender && !hasShippingSignal && !pattern.distinctiveFormat && looksLikeReceiptEmail) return null

        val confidences = group.associateWith { confidenceOf(it, matchedStore) }
        val overallConfidence = if (confidences.values.any { it == ConfidenceLevel.HIGH }) {
            ConfidenceLevel.HIGH
        } else {
            ConfidenceLevel.LOW
        }
        // Prefer a hit that explains the final confidence (HIGH one, if any) as the representative.
        val representative = confidences.entries.firstOrNull { it.value == overallConfidence }?.key ?: group.first()
        return TrackingCandidate(
            rawValue = representative.rawValue,
            normalizedValue = normalizedValue,
            carrier = resolveCarrier(representative.pattern, matchedStore, group),
            confidence = overallConfidence,
            matchedStore = matchedStore,
            source = representative.source,
            snippet = representative.snippet,
        )
    }

    /**
     * A *distinctive* pattern's shape is authoritative on its own (that's what distinctive means)
     * and is never second-guessed by sender identity - this also covers [TrackingPatterns.CAINIAO_ALIEXPRESS_IL],
     * whose carrier is deliberately [Carrier.UNKNOWN] even from a confirmed Israel Post sender,
     * since Israel Post there is only the local delivery agent, not the shipment's real carrier.
     * A *non-distinctive* (bare-digit) pattern's own named-carrier guess (FedEx/DHL/Israel Post's
     * ambiguous shapes), though, is unreliable on shape alone - a sender's own confirmed carrier
     * overrides it outright (e.g. Bar Ltd's shipment numbers coincidentally match FedEx's bare
     * 12-digit format), and short of that it's only trusted when the email text itself explicitly
     * names that same carrier; otherwise it's downgraded to [Carrier.UNKNOWN] rather than shown as
     * a guess the user has to notice is wrong (SPEC.md section 5.1).
     */
    private fun resolveCarrier(pattern: CarrierPattern, matchedStore: StoreDefinition?, group: List<Hit>): Carrier {
        if (pattern.distinctiveFormat || pattern.checkDigitValidator != null) return pattern.carrier
        matchedStore?.carrier?.let { return it }
        if (pattern.carrier == Carrier.UNKNOWN) return Carrier.UNKNOWN
        val textConfirms = group.any { it.mentionedCarrierStore?.carrier == pattern.carrier }
        return if (textConfirms) pattern.carrier else Carrier.UNKNOWN
    }

    private fun confidenceOf(hit: Hit, matchedStore: StoreDefinition?): ConfidenceLevel {
        if (hit.pattern.isHighConfidenceMatch(hit.normalizedValue)) return ConfidenceLevel.HIGH
        val strongContext = hit.hasPositiveContext && !hit.hasNegativeContext
        return if (strongContext && matchedStore != null) ConfidenceLevel.HIGH else ConfidenceLevel.LOW
    }

    private companion object {
        val TOKEN_REGEX = Regex("[A-Za-z0-9]{8,34}")
        const val WINDOW_RADIUS = 40
        const val URL_PARAM_LOOKBACK_CHARS = 60
    }
}
