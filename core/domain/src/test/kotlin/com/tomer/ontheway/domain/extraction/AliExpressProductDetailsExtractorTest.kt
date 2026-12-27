package com.tomer.ontheway.domain.extraction

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

class AliExpressProductDetailsExtractorTest {

    @Test
    fun `extracts the first product name from a single-item delivery email`() {
        // anonymized shape of a real AliExpress "delivered" notification
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            bodyHtml = """
                <p>Package delivered Hi there, Your package has been successfully delivered!</p>
                <p>Package details . 1-10Pcs Super Glue Set 15Ml-8Pcs x1 . .</p>
                <p>Ship to 1 Herzl St, Apt 4, Tel Aviv.</p>
            """.trimIndent(),
        )
        val details = AliExpressProductDetailsExtractor.extract(email)
        assertThat(details.productName).isEqualTo("1-10Pcs Super Glue Set 15Ml-8Pcs")
    }

    @Test
    fun `extracts only the first product name from a multi-item email`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            bodyHtml = """
                <p>Package details . Fashion Short Wallet for Women Purple x1 . .
                Cooling Gel Replacement Earpad black x1 . . .</p>
                <p>Ship to 1 Herzl St, Tel Aviv.</p>
            """.trimIndent(),
        )
        val details = AliExpressProductDetailsExtractor.extract(email)
        assertThat(details.productName).isEqualTo("Fashion Short Wallet for Women Purple")
    }

    @Test
    fun `picks up the product image from the AliExpress CDN`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            bodyHtml = """<img src="https://ae01.alicdn.com/kf/item.jpg"><p>Package details . Item x1</p>""",
        )
        assertThat(AliExpressProductDetailsExtractor.extract(email).imageUrl)
            .isEqualTo("https://ae01.alicdn.com/kf/item.jpg")
    }

    @Test
    fun `returns null product name when the body has no package details block`() {
        val email = testEmail(senderEmail = "transaction@notice.aliexpress.com", bodyHtml = "<p>hello</p>")
        assertThat(AliExpressProductDetailsExtractor.extract(email).productName).isNull()
    }
}
