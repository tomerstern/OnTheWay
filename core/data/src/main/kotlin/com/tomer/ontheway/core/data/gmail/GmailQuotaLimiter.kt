package com.tomer.ontheway.core.data.gmail

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sliding-window pacer for the Gmail API's default per-user quota (6,000 units/minute). Every
 * caller must [acquire] the cost of its call *before* making it; if the trailing 60s window is
 * already near the budget, [acquire] suspends until there's room. This is in addition to (not
 * instead of) retry-with-backoff on actual 429/403 responses - it's meant to keep a large-mailbox
 * scan from bursting past the limit in the first place (SPEC.md section 4).
 *
 * Budget is set to ~70% of the real 6,000/min limit, leaving headroom for other concurrent Gmail
 * API usage (there is no way to query the live quota from the client) and for imprecision in the
 * sliding window itself.
 */
@Singleton
class GmailQuotaLimiter @Inject constructor() {
    private val mutex = Mutex()
    private val window = ArrayDeque<TimestampedCost>()

    suspend fun acquire(cost: Int) {
        while (true) {
            val waitMillis = mutex.withLock {
                val now = System.currentTimeMillis()
                while (window.isNotEmpty() && now - window.first().atMillis >= WINDOW_MILLIS) {
                    window.removeFirst()
                }
                val used = window.sumOf { it.cost }
                if (used + cost <= BUDGET_PER_WINDOW) {
                    window.addLast(TimestampedCost(now, cost))
                    0L
                } else {
                    val oldest = window.first().atMillis
                    (oldest + WINDOW_MILLIS - now).coerceAtLeast(MIN_WAIT_MILLIS)
                }
            }
            if (waitMillis <= 0L) return
            delay(waitMillis)
        }
    }

    private data class TimestampedCost(val atMillis: Long, val cost: Int)

    companion object {
        const val COST_MESSAGES_LIST = 5
        const val COST_HISTORY_LIST = 2
        const val COST_MESSAGES_GET_METADATA = 20
        const val COST_MESSAGES_GET_FULL = 60

        private const val WINDOW_MILLIS = 60_000L
        private const val BUDGET_PER_WINDOW = 4_200 // ~70% of the default 6,000 units/min/user quota
        private const val MIN_WAIT_MILLIS = 50L
    }
}
