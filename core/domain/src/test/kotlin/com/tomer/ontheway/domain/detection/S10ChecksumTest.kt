package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class S10ChecksumTest {

    @Test
    fun `valid check digit passes`() {
        // digits 1..8 = 12345678, computed check digit = 5 (see SPEC.md 5.1 / mod-11 algorithm)
        assertThat(S10Checksum.isValid("123456785")).isTrue()
    }

    @Test
    fun `wrong check digit fails`() {
        assertThat(S10Checksum.isValid("123456780")).isFalse()
    }

    @Test
    fun `non-digit input fails`() {
        assertThat(S10Checksum.isValid("12345678A")).isFalse()
    }

    @Test
    fun `wrong length fails`() {
        assertThat(S10Checksum.isValid("1234567")).isFalse()
        assertThat(S10Checksum.isValid("1234567890")).isFalse()
    }

    @Test
    fun `remainder zero maps to check digit five`() {
        // digits chosen so the weighted sum is a multiple of 11 (remainder 0 -> check digit 5)
        // weights 8,6,4,2,3,5,9,7 ; digits 0,0,0,0,0,0,0,0 -> sum 0 -> remainder 0 -> check 5
        assertThat(S10Checksum.isValid("000000005")).isTrue()
        assertThat(S10Checksum.isValid("000000000")).isFalse()
    }
}
