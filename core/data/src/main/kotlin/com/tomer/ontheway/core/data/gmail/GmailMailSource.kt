package com.tomer.ontheway.core.data.gmail

import android.util.Log
import com.tomer.ontheway.domain.mail.MailIdListResult
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.EmailMessage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import javax.inject.Inject
import kotlin.random.Random

/**
 * [MailSource] implementation backed by the Gmail REST API (SPEC.md section 4). Full scan uses
 * `messages.list` with a date + spam/trash query; incremental scan uses `history.list`, which
 * doesn't support query filtering, so spam/trash messages are dropped after fetching their labels.
 *
 * All `messages.get` fetching (metadata or full) goes through [fetchWithConcurrency]: bounded to
 * [MAX_CONCURRENT_FETCHES] in-flight requests, paced by [GmailQuotaLimiter], and retried with
 * backoff on 429/403 rate-limit responses via [withRetry].
 */
class GmailMailSource @Inject constructor(
    private val api: GmailApiService,
    private val json: Json,
    private val quotaLimiter: GmailQuotaLimiter,
) : MailSource {

    override suspend fun listRecentMessageIds(sinceEpochMillis: Long): MailIdListResult {
        val sinceSeconds = sinceEpochMillis / 1000
        val query = "after:$sinceSeconds -in:spam -in:trash"
        return try {
            val ids = listAllMessageIds(query)
            val historyId = withRetry(COST_PROFILE) { api.getProfile() }.historyId
            MailIdListResult(messageIds = ids, newHistoryId = historyId, historyExpired = false)
        } catch (e: HttpException) {
            throw toGmailApiException(e)
        }
    }

    override suspend fun listMessageIdsSinceHistoryId(historyId: String): MailIdListResult {
        return try {
            val (ids, latestHistoryId) = listAllHistoryMessageIds(historyId)
            MailIdListResult(messageIds = ids, newHistoryId = latestHistoryId, historyExpired = false)
        } catch (e: HttpException) {
            if (e.code() == 404) {
                MailIdListResult(messageIds = emptyList(), newHistoryId = null, historyExpired = true)
            } else {
                throw toGmailApiException(e)
            }
        }
    }

    override suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String> {
        if (terms.isEmpty()) return emptyList()
        val sinceSeconds = sinceEpochMillis / 1000
        val query = terms.joinToString(separator = " OR ") { "\"${it.replace("\"", "")}\"" } + " after:$sinceSeconds -in:spam -in:trash"
        return try {
            listAllMessageIds(query)
        } catch (e: HttpException) {
            throw toGmailApiException(e)
        }
    }

    override suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String> {
        if (senderDomains.isEmpty()) return emptyList()
        val sinceSeconds = sinceEpochMillis / 1000
        val query = senderDomains.joinToString(separator = " OR ") { "from:${it.replace("\"", "")}" } + " after:$sinceSeconds -in:spam -in:trash"
        return try {
            listAllMessageIds(query)
        } catch (e: HttpException) {
            throw toGmailApiException(e)
        }
    }

    override suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> =
        fetchWithConcurrency(messageIds, format = "metadata", metadataHeaders = listOf("Subject", "From"), cost = GmailQuotaLimiter.COST_MESSAGES_GET_METADATA, onFetched = onFetched)

    override suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> =
        fetchWithConcurrency(messageIds, format = "full", metadataHeaders = emptyList(), cost = GmailQuotaLimiter.COST_MESSAGES_GET_FULL, onFetched = onFetched)

    private suspend fun fetchWithConcurrency(
        messageIds: List<String>,
        format: String,
        metadataHeaders: List<String>,
        cost: Int,
        onFetched: suspend (EmailMessage) -> Unit,
    ): List<EmailMessage> = coroutineScope {
        val semaphore = Semaphore(MAX_CONCURRENT_FETCHES)
        val resultsMutex = Mutex()
        val results = mutableListOf<EmailMessage>()

        val jobs = messageIds.map { id ->
            launch {
                semaphore.withPermit {
                    try {
                        val response = withRetry(cost) { api.getMessage(id, format = format, metadataHeaders = metadataHeaders) }
                        val mapped = GmailMessageMapper.map(response)
                        onFetched(mapped)
                        resultsMutex.withLock { results += mapped }
                    } catch (e: HttpException) {
                        val apiException = toGmailApiException(e)
                        if (apiException.isRateLimited) throw apiException
                        Log.w(LOG_TAG, "Skipping message $id after fetch failure (not retrying further): ${apiException.message}")
                    }
                }
            }
        }
        // coroutineScope's structured concurrency already rethrows a child's uncaught exception
        // (the rate-limited `throw apiException` below) once all children complete, cancelling
        // the rest - no manual propagation needed here.
        jobs.forEach { it.join() }
        results.toList()
    }

    /** Retries [block] on 429/403 rate-limit responses with backoff honoring `Retry-After`; paces every attempt via [quotaLimiter]. */
    private suspend fun <T> withRetry(cost: Int, block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            quotaLimiter.acquire(cost)
            try {
                return block()
            } catch (e: HttpException) {
                val apiException = toGmailApiException(e)
                if (!apiException.isRateLimited || attempt >= MAX_RETRIES) throw e
                val retryAfterMillis = e.response()?.headers()?.get("Retry-After")?.toLongOrNull()?.times(1000)
                val backoffMillis = retryAfterMillis ?: (BASE_BACKOFF_MILLIS shl attempt).coerceAtMost(MAX_BACKOFF_MILLIS)
                val jitterMillis = Random.nextLong(0, backoffMillis / 2 + 1)
                Log.w(LOG_TAG, "Rate-limited (attempt ${attempt + 1}/$MAX_RETRIES), backing off ${backoffMillis + jitterMillis}ms: ${apiException.message}")
                delay(backoffMillis + jitterMillis)
                attempt++
            }
        }
    }

    private fun toGmailApiException(e: HttpException): GmailApiException {
        val rawBody = try {
            e.response()?.errorBody()?.string()
        } catch (readException: Exception) {
            null
        }
        val detail = rawBody?.let { body ->
            runCatching { json.decodeFromString<GmailErrorResponse>(body) }.getOrNull()?.error
        }
        val reason = detail?.errors?.firstOrNull()?.reason ?: detail?.status
        val apiMessage = detail?.message

        Log.e(
            LOG_TAG,
            "Gmail API call failed: httpCode=${e.code()} reason=$reason message=$apiMessage\nFull response body: $rawBody",
        )

        return GmailApiException(httpCode = e.code(), reason = reason, apiMessage = apiMessage, rawBody = rawBody)
    }

    private suspend fun listAllMessageIds(query: String): List<String> {
        val ids = mutableListOf<String>()
        var pageToken: String? = null
        do {
            val page = withRetry(GmailQuotaLimiter.COST_MESSAGES_LIST) { api.listMessages(query = query, pageToken = pageToken) }
            ids += page.messages.map { it.id }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return ids
    }

    private suspend fun listAllHistoryMessageIds(startHistoryId: String): Pair<List<String>, String?> {
        val ids = linkedSetOf<String>()
        var pageToken: String? = null
        var latestHistoryId: String? = null
        do {
            val page = withRetry(GmailQuotaLimiter.COST_HISTORY_LIST) { api.listHistory(startHistoryId = startHistoryId, pageToken = pageToken) }
            page.history.forEach { record -> record.messagesAdded.forEach { ids += it.message.id } }
            page.historyId?.let { latestHistoryId = it }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return ids.toList() to latestHistoryId
    }

    private companion object {
        const val LOG_TAG = "GmailApiError"
        const val MAX_CONCURRENT_FETCHES = 4
        const val MAX_RETRIES = 5
        const val BASE_BACKOFF_MILLIS = 1_000L
        const val MAX_BACKOFF_MILLIS = 60_000L
        const val COST_PROFILE = 1
    }
}
