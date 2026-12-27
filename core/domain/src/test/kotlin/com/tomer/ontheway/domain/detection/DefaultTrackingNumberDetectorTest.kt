package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.ConfidenceLevel
import com.tomer.ontheway.domain.model.DetectionSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.TrackingCandidate
import com.tomer.ontheway.domain.testEmail
import org.junit.jupiter.api.Test

/**
 * Comprehensive positive/negative coverage for SPEC.md sections 5.1-5.3: known patterns from each
 * major store/carrier in Hebrew and English, context-driven confidence upgrades and suppressions,
 * dedup, and HTML/href extraction.
 */
class DefaultTrackingNumberDetectorTest {

    private val detector: TrackingNumberDetector = DefaultTrackingNumberDetector()

    private fun List<TrackingCandidate>.single(value: String): TrackingCandidate =
        single { it.normalizedValue == value }

    // ---- Positive cases: known stores/carriers, English ----

    @Test
    fun `AliExpress email with Cainiao LP number is auto-added`() {
        val email = testEmail(
            senderEmail = "noreply@aliexpress.com",
            senderName = "AliExpress",
            subject = "Your order has shipped!",
            bodyPlainText = """
                Good news! Your package has shipped and is on its way.
                Tracking Number: LP00123456789012
                Carrier: Cainiao
                Track your package: https://track.aliexpress.com/
            """.trimIndent(),
        )
        val candidate = detector.detect(email).single("LP00123456789012")
        assertThat(candidate.carrier).isEqualTo(Carrier.CAINIAO)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.ALIEXPRESS)
    }

    @Test
    fun `Amazon email with TBA number is auto-added`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "Your Amazon.com order has shipped",
            bodyPlainText = "Your package has shipped!\nTracking ID: TBA123456789012\nTrack your package here.",
        )
        val candidate = detector.detect(email).single("TBA123456789012")
        assertThat(candidate.carrier).isEqualTo(Carrier.AMAZON_LOGISTICS)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.AMAZON)
    }

    @Test
    fun `Temu email with Yanwen number is auto-added`() {
        val email = testEmail(
            senderEmail = "no-reply@temu.com",
            senderName = "Temu",
            subject = "Your order is on its way!",
            bodyPlainText = "Tracking number: YT123456789012345\nCarrier: Yanwen Logistics",
        )
        val candidate = detector.detect(email).single("YT123456789012345")
        assertThat(candidate.carrier).isEqualTo(Carrier.YANWEN)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.TEMU)
    }

    @Test
    fun `Shein email with Cainiao CN number is auto-added`() {
        val email = testEmail(
            senderEmail = "no-reply@shein.com",
            senderName = "SHEIN",
            subject = "Shipped: Your SHEIN order is on the way",
            bodyPlainText = "Tracking Number: CN1234567890199, track your order:",
        )
        val candidate = detector.detect(email).single("CN1234567890199")
        assertThat(candidate.carrier).isEqualTo(Carrier.CAINIAO)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.SHEIN)
    }

    @Test
    fun `iHerb email with UPS number is auto-added`() {
        val email = testEmail(
            senderEmail = "noreply@iherb.com",
            senderName = "iHerb",
            subject = "Your iHerb order has shipped",
            bodyPlainText = "Tracking Number: 1Z999AA10123456784 via UPS",
        )
        val candidate = detector.detect(email).single("1Z999AA10123456784")
        assertThat(candidate.carrier).isEqualTo(Carrier.UPS)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.IHERB)
    }

    @Test
    fun `eBay email with USPS number is auto-added`() {
        val uspsNumber = "92" + "0".repeat(20)
        val email = testEmail(
            senderEmail = "ebay@ebay.com",
            senderName = "eBay",
            subject = "Your item has shipped",
            bodyPlainText = "Tracking number: $uspsNumber (USPS)",
        )
        val candidate = detector.detect(email).single(uspsNumber)
        assertThat(candidate.carrier).isEqualTo(Carrier.USPS)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.EBAY)
    }

    @Test
    fun `UPS carrier email with its own tracking number is auto-added`() {
        val email = testEmail(
            senderEmail = "auto-notify@ups.com",
            senderName = "UPS",
            subject = "Your package is on its way",
            bodyPlainText = "Tracking Number: 1Z999AA10123456784",
        )
        val candidate = detector.detect(email).single("1Z999AA10123456784")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.UPS)
    }

    @Test
    fun `DHL email with eCommerce JJD number is auto-added`() {
        val email = testEmail(
            senderEmail = "noreply@dhl.com",
            senderName = "DHL",
            subject = "Your shipment has been dispatched",
            bodyPlainText = "Waybill: JJD123456789012345",
        )
        val candidate = detector.detect(email).single("JJD123456789012345")
        assertThat(candidate.carrier).isEqualTo(Carrier.DHL)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.DHL)
    }

    @Test
    fun `FedEx email with ambiguous 12-digit number is upgraded by context and sender`() {
        val email = testEmail(
            senderEmail = "tracking@fedex.com",
            senderName = "FedEx",
            subject = "Your package has shipped",
            bodyPlainText = "Tracking number: 123456789012",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.carrier).isEqualTo(Carrier.FEDEX)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.FEDEX)
    }

    // ---- Positive cases: Hebrew ----

    @Test
    fun `AliExpress Hebrew email with Cainiao CN number is auto-added`() {
        val email = testEmail(
            senderEmail = "noreply@aliexpress.com",
            senderName = "אאלי אקספרס",
            subject = "המשלוח שלך נשלח!",
            bodyPlainText = "מספר מעקב: CN1234567890123\nהחבילה בדרך אליך, ניתן לעקוב אחרי המשלוח בקישור הבא",
        )
        val candidate = detector.detect(email).single("CN1234567890123")
        assertThat(candidate.carrier).isEqualTo(Carrier.CAINIAO)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.ALIEXPRESS)
    }

    @Test
    fun `Temu Hebrew email with Cainiao LP number is auto-added`() {
        val email = testEmail(
            senderEmail = "no-reply@temu.com",
            senderName = "טמו",
            subject = "ההזמנה שלך יצאה למשלוח",
            bodyPlainText = "מספר מעקב: LP00123456789099\nהחבילה בדרך אליך",
        )
        val candidate = detector.detect(email).single("LP00123456789099")
        assertThat(candidate.carrier).isEqualTo(Carrier.CAINIAO)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.TEMU)
    }

    @Test
    fun `Shein Hebrew email with Yanwen number is auto-added`() {
        val email = testEmail(
            senderEmail = "no-reply@shein.com",
            senderName = "שיין",
            subject = "ההזמנה שלך נשלחה",
            bodyPlainText = "מספר מעקב: YT987654321098765",
        )
        val candidate = detector.detect(email).single("YT987654321098765")
        assertThat(candidate.carrier).isEqualTo(Carrier.YANWEN)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.SHEIN)
    }

    @Test
    fun `KSP Hebrew email with valid Israel Post S10 number is auto-added`() {
        val email = testEmail(
            senderEmail = "service@ksp.co.il",
            senderName = "KSP",
            subject = "ההזמנה שלך נשלחה",
            bodyPlainText = "מספר מעקב דואר ישראל: RR123456785IL, ניתן לעקוב במעקב חבילות דואר ישראל",
        )
        val candidate = detector.detect(email).single("RR123456785IL")
        assertThat(candidate.carrier).isEqualTo(Carrier.UPU_POST)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.KSP)
    }

    @Test
    fun `Israel Post Hebrew email with ambiguous domestic number is upgraded by context and sender`() {
        val email = testEmail(
            senderEmail = "info@israelpost.co.il",
            senderName = "דואר ישראל",
            subject = "עדכון משלוח - דואר ישראל",
            bodyPlainText = "מספר מעקב: 1234567890123, החבילה שלך בדרך",
        )
        val candidate = detector.detect(email).single("1234567890123")
        assertThat(candidate.carrier).isEqualTo(Carrier.ISRAEL_POST)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.ISRAEL_POST)
    }

    @Test
    fun `Cheetah Hebrew local courier number is upgraded by context and sender`() {
        val email = testEmail(
            senderEmail = "info@cheetah.co.il",
            senderName = "Cheetah",
            subject = "השליח בדרך אליך",
            bodyPlainText = "מספר מעקב: 123456789",
        )
        val candidate = detector.detect(email).single("123456789")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.CHEETAH)
    }

    @Test
    fun `HFD Hebrew local courier number is upgraded by context and sender`() {
        val email = testEmail(
            senderEmail = "service@hfd.co.il",
            senderName = "HFD",
            subject = "החבילה שלך אצל השליח",
            bodyPlainText = "מספר מעקב משלוח: 987654321",
        )
        val candidate = detector.detect(email).single("987654321")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.HFD)
    }

    @Test
    fun `Bar Ltd Hebrew local courier email with an ambiguous 12-digit number is attributed to Bar Ltd, not guessed as FedEx`() {
        // Anonymized from a real "בר הפצה" (Bar Ltd / "בר כל הארץ") delivery email: the 12-digit
        // shipment number only matches FEDEX_12's bare-digit shape by coincidence (that pattern has
        // no distinctive prefix), and the sender is not FedEx - matchedStore must resolve to Bar
        // Ltd from the sender domain so the UI shows the real courier instead of guessing FedEx.
        val email = testEmail(
            senderEmail = "doNotReply@bar-ltd.co.il",
            senderName = "בר הפצה",
            subject = "משלוח 123456789012 באמצעות חברת השליחויות בר כל הארץ",
            bodyPlainText = "שליח מבקש לבצע היום משלוח 123456789012 מ Amazon. למעקב עדכון או יצירת קשר.",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.BAR_LTD)
        assertThat(candidate.carrier).isEqualTo(Carrier.BAR_LTD)
    }

    @Test
    fun `a bare 12-digit number with no sender or text confirmation never guesses FedEx`() {
        // Same bare-digit shape as FedEx's pattern, but from an unrelated, unrecognized sender with
        // no carrier named anywhere in the email - must stay Carrier.UNKNOWN, not FEDEX, since a
        // pattern match alone is not a real carrier identification (SPEC.md section 5.1). A real
        // shipping-context phrase is included so the candidate survives the unrecognized-sender noise
        // rule at all (TrackingNoiseFilter.isUnrecognizedLongNumericNoise) - without one, this exact
        // shape/sender combination is now dropped entirely instead, see the test below.
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Order Confirmation",
            bodyPlainText = "Thank you for your order! Your tracking number is 123456789012.",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.carrier).isEqualTo(Carrier.UNKNOWN)
    }

    @Test
    fun `a bare 12-digit number is attributed to FedEx when the email text names FedEx even without a fedex-com sender`() {
        // A store's own shipping-confirmation email can legitimately say "shipped via FedEx" even
        // though the email itself comes from the store's domain, not fedex.com - the carrier name
        // in the text is still a real confirmation, not a guess.
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Your order has shipped",
            bodyPlainText = "Your order shipped via FedEx. Tracking number: 123456789012.",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.carrier).isEqualTo(Carrier.FEDEX)
    }

    // ---- AliExpress/Cainiao-to-Israel shaped numbers (2 letters + 10 digits + 1 letter) -------
    // Anonymized from real AliExpress/Israel Post delivery emails: the original messages used
    // this exact 13-char shape, which UPU S10 (2 letters + 9 digits + 2 letters) does not cover.
    // Carrier is intentionally UNKNOWN - this shape doesn't identify a specific carrier, that's
    // left to the tracking provider's auto-detect (SPEC.md section 7).

    @Test
    fun `AliExpress delivered email with AliExpress-Cainiao-shaped number is auto-added`() {
        val email = testEmail(
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Package RS9876543210Q has been delivered",
            bodyHtml = """
                <p>Hi there, Your package RS9876543210Q has been successfully delivered!
                Package details: Phone Case x1. Ship to 1 Herzl St, Apt 4, Tel Aviv,
                Dana Cohen (+972) 0501234567.</p>
            """.trimIndent(),
        )
        val candidates = detector.detect(email)
        val tracking = candidates.single("RS9876543210Q")
        assertThat(tracking.carrier).isEqualTo(Carrier.UNKNOWN)
        assertThat(tracking.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(tracking.matchedStore).isEqualTo(KnownStores.ALIEXPRESS)
        // the phone number in the shipping address looks like an ambiguous 10-digit DHL-shaped
        // token, but it's a domestic Israeli mobile number and must never become a candidate at all.
        assertThat(candidates.map { it.normalizedValue }).doesNotContain("0501234567")
    }

    @Test
    fun `Israel Post Hebrew in-transit email with AliExpress-Cainiao-shaped number is auto-added`() {
        val email = testEmail(
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            subject = "הודעה על משלוח שמספרו RU1122334455W",
            bodyPlainText = "שלום, משלוח מ- Amazon מספר RU1122334455W בדרכו לארץ וצפוי להימסר בימים הקרובים.",
        )
        val candidate = detector.detect(email).single("RU1122334455W")
        assertThat(candidate.carrier).isEqualTo(Carrier.UNKNOWN)
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isEqualTo(KnownStores.ISRAEL_POST)
    }

    @Test
    fun `tracking number is extracted from barcode and itemcode href parameters`() {
        val email = testEmail(
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            subject = "הודעה על משלוח",
            bodyHtml = """
                <a href="https://israelpost.co.il/setaddress?barcode=RU1122334455W&phone=0501234567">update address</a>
                <a href="https://doar.israelpost.co.il/deliverytracking?itemcode=RU1122334455W">track</a>
            """.trimIndent(),
        )
        val candidates = detector.detect(email)
        val tracking = candidates.single("RU1122334455W")
        assertThat(tracking.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(tracking.source).isEqualTo(DetectionSource.LINK_HREF)
    }

    @Test
    fun `Amazon shipped-items email with no exposed carrier tracking number produces no high-confidence candidate`() {
        // Amazon's own "shipped" notification often exposes only an internal order/shipment id,
        // not a carrier tracking number - the detector should not invent one.
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "Shipped 2 items: 3D Printing Supplies",
            bodyPlainText = """
                Your Black Friday Deals package is on the way!
                Order # 111-1234567-1234567
                Track package https://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567
                Total 15.300000000000004 USD
            """.trimIndent(),
        )
        val candidates = detector.detect(email)
        assertThat(candidates.none { it.confidence == ConfidenceLevel.HIGH }).isTrue()
    }

    // ---- Negative cases: context that should keep a candidate at LOW confidence ----

    @Test
    fun `order number from unknown sender is never a candidate`() {
        // Previously this stayed a LOW-confidence suggestion; per the "bare digit-only number with no
        // shipping context is never suggested" rule, an unrecognized sender's plain order number (no
        // carrier name, no tracking/מספר מעקב/משלוח wording anywhere) is now dropped entirely.
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Order Confirmation",
            bodyPlainText = "Thank you for your order! Order number: 123456789012.",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    // ---- URL plumbing and address/footer noise: must never become even a LOW suggestion -------

    @Test
    fun `a number glued to an uninteresting URL query parameter is never a candidate`() {
        // Real example from an Amazon order-history link - "nodeId" isn't a tracking parameter.
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "Your order",
            bodyPlainText = "View your order: https://www.amazon.com/gp/css/summary/edit.html?ie=UTF8&nodeId=201889920&orderID=123",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a DHL-shaped number glued to an uninteresting URL query parameter is never a candidate`() {
        // Real example - "node" isn't a tracking parameter either, even though the 10-digit shape matches DHL's pattern.
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "Your order",
            bodyPlainText = "Carrier details: https://track.example.com/status?node=5856181011&locale=en",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a bare 9-digit number with no tracking context, like a ZIP+4 in an address, is never a candidate`() {
        // Real example - a Seattle ZIP+4 inside a P_O_ Box address line, no tracking context anywhere nearby.
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "Your invoice",
            bodyPlainText = "Ship to: P.O. Box 8226, Seattle, WA 981081226",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a bare 9-10 digit number is still suggested at low confidence when real tracking context is nearby`() {
        // Confirms the noise rule only excludes the no-context case, not every bare 9-10 digit number.
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Shipping notice",
            bodyPlainText = "Your tracking number is 201889920.",
        )
        val candidates = detector.detect(email)
        assertThat(candidates.single("201889920").confidence).isEqualTo(ConfidenceLevel.LOW)
    }

    // ---- Phone numbers: must never become a candidate, not even a low-confidence one ----------

    @Test
    fun `Israeli mobile number is never a candidate even without a phone label nearby`() {
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "Our support desk is reachable at 0512345678 on weekdays.",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `Israeli landline number labeled as a phone is never a candidate`() {
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "Phone number: 031234567",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `international Israeli mobile number without the leading plus is never a candidate`() {
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "נייד: 972501234567",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `an ambiguous number next to a phone context word is suppressed even though it is not phone-shaped`() {
        // 123456789012 is a FedEx-12-shaped candidate on its own, but sits right next to "Phone" here.
        val email = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "Reference 123456789012. Phone: 0501234567",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `tel as a whole word suppresses a nearby candidate but hotel does not`() {
        val suppressed = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "Tel: 123456789012",
        )
        assertThat(detector.detect(suppressed)).isEmpty()

        // "hotel" must not trip the "tel" phone-context suppression - but a bare 12-digit number
        // still needs its own real shipping-context phrase nearby to survive the unrecognized-sender
        // noise rule (TrackingNoiseFilter.isUnrecognizedLongNumericNoise), hence "tracking number" here.
        val notSuppressed = testEmail(
            senderEmail = "shop@example.com",
            senderName = "Example Shop",
            subject = "Contact us",
            bodyPlainText = "Your tracking number is 123456789012, needed for your hotel booking confirmation.",
        )
        assertThat(notSuppressed.let { detector.detect(it) }.single("123456789012").confidence)
            .isEqualTo(ConfidenceLevel.LOW)
    }

    @Test
    fun `known sender alone does not upgrade a number explicitly labeled as an order number`() {
        val email = testEmail(
            senderEmail = "shop@aliexpress.com",
            senderName = "AliExpress",
            subject = "Order Confirmation",
            bodyPlainText = "Order number: 123456789012",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.LOW)
    }

    @Test
    fun `coupon code in Hebrew from unknown sender is never a candidate`() {
        // A bare 9-digit number labeled only as a coupon code has no *tracking* context nearby -
        // per the noise rule this is now dropped entirely rather than left as a LOW suggestion.
        val email = testEmail(
            senderEmail = "shop@random-store.example",
            senderName = "חנות",
            subject = "קוד קופון חדש בשבילך",
            bodyPlainText = "קוד קופון: 123456789",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `invoice number from unknown sender is never a candidate`() {
        // Previously this stayed a LOW-confidence suggestion; per the user-reported false-positive
        // class (an Anthropic subscription receipt wrongly suggested as a shipment, same family as
        // an earlier Bar Ltd/FedEx-shape false positive), a bare ambiguous number from an
        // unrecognized sender with no shipping signal anywhere is now dropped entirely, regardless
        // of its digit length - see TrackingNoiseFilter.isUnrecognizedLongNumericNoise.
        val email = testEmail(
            senderEmail = "billing@random-store.example",
            senderName = "Random Store",
            subject = "Your Invoice",
            bodyPlainText = "Invoice Number: 123456789012345",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    // ---- Payment receipts / invoices / subscription confirmations: never a candidate ------------

    @Test
    fun `an Anthropic-style subscription receipt number is never a candidate`() {
        // Anonymized from the real false suggestion reported for 213970840561 (source "לא ידוע" -
        // unrecognized sender): a Claude subscription payment receipt whose receipt number happens
        // to match FedEx's bare 12-digit shape.
        val email = testEmail(
            senderEmail = "billing@anthropic.com",
            senderName = "Anthropic",
            subject = "Your receipt from Anthropic",
            bodyPlainText = """
                Receipt from Anthropic, PBC
                Receipt number 213970840561
                Amount charged ${'$'}20.00
                Your Claude Pro subscription has been renewed.
            """.trimIndent(),
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a Stripe payment confirmation receipt number is never a candidate`() {
        val email = testEmail(
            senderEmail = "receipts@stripe.com",
            senderName = "Stripe",
            subject = "Your payment receipt",
            bodyPlainText = "Payment confirmation\nReceipt #874512369045\nAmount charged: $49.00\nPayment method: Visa ...4242",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a Paddle invoice number is never a candidate`() {
        val email = testEmail(
            senderEmail = "noreply@paddle.com",
            senderName = "Paddle.com",
            subject = "Invoice for your recent purchase",
            bodyPlainText = "Tax invoice\nInvoice number: 551239087612\nTotal paid: $15.00",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a PayPal payment confirmation is never a candidate`() {
        val email = testEmail(
            senderEmail = "service@paypal.com",
            senderName = "PayPal",
            subject = "You sent a payment",
            bodyPlainText = "Payment confirmation\nTransaction ID: 905123487621\nYou sent a payment of $9.99.",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `an app store subscription receipt in Hebrew is never a candidate`() {
        val email = testEmail(
            senderEmail = "no_reply@email.apple.com",
            senderName = "Apple",
            subject = "הקבלה שלך מחנות האפליקציות",
            bodyPlainText = "קבלה\nמספר קבלה: 310298456712\nהמנוי שלך חודש אוטומטית.",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a bare digit-only number with no shipping context anywhere is never a candidate, even without a receipt-looking subject`() {
        // Covers the narrower rule on its own (point 2 of the fix): no carrier name, no
        // "tracking"/"מספר מעקב"/"משלוח" wording near it, from an unrecognized sender - even when the
        // email doesn't otherwise read as a receipt.
        val email = testEmail(
            senderEmail = "updates@random-newsletter.example",
            senderName = "Random Newsletter",
            subject = "Monthly update",
            bodyPlainText = "Reference 724103985612 for your records.",
        )
        assertThat(detector.detect(email)).isEmpty()
    }

    @Test
    fun `a receipt-looking email from a recognized store still allows its order number through at low confidence`() {
        // The recognized-sender exception (SPEC.md 5.1) must survive the new receipt/invoice rule -
        // a known store's own receipt email is not automatically noise.
        val email = testEmail(
            senderEmail = "noreply@aliexpress.com",
            senderName = "AliExpress",
            subject = "Your invoice",
            bodyPlainText = "Invoice\nOrder number: 123456789012",
        )
        val candidate = detector.detect(email).single("123456789012")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.LOW)
    }

    // ---- UPU S10 check-digit OR-logic (SPEC.md 5.2: valid pattern+checkdigit OR strong context+sender) ----

    @Test
    fun `S10 number with invalid check digit and no context or sender stays low confidence`() {
        val email = testEmail(
            senderEmail = "someone@example.com",
            senderName = "Someone",
            subject = "Shipment info",
            bodyPlainText = "Number: RR123456780CN",
        )
        val candidate = detector.detect(email).single("RR123456780CN")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.LOW)
    }

    @Test
    fun `S10 number with invalid check digit is still upgraded by strong context and known sender`() {
        val email = testEmail(
            senderEmail = "noreply@aliexpress.com",
            senderName = "AliExpress",
            subject = "Your order has shipped!",
            bodyPlainText = "Tracking Number: RR123456780CN - your package is on its way",
        )
        val candidate = detector.detect(email).single("RR123456780CN")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
    }

    @Test
    fun `S10 number with valid check digit is high confidence even with unknown sender and no context`() {
        val email = testEmail(
            senderEmail = "random@unknown-domain.example",
            senderName = "Unknown Sender",
            subject = "hi",
            bodyPlainText = "RR123456785CN",
        )
        val candidate = detector.detect(email).single("RR123456785CN")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.matchedStore).isNull()
    }

    // ---- Dedup and HTML/href extraction ----

    @Test
    fun `same tracking number in subject and body is only returned once`() {
        val email = testEmail(
            senderEmail = "shipment-tracking@amazon.com",
            senderName = "Amazon.com",
            subject = "TBA123456789012 - Your order has shipped",
            bodyPlainText = "Your package has shipped! Tracking ID: TBA123456789012",
        )
        val candidates = detector.detect(email)
        assertThat(candidates.count { it.normalizedValue == "TBA123456789012" }).isEqualTo(1)
    }

    @Test
    fun `tracking number is extracted from an href query parameter`() {
        val email = testEmail(
            senderEmail = "noreply@aliexpress.com",
            senderName = "AliExpress",
            subject = "Your order has shipped!",
            bodyHtml = """<p>Your order <b>has shipped</b>!</p>""" +
                """<a href="https://t.17track.net/en#nums=LP00123456789055">Track Package</a>""",
        )
        val candidate = detector.detect(email).single("LP00123456789055")
        assertThat(candidate.confidence).isEqualTo(ConfidenceLevel.HIGH)
        assertThat(candidate.source).isEqualTo(DetectionSource.LINK_HREF)
    }

    @Test
    fun `no candidates are produced for a plain email with no tracking-shaped tokens`() {
        val email = testEmail(
            senderEmail = "friend@example.com",
            senderName = "A Friend",
            subject = "Dinner tonight?",
            bodyPlainText = "Are we still on for dinner tonight at 8?",
        )
        assertThat(detector.detect(email)).isEmpty()
    }
}
