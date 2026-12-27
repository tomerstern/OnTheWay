package com.tomer.ontheway.domain.mail

import com.tomer.ontheway.domain.model.EmailMessage

/**
 * Reads emails from a mailbox. Implemented by GmailMailSource in :core:data (SPEC.md section 3/4).
 * Shaped around the Gmail History API's incremental-sync model: callers persist [MailIdListResult.newHistoryId]
 * and pass it back next time; [MailIdListResult.historyExpired] means the caller must fall back to
 * [listRecentMessageIds].
 *
 * Listing ids, fetching lightweight metadata, and fetching a full body are three separate steps
 * (SPEC.md section 4's cost-reduction requirement): listing is cheap and returns bare ids, so the
 * caller can skip already-scanned ones *before* paying for any `messages.get` call at all; a full
 * fetch costs 3x a metadata-only one on the Gmail API, so [fetchMessageStubs] (subject/sender
 * only) lets the caller decide which of the remaining ids are worth [fetchFullMessages].
 */
interface MailSource {
    /** Full scan: used for the initial 30-day window, and as a fallback when [listMessageIdsSinceHistoryId] reports [MailIdListResult.historyExpired]. */
    suspend fun listRecentMessageIds(sinceEpochMillis: Long): MailIdListResult

    suspend fun listMessageIdsSinceHistoryId(historyId: String): MailIdListResult

    /**
     * Fetches lightweight metadata (subject, sender, received time - empty body) for each of
     * [messageIds]. Internally rate-limited/retried/concurrency-bounded, same contract as
     * [fetchFullMessages] regarding [onFetched] and partial-failure behavior.
     */
    suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit = {}): List<EmailMessage>

    /**
     * Fetches the full body for each of [messageIds] (internally rate-limited/retried/bounded -
     * callers don't need to throttle their own calls). [onFetched] is invoked as each one
     * completes, for progress reporting/incremental persistence; the final list may be shorter
     * than [messageIds] if an individual message permanently failed to fetch (logged, not
     * thrown) - a rate-limit failure that survives retries is thrown instead, since at that point
     * every other in-flight fetch is failing for the same reason and the caller should stop and
     * retry the whole batch later rather than burn through retries per message.
     */
    suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit = {}): List<EmailMessage>

    /**
     * Searches the mailbox, bounded by [sinceEpochMillis], for [terms] (e.g. a tracking number, an
     * order number) - used to backfill product details for a package whose own source email didn't
     * have them, by finding the original order/shipping email instead (SPEC.md section 5.4
     * follow-up). Callers pass a cutoff no older than
     * [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS] (1 year) -
     * a package/email older than that is out of scope for this search, not just unbounded.
     */
    suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String>

    /**
     * Searches the mailbox, bounded by [sinceEpochMillis], for messages from any of
     * [senderDomains] - a real `from:` search, unlike [searchMessageIds]'s quoted-phrase search,
     * since matching a bare sender domain as a literal phrase would miss most of a sender's actual
     * emails. Used by [com.tomer.ontheway.domain.usecase.BackfillAmazonOrdersUseCase] to find every
     * past Amazon order email, including ones from before that use case existed.
     */
    suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String>
}

data class MailIdListResult(
    val messageIds: List<String>,
    val newHistoryId: String?,
    val historyExpired: Boolean,
)
