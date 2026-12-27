package com.tomer.ontheway.domain.model

/**
 * HIGH candidates are added automatically; LOW candidates go to Suggestions and wait for
 * explicit user approval (SPEC.md section 5.2).
 */
enum class ConfidenceLevel {
    HIGH,
    LOW,
}
