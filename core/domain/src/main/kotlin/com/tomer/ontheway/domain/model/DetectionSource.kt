package com.tomer.ontheway.domain.model

/** Where in the email a [TrackingCandidate] was found. */
enum class DetectionSource {
    SUBJECT,
    BODY_TEXT,
    BODY_HTML,
    LINK_HREF,
}
