package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

/** Phrases are grounded in real sample emails (test-emails/ - see the AliExpress and Israel Post .eml fixtures). */
class EmailStatusDetectorTest {

    @Test
    fun `an AliExpress 'arrived in your country region' email is detected as ARRIVED_IN_DESTINATION_COUNTRY`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Package RS1740296318Y: in your country/region",
            bodyPlainText = "Your package RS1740296318Y has arrived in your country/region. Track it by clicking below.",
        )
        val match = EmailStatusDetector.detect(email)
        assertThat(match?.normalizedStatus).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
    }

    @Test
    fun `an Israel Post 'arrived in the country' notice is detected as ARRIVED_IN_DESTINATION_COUNTRY`() {
        val email = testEmail(
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            subject = "הודעה על משלוח שמספרו RU0174820356Z",
            bodyPlainText = "משלוח מ- Amazon מספר RU0174820356Z הגיע לארץ ובדרכו אליך.",
        )
        val match = EmailStatusDetector.detect(email)
        assertThat(match?.normalizedStatus).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
    }

    @Test
    fun `an AliExpress 'has been delivered' email is detected as DELIVERED, taking priority over any other phrase`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Package RS1740283956Y has been delivered",
            bodyPlainText = "Your package RS1740283956Y has been successfully delivered! We hope you enjoy your new purchase!",
        )
        val match = EmailStatusDetector.detect(email)
        assertThat(match?.normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
    }

    @Test
    fun `a Hebrew out-for-delivery phrase is detected`() {
        val email = testEmail(
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            subject = "עדכון משלוח",
            bodyPlainText = "המשלוח שלך יצאה למסירה היום",
        )
        val match = EmailStatusDetector.detect(email)
        assertThat(match?.normalizedStatus).isEqualTo(NormalizedStatus.OUT_FOR_DELIVERY)
    }

    @Test
    fun `an English ready-for-pickup phrase is detected`() {
        val email = testEmail(
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            subject = "Your package is ready for pickup",
            bodyPlainText = "Your package is ready for pickup at your local branch.",
        )
        val match = EmailStatusDetector.detect(email)
        assertThat(match?.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
    }

    @Test
    fun `a plain shipping-confirmation email with none of these phrases is not matched`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Your order has shipped!",
            bodyPlainText = "Tracking Number: LP00123456789012",
        )
        assertThat(EmailStatusDetector.detect(email)).isNull()
    }
}
