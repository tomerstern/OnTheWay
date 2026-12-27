package com.tomer.ontheway.domain.model

/**
 * A tracking number found in an email by [com.tomer.ontheway.domain.detection.TrackingNumberDetector].
 * HIGH confidence candidates are meant to be added automatically; LOW confidence ones go to
 * Suggestions (SPEC.md section 5.2). Deduplicated per email by [normalizedValue]; cross-email /
 * app-wide dedup and "never re-suggest a rejected number" are use-case concerns that live in
 * :core:data once persistence is wired up (SPEC.md phases 3+), not in this stateless detector.
 */
data class TrackingCandidate(
    val rawValue: String,
    val normalizedValue: String,
    val carrier: Carrier,
    val confidence: ConfidenceLevel,
    val matchedStore: StoreDefinition?,
    val source: DetectionSource,
    val snippet: String,
)
