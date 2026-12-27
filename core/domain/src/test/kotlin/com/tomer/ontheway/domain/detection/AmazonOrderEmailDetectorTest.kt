package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

/**
 * Fixtures below are anonymized real Amazon emails (order numbers/shipment ids replaced, see
 * test-emails/) - a "Shipped" email using Amazon's current progress-tracker URL template, plus
 * "out for delivery" and "Delivered" emails using the older shiptrack/view.html template, to cover
 * both real parameter-name styles AmazonOrderEmailDetector has to handle.
 */
class AmazonOrderEmailDetectorTest {

    @Test
    fun `detects a shipped email with the current progress-tracker URL`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 2 items: 3D Printing Supplies",
            bodyPlainText = """
                Your package is on the way!
                Arriving December 2
                Order #
                111-1234567-1234567
                Track package
                https://www.amazon.com/progress-tracker/package?_encoding=UTF8&orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123&vt=NOTIFICATIONS&ref_=p_btn_fed_track_package
            """.trimIndent(),
        )
        val match = AmazonOrderEmailDetector.detect(email)
        assertThat(match).isNotNull()
        assertThat(match!!.orderId).isEqualTo("111-1234567-1234567")
        assertThat(match.shipmentId).isEqualTo("ShipID123")
        assertThat(match.packageIndex).isEqualTo(0)
        assertThat(match.normalizedStatus).isEqualTo(NormalizedStatus.IN_TRANSIT)
    }

    @Test
    fun `detects an out-for-delivery email with the legacy shiptrack URL`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Your Amazon package is out for delivery and will arrive by this evening.",
            bodyPlainText = """
                Hi there,

                Your Amazon package is out for delivery and will arrive by this evening.

                Track your package:
                https://www.amazon.com/gp/css/shiptrack/view.html?ie=UTF8&orderID=111-7654321-7654321&orderingShipmentId=999888777&packageId=1&ref_=302_E_DDE
            """.trimIndent(),
        )
        val match = AmazonOrderEmailDetector.detect(email)
        assertThat(match).isNotNull()
        assertThat(match!!.orderId).isEqualTo("111-7654321-7654321")
        assertThat(match.shipmentId).isEqualTo("999888777")
        assertThat(match.packageIndex).isEqualTo(1)
        assertThat(match.normalizedStatus).isEqualTo(NormalizedStatus.OUT_FOR_DELIVERY)
    }

    @Test
    fun `detects a delivered email and prefers the new URL style when both are present`() {
        val email = testEmail(
            senderEmail = "order-update@amazon.com",
            subject = "Delivered: Your Amazon.com order #112-1111111-1111111",
            bodyPlainText = """
                Hi there,

                Your package has been delivered to reception.

                How was your delivery?
                It was great https://www.amazon.com/progress-tracker/package?_encoding=UTF8&itemId=abc123&orderId=112-1111111-1111111&packageIndex=0&shipmentId=ShipID999&ingress=email&intent=feedback_happy

                Track your package:
                https://www.amazon.com/gp/css/shiptrack/view.html?ie=UTF8&orderID=112-1111111-1111111&orderingShipmentId=ShipID999&packageId=1&ref_=pdc_pt_track

                Order info
                Order #112-1111111-1111111
            """.trimIndent(),
        )
        val match = AmazonOrderEmailDetector.detect(email)
        assertThat(match).isNotNull()
        assertThat(match!!.orderId).isEqualTo("112-1111111-1111111")
        assertThat(match.shipmentId).isEqualTo("ShipID999")
        assertThat(match.normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
    }

    @Test
    fun `returns null when no order number is present`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Your package is on the way!",
        )
        assertThat(AmazonOrderEmailDetector.detect(email)).isNull()
    }

    @Test
    fun `detects a delay notice as an exception`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Delivery delay for order 111-1234567-1234567",
            bodyPlainText = "We're sorry, your package is delayed. Order # 111-1234567-1234567",
        )
        val match = AmazonOrderEmailDetector.detect(email)
        assertThat(match).isNotNull()
        assertThat(match!!.normalizedStatus).isEqualTo(NormalizedStatus.EXCEPTION)
    }

    @Test
    fun `an order confirmation opens the order before anything has shipped`() {
        val email = testEmail(
            senderEmail = "auto-confirm@amazon.com",
            subject = "Ordered: \"Desk Lamp...\"",
            bodyPlainText = "Order #\n111-1234567-1234567",
        )
        assertThat(AmazonOrderEmailDetector.detect(email)?.normalizedStatus).isEqualTo(NormalizedStatus.INFO_RECEIVED)
    }
}
