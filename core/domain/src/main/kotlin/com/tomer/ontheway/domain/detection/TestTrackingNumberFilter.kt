package com.tomer.ontheway.domain.detection

/**
 * Flags an obviously hand-typed placeholder tracking number (e.g. "RS0000000001Z") so
 * [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] never registers it with a real
 * tracking provider - a real carrier-issued tracking number's numeric payload is, for practical
 * purposes, random across its full digit range; a tiny numeric value, a payload made of a single
 * repeated digit, a keyboard-sequential run (e.g. "1234567890"), or a short repeating pattern
 * (e.g. "121212121212") is for all practical purposes never real and would otherwise just waste
 * provider quota and return NOT_FOUND forever. This is also this project's own standing rule for
 * manual on-device testing (see CLAUDE.md "Testing with real tracking providers"): any ad hoc
 * tracking number typed in to test a flow must pass [looksLikeTestValue], or it will actually
 * consume real, often non-renewing provider quota - as happened with a manually-typed
 * "RS1234567890Y" before this sequential-digit rule existed.
 */
object TestTrackingNumberFilter {
    private const val SMALL_VALUE_THRESHOLD = 1_000_000L
    private const val MIN_SEQUENTIAL_RUN_LENGTH = 4
    private val REPEATING_PATTERN_PERIODS = 2..3

    fun looksLikeTestValue(trackingNumber: String): Boolean {
        val digits = trackingNumber.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        if (digits.toSet().size == 1) return true
        if (isSequentialRun(digits)) return true
        if (isShortRepeatingPattern(digits)) return true
        val numericValue = digits.trimStart('0').ifEmpty { "0" }.toLongOrNull() ?: return false
        return numericValue < SMALL_VALUE_THRESHOLD
    }

    /** True if every digit is exactly one more (mod 10) than the previous, or exactly one less (mod 10) - covers both "0123456789"/"1234567890" (ascending, wrapping 9->0) and "9876543210" (descending). Only meaningful from [MIN_SEQUENTIAL_RUN_LENGTH] digits up, so a short, incidentally-sequential substring of a real tracking number isn't swept up. */
    private fun isSequentialRun(digits: String): Boolean {
        if (digits.length < MIN_SEQUENTIAL_RUN_LENGTH) return false
        val deltas = digits.zipWithNext { a, b -> (b - a + 10) % 10 }
        return deltas.all { it == 1 } || deltas.all { it == 9 }
    }

    /** True if the whole digit string is just a short (2-3 digit) block repeated end to end, e.g. "121212121212" or "123123123123". A period of 1 (all one digit) is already covered separately above. */
    private fun isShortRepeatingPattern(digits: String): Boolean {
        if (digits.length < MIN_SEQUENTIAL_RUN_LENGTH) return false
        return REPEATING_PATTERN_PERIODS.any { period ->
            if (digits.length % period != 0) return@any false
            val block = digits.take(period)
            digits.chunked(period).all { it == block }
        }
    }
}
