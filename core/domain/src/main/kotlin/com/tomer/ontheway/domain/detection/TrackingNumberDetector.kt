package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.TrackingCandidate

/** Extracts tracking-number candidates from an email (SPEC.md section 5). */
interface TrackingNumberDetector {
    fun detect(email: EmailMessage): List<TrackingCandidate>
}
