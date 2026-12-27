package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

class DeliveryStatusDetectorTest {

    @Test
    fun `an English delivery confirmation is detected`() {
        val email = testEmail(senderEmail = "shipment-tracking@amazon.com", subject = "Your package has been delivered", bodyPlainText = "Enjoy your new item!")
        assertThat(DeliveryStatusDetector.looksDelivered(email)).isTrue()
    }

    @Test
    fun `a Hebrew delivery confirmation is detected`() {
        val email = testEmail(senderEmail = "noReply@postil.co.il", subject = "החבילה נמסרה", bodyPlainText = "ההזמנה שלך נמסרה בהצלחה")
        assertThat(DeliveryStatusDetector.looksDelivered(email)).isTrue()
    }

    @Test
    fun `an in-transit email is not mistaken for a delivery confirmation`() {
        val email = testEmail(senderEmail = "transaction@notice.aliexpress.com", subject = "Your package has shipped", bodyPlainText = "Tracking number: LP00123456789012, it's on its way")
        assertThat(DeliveryStatusDetector.looksDelivered(email)).isFalse()
    }

    @Test
    fun `delivery language inside HTML markup is still detected`() {
        val email = testEmail(senderEmail = "shipment-tracking@amazon.com", subject = "Update", bodyHtml = "<p>Your order <b>was delivered</b> today.</p>")
        assertThat(DeliveryStatusDetector.looksDelivered(email)).isTrue()
    }
}
