package com.tomer.ontheway.domain.resolver

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

class CarrierResolverTest {

    private val resolver: CarrierResolver = DefaultCarrierResolver()

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("samples")
    fun `resolves known formats`(trackingNumber: String, expected: Carrier) {
        assertThat(resolver.resolve(trackingNumber)).isEqualTo(expected)
    }

    @Test
    fun `unrecognized input resolves to UNKNOWN`() {
        assertThat(resolver.resolve("hello-world")).isEqualTo(Carrier.UNKNOWN)
        assertThat(resolver.resolve("")).isEqualTo(Carrier.UNKNOWN)
    }

    @Test
    fun `resolution is case-insensitive and trims whitespace`() {
        assertThat(resolver.resolve("  1z999aa10123456784  ")).isEqualTo(Carrier.UPS)
    }

    @Test
    fun `looksLikeTrackingNumber is true for the AliExpress-Cainiao-to-Israel shape even though its carrier is UNKNOWN`() {
        // Regression: a real device clipboard test with "RS0000000001Z" never showed a suggestion
        // because the clipboard check used `resolve(...) != UNKNOWN`, which wrongly treats every
        // carrier-UNKNOWN-by-design match (this shape, see TrackingPatterns.CAINIAO_ALIEXPRESS_IL)
        // as if the text weren't a tracking number at all.
        assertThat(resolver.looksLikeTrackingNumber("RS0000000001Z")).isTrue()
        assertThat(resolver.resolve("RS0000000001Z")).isEqualTo(Carrier.UNKNOWN)
    }

    @Test
    fun `looksLikeTrackingNumber is true for every distinctive-format carrier`() {
        assertThat(resolver.looksLikeTrackingNumber("1Z999AA10123456784")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("TBA123456789012")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("LP00123456789012")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("CN1234567890123")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("YT123456789012345")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("JJD123456789012345")).isTrue()
        assertThat(resolver.looksLikeTrackingNumber("92" + "0".repeat(20))).isTrue()
    }

    @Test
    fun `looksLikeTrackingNumber is false for ambiguous bare-digit shapes with no corroborating context`() {
        // These match a pattern (so `resolve` won't throw), but are not distinctive enough to
        // surface as a clipboard suggestion with zero surrounding context to corroborate them.
        assertThat(resolver.looksLikeTrackingNumber("1234567890")).isFalse() // DHL_NUMERIC
        assertThat(resolver.looksLikeTrackingNumber("123456789012")).isFalse() // FEDEX_12
        assertThat(resolver.looksLikeTrackingNumber("123456789012345")).isFalse() // FEDEX_15
        assertThat(resolver.looksLikeTrackingNumber("1234567890123")).isFalse() // ISRAEL_POST_DOMESTIC
        assertThat(resolver.looksLikeTrackingNumber("123456789")).isFalse() // GENERIC_LOCAL_COURIER
    }

    @Test
    fun `looksLikeTrackingNumber is false for unrecognized text`() {
        assertThat(resolver.looksLikeTrackingNumber("hello-world")).isFalse()
        assertThat(resolver.looksLikeTrackingNumber("")).isFalse()
    }

    companion object {
        @JvmStatic
        fun samples(): Stream<Arguments> = Stream.of(
            // AliExpress/Cainiao-to-Israel shape - carrier deliberately UNKNOWN, left to provider auto-detect.
            Arguments.of("RS9876543210Q", Carrier.UNKNOWN),
            Arguments.of("1Z999AA10123456784", Carrier.UPS),
            Arguments.of("TBA123456789012", Carrier.AMAZON_LOGISTICS),
            Arguments.of("LP00123456789012", Carrier.CAINIAO),
            Arguments.of("CN1234567890123", Carrier.CAINIAO),
            Arguments.of("YT123456789012345", Carrier.YANWEN),
            Arguments.of("JJD123456789012345", Carrier.DHL),
            Arguments.of("1234567890", Carrier.DHL),
            Arguments.of("123456789012", Carrier.FEDEX),
            Arguments.of("123456789012345", Carrier.FEDEX),
            Arguments.of("92" + "0".repeat(20), Carrier.USPS),
            Arguments.of("1234567890123", Carrier.ISRAEL_POST),
            Arguments.of("123456789", Carrier.UNKNOWN),
            Arguments.of("RR123456785CN", Carrier.UPU_POST),
        )
    }
}
