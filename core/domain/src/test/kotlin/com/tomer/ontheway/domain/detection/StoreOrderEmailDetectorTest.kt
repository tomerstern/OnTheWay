package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

private const val ORDER = "1124000000000001"
private const val ALIEXPRESS = "transaction@notice.aliexpress.com"

class StoreOrderEmailDetectorTest {

    private fun aliExpress(subject: String, html: String = "") = testEmail(ALIEXPRESS, "AliExpress", subject = subject, bodyHtml = html)

    @Test
    fun `AliExpress order stages map to a status`() {
        val expected = mapOf(
            "order confirmed" to NormalizedStatus.INFO_RECEIVED,
            "order shipped" to NormalizedStatus.IN_TRANSIT,
            "collected by the carrier" to NormalizedStatus.IN_TRANSIT,
            "received by sorting center" to NormalizedStatus.IN_TRANSIT,
            "left warehouse" to NormalizedStatus.IN_TRANSIT,
        )
        for ((stage, status) in expected) {
            val match = StoreOrderEmailDetector.detect(aliExpress("Order $ORDER: $stage"))!!
            assertThat(match.orderNumber).isEqualTo(ORDER)
            assertThat(match.normalizedStatus).isEqualTo(status)
            assertThat(match.opensOrder).isTrue()
        }
    }

    @Test
    fun `a review request never opens an order`() {
        val match = StoreOrderEmailDetector.detect(aliExpress("Order $ORDER: how did it go?"))!!
        assertThat(match.opensOrder).isFalse()
        assertThat(match.normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
    }

    @Test
    fun `marketing and forwarded emails are not orders`() {
        assertThat(StoreOrderEmailDetector.detect(aliExpress("Your delayed delivery coupon code"))).isNull()
        assertThat(StoreOrderEmailDetector.detect(aliExpress("Fwd: Order $ORDER: order confirmed"))).isNull()
    }

    @Test
    fun `order ids are read from a package email's links, ignoring other long numbers`() {
        val email = aliExpress(
            "Package RS1234567809Y: with local carrier",
            """<a href="https://a.example/x?rowan_msg_id=2642000000000009&o_ids=1124000000000001,1124000000000002">Track</a>""",
        )
        assertThat(StoreOrderEmailDetector.referencedOrderNumbers(email)).containsExactly("1124000000000001", "1124000000000002")
    }

    @Test
    fun `an unrecognized store's parcel order is matched without a store`() {
        val email = testEmail(
            "orders@smallshop.example", "Small Shop",
            subject = "ההזמנה שלך התקבלה",
            bodyPlainText = "מספר הזמנה: 21874 שיטת משלוח: שליח עד הבית",
        )
        val match = StoreOrderEmailDetector.detect(email)!!
        assertThat(match.store).isNull()
        assertThat(match.orderNumber).isEqualTo("21874")
        assertThat(match.referenceValue).isEqualTo("ORDER:SMALLSHOP.EXAMPLE:21874")
    }

    @Test
    fun `tickets, travel and orders with no sign of shipping are ignored for unrecognized senders`() {
        fun detect(body: String) = StoreOrderEmailDetector.detect(
            testEmail("noreply@unknown.example", "Unknown", subject = "Order confirmation", bodyPlainText = body),
        )
        assertThat(detect("Order number: 55512 Your tickets are attached. Delivery address: email")).isNull()
        assertThat(detect("Order number: 55512 Hotel check-in at 15:00. Ship to: -")).isNull()
        assertThat(detect("Order number: 55512 Thank you for your subscription")).isNull()
    }

    @Test
    fun `carriers and Amazon are left to their own handling`() {
        assertThat(StoreOrderEmailDetector.detect(testEmail("auto-confirm@amazon.com", "Amazon.com", subject = "Your order is confirmed", bodyPlainText = "Order #111-1234567-1234567"))).isNull()
        assertThat(StoreOrderEmailDetector.detect(testEmail("noReply@postil.co.il", "דואר ישראל", subject = "הזמנתך נשלחה", bodyPlainText = "מספר הזמנה: 12345"))).isNull()
    }
}
