package com.tomer.ontheway.core.data.gmail

import kotlinx.serialization.Serializable

/** Google APIs' standard JSON error body shape, e.g. `{"error":{"code":403,"message":"...","errors":[{"reason":"..."}]}}`. */
@Serializable
data class GmailErrorResponse(
    val error: GmailErrorDetail? = null,
)

@Serializable
data class GmailErrorDetail(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null,
    val errors: List<GmailErrorItem> = emptyList(),
)

@Serializable
data class GmailErrorItem(
    val message: String? = null,
    val domain: String? = null,
    val reason: String? = null,
)

/**
 * Thrown instead of a bare [retrofit2.HttpException] so the `reason`/`message` fields from the
 * Gmail API's error body survive up to the UI instead of being swallowed as a generic
 * "HTTP 403 Forbidden". [rawBody] is kept for logging the full response.
 */
class GmailApiException(
    val httpCode: Int,
    val reason: String?,
    val apiMessage: String?,
    val rawBody: String?,
) : Exception(
    buildString {
        append("Gmail API error $httpCode")
        if (reason != null) append(" (reason=$reason)")
        if (apiMessage != null) append(": $apiMessage")
    },
) {
    /** The access token is no longer valid, usually because the user revoked access. */
    val isTokenRejected: Boolean
        get() = httpCode == 401

    /** True once retries are exhausted on a quota error - at that point every other in-flight call is failing too, so the whole batch should stop rather than burn retries per-message. */
    val isRateLimited: Boolean
        get() = httpCode == 429 || (httpCode == 403 && reason in RATE_LIMIT_REASONS)

    companion object {
        val RATE_LIMIT_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded")
    }
}
