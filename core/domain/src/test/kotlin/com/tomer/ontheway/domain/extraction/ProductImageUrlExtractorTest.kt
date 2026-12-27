package com.tomer.ontheway.domain.extraction

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ProductImageUrlExtractorTest {

    @Test
    fun `picks the first img src on a known CDN`() {
        val html = """
            <img src="https://tracking.example.com/pixel.gif">
            <img src="https://ae01.alicdn.com/kf/product123.jpg" width="80">
            <img src="https://unrelated.example.com/banner.png">
        """.trimIndent()
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html))
            .isEqualTo("https://ae01.alicdn.com/kf/product123.jpg")
    }

    @Test
    fun `recognizes AliExpress's current aliexpress-media_com CDN, not just the older alicdn_com`() {
        // Real "package delivered" notification template, not a synthetic example - this domain
        // was missing entirely, which is why real-world AliExpress emails had no image at all.
        val html = """<img src="https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg" width="136">"""
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html))
            .isEqualTo("https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg")
    }

    @Test
    fun `recognizes Amazon media CDN`() {
        val html = """<img src="https://m.media-amazon.com/images/I/abc123.jpg">"""
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html))
            .isEqualTo("https://m.media-amazon.com/images/I/abc123.jpg")
    }

    @Test
    fun `prefers a roughly-square product photo over an earlier wide banner on the same CDN`() {
        // Real template shape (verified against an actual "package delivered" email, not
        // assumed): the brand logo - a thin wide strip, served from the same CDN - appears
        // *before* the actual product photo in document order. Trying to spot a "productImage"-
        // labeled wrapper nearby doesn't reliably distinguish them (that class name turned out to
        // be reused elsewhere in the real template too) - dimensions are the only signal that
        // actually tells them apart: the logo is ~360x86 or smaller, the product photo ~136x136.
        val html = """
            <img alt="AliExpress" height="auto" src="https://ae-pic-a1.aliexpress-media.com/kf/banner123/360x86.png">
            <img src="https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg" style="width: 136px; height: 136px;" width="136">
        """.trimIndent()
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html))
            .isEqualTo("https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg")
    }

    @Test
    fun `excludes a 1px-tall spacer image even if it's on a known CDN`() {
        val html = """
            <img src="https://ae-pic-a1.aliexpress-media.com/kf/spacer/200x1.png">
            <img src="https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg" style="width: 136px; height: 136px;">
        """.trimIndent()
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html))
            .isEqualTo("https://ae-pic-a1.aliexpress-media.com/kf/S25f9b84b01d646b1a24cdbdc6a8f1912R.jpg")
    }

    @Test
    fun `returns null when no img points at a known CDN`() {
        val html = """<img src="https://tracking.example.com/pixel.gif">"""
        assertThat(ProductImageUrlExtractor.extractBestImageUrl(html)).isNull()
    }

    @Test
    fun `returns null for blank html`() {
        assertThat(ProductImageUrlExtractor.extractBestImageUrl("")).isNull()
    }
}
