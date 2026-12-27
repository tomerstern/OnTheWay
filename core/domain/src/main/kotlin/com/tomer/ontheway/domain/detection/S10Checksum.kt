package com.tomer.ontheway.domain.detection

/**
 * UPU S10 check-digit validation (ISO/IEC standard used for international postal tracking
 * numbers, format `LLdddddddddLL`). SPEC.md section 5.1.
 */
object S10Checksum {
    private val weights = intArrayOf(8, 6, 4, 2, 3, 5, 9, 7)

    /** [nineDigits] is the 9-digit block of an S10 code: 8 data digits followed by the check digit. */
    fun isValid(nineDigits: String): Boolean {
        if (nineDigits.length != 9 || !nineDigits.all { it.isDigit() }) return false
        val digits = nineDigits.map { it - '0' }
        val sum = digits.take(8).foldIndexed(0) { index, acc, digit -> acc + digit * weights[index] }
        val remainder = sum % 11
        val expectedCheckDigit = when (remainder) {
            1 -> 0
            0 -> 5
            else -> 11 - remainder
        }
        return expectedCheckDigit == digits[8]
    }
}
