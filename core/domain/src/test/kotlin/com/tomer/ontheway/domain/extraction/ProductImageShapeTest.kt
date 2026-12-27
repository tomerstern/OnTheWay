package com.tomer.ontheway.domain.extraction

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ProductImageShapeTest {

    @Test
    fun `a roughly-square, large-enough image looks like a product photo`() {
        assertThat(ProductImageShape.looksLikeProductPhoto(136, 136)).isTrue()
        assertThat(ProductImageShape.looksLikeProductPhoto(100, 100)).isTrue()
    }

    @Test
    fun `a thin wide banner, like a real AliExpress brand logo pulled from a live email, is rejected`() {
        // The exact shape of the logo this project's enrichment once wrongly cached as a product
        // photo for several real packages (see OkHttpImageCacheRepository).
        assertThat(ProductImageShape.looksLikeProductPhoto(360, 86)).isFalse()
        assertThat(ProductImageShape.looksLikeProductPhoto(360, 32)).isFalse()
    }

    @Test
    fun `a tiny icon is rejected even if roughly square`() {
        assertThat(ProductImageShape.looksLikeProductPhoto(32, 32)).isFalse()
        assertThat(ProductImageShape.looksLikeProductPhoto(54, 54)).isFalse()
    }

    @Test
    fun `a 1px-tall spacer is rejected`() {
        assertThat(ProductImageShape.looksLikeProductPhoto(200, 1)).isFalse()
    }
}
