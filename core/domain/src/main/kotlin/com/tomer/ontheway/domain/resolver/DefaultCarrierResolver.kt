package com.tomer.ontheway.domain.resolver

import com.tomer.ontheway.domain.detection.TrackingPatterns
import com.tomer.ontheway.domain.detection.TrackingPatterns.isHighConfidenceMatch
import com.tomer.ontheway.domain.model.Carrier

class DefaultCarrierResolver : CarrierResolver {
    override fun resolve(trackingNumber: String): Carrier {
        val normalized = trackingNumber.trim().uppercase()
        return TrackingPatterns.match(normalized)?.carrier ?: Carrier.UNKNOWN
    }

    override fun looksLikeTrackingNumber(trackingNumber: String): Boolean {
        val normalized = trackingNumber.trim().uppercase()
        val pattern = TrackingPatterns.match(normalized) ?: return false
        return pattern.isHighConfidenceMatch(normalized)
    }
}
