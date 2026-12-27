package com.tomer.ontheway.domain.extraction

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

class GenericProductDetailsExtractorTest {

    @Test
    fun `finds a labeled product name in English`() {
        val email = testEmail(
            senderEmail = "shop@random-store.example",
            bodyPlainText = "Your order has shipped. Product: Wireless Charger. Thanks for shopping with us.",
        )
        assertThat(GenericProductDetailsExtractor.extract(email).productName).isEqualTo("Wireless Charger")
    }

    @Test
    fun `finds a labeled product name in Hebrew`() {
        val email = testEmail(
            senderEmail = "shop@random-store.example",
            bodyPlainText = "ההזמנה שלך נשלחה. מוצר: מטען אלחוטי",
        )
        assertThat(GenericProductDetailsExtractor.extract(email).productName).isEqualTo("מטען אלחוטי")
    }

    @Test
    fun `finds an order number label`() {
        val email = testEmail(
            senderEmail = "shop@random-store.example",
            bodyPlainText = "Order Number: AB-123456",
        )
        assertThat(GenericProductDetailsExtractor.extract(email).orderNumber).isEqualTo("AB-123456")
    }

    @Test
    fun `returns null fields when nothing matches`() {
        val email = testEmail(senderEmail = "shop@random-store.example", bodyPlainText = "Thanks for your order!")
        val details = GenericProductDetailsExtractor.extract(email)
        assertThat(details.productName).isNull()
        assertThat(details.orderNumber).isNull()
        assertThat(details.imageUrl).isNull()
    }
}
