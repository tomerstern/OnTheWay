package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class TestTrackingNumberFilterTest {

    @Test
    fun `flags a mostly-zero placeholder value`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RS0000000001Z")).isTrue()
    }

    @Test
    fun `flags an all-zero value`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("LP0000000000CN")).isTrue()
    }

    @Test
    fun `flags a value made of one repeated digit`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RR9999999999CN")).isTrue()
    }

    @Test
    fun `flags a tiny numeric payload`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("EZ42US")).isTrue()
    }

    @Test
    fun `does not flag a real-looking large tracking number`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RU0174829413Z")).isFalse()
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("LP00123456789012")).isFalse()
    }

    @Test
    fun `does not flag a value with no digits at all`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("ABCDEF")).isFalse()
    }

    @Test
    fun `flags an ascending sequential-digit value`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RS1234567890Y")).isTrue()
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("LP0123456789CN")).isTrue()
    }

    @Test
    fun `flags a descending sequential-digit value`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RS9876543210Y")).isTrue()
    }

    @Test
    fun `flags a short repeating-pattern value`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RS121212121212Y")).isTrue()
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RS123123123123Y")).isTrue()
    }

    @Test
    fun `does not flag a short incidentally-sequential substring of a real number`() {
        assertThat(TestTrackingNumberFilter.looksLikeTestValue("RU9012345698Z")).isFalse()
    }
}
