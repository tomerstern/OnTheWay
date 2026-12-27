package com.tomer.ontheway.domain.extraction

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

class AmazonProductDetailsExtractorTest {

    @Test
    fun `extracts product description from a multi-item shipped subject`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 2 items: 3D Printing Supplies",
            bodyPlainText = "Your package is on the way! Order #\n111-1234567-1234567",
        )
        val details = AmazonProductDetailsExtractor.extract(email)
        assertThat(details.productName).isEqualTo("3D Printing Supplies")
        assertThat(details.orderNumber).isEqualTo("111-1234567-1234567")
    }

    @Test
    fun `extracts product description from a single-item shipped subject`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Your order has shipped: Wireless Mouse",
        )
        assertThat(AmazonProductDetailsExtractor.extract(email).productName).isEqualTo("Wireless Mouse")
    }

    @Test
    fun `extracts the product name from an order confirmation subject`() {
        fun name(subject: String) = AmazonProductDetailsExtractor.extract(testEmail(senderEmail = "auto-confirm@amazon.com", subject = subject)).productName
        assertThat(name("Ordered: \"Desk Lamp with...\"")).isEqualTo("Desk Lamp with...")
        assertThat(name("Ordered 2 items: Office Products")).isEqualTo("Office Products")
    }

    @Test
    fun `returns null order number when none is present`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Your package is on the way!",
        )
        assertThat(AmazonProductDetailsExtractor.extract(email).orderNumber).isNull()
    }
}
