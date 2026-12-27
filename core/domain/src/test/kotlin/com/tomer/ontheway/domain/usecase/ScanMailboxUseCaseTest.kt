package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.detection.DefaultTrackingNumberDetector
import com.tomer.ontheway.domain.mail.MailIdListResult
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ScanProgressRepository
import com.tomer.ontheway.domain.repository.ScannedEmailRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.repository.SyncStateRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.testEmail
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

class ScanMailboxUseCaseTest {

    @Test
    fun `initial scan creates a package for a high-confidence candidate`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Your order has shipped!",
            bodyHtml = "<p>Package details . Phone Case x1</p>",
            bodyPlainText = "Tracking Number: LP00123456789012",
        )
        val packageRepo = FakePackageRepository()
        val scannedRepo = FakeScannedEmailRepository()
        val syncRepo = FakeSyncStateRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
            scannedEmailRepository = scannedRepo,
            syncStateRepository = syncRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(result.emailsScanned).isEqualTo(1)
        val created = packageRepo.packages.single()
        assertThat(created.trackingNumbers.single().value).isEqualTo("LP00123456789012")
        assertThat(created.productName).isEqualTo("Phone Case")
        assertThat(syncRepo.historyId).isEqualTo("100")
        assertThat(scannedRepo.scanned).contains("msg-1")
    }

    @Test
    fun `low-confidence candidate becomes a pending suggestion`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "tracking@fedex.com",
            senderName = "FedEx",
            bodyPlainText = "123456789012",
        )
        val suggestionRepo = FakeSuggestionRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            suggestionRepository = suggestionRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.suggestionsCreated).isEqualTo(1)
        assertThat(suggestionRepo.suggestions.single().trackingNumberValue).isEqualTo("123456789012")
        assertThat(result.singleNewSuggestionId).isEqualTo(suggestionRepo.suggestions.single().id)
    }

    @Test
    fun `singleNewSuggestionId is null when a scan creates more than one suggestion`() = runTest {
        val email1 = testEmail(id = "msg-1", senderEmail = "tracking@fedex.com", senderName = "FedEx", bodyPlainText = "123456789012")
        val email2 = testEmail(id = "msg-2", senderEmail = "tracking@fedex.com", senderName = "FedEx", bodyPlainText = "987654321098")
        val useCase = buildUseCase(
            mailSource = FakeMailSource(
                fullScanIds = listOf(email1.id, email2.id),
                fullScanHistoryId = "100",
                fullMessagesById = mapOf(email1.id to email1, email2.id to email2),
            ),
            suggestionRepository = FakeSuggestionRepository(),
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.suggestionsCreated).isEqualTo(2)
        assertThat(result.singleNewSuggestionId).isNull()
    }

    @Test
    fun `a tracking number that already exists on a package is never added again`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            bodyPlainText = "Tracking ID: TBA123456789012",
        )
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Existing", "amazon", null, null, "msg-0", 0L, "TBA123456789012", Carrier.AMAZON_LOGISTICS)
        }
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.packagesCreated).isEqualTo(0)
        assertThat(result.trackingNumbersLinkedToExistingPackages).isEqualTo(0)
        assertThat(packageRepo.packages).hasSize(1)
    }

    @Test
    fun `a new tracking number for the same store and order number links to the existing package`() = runTest {
        val existingOrderNumber = "AB-123456"
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Phone Case", "aliexpress", existingOrderNumber, null, "msg-0", 0L, "LP00123456789012", Carrier.CAINIAO)
        }
        val handoffEmail = testEmail(
            id = "msg-1",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = "<p>Package details . Phone Case x1</p>",
            bodyPlainText = "Order Number: $existingOrderNumber. New carrier assigned: RR123456785CN",
        )
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(handoffEmail.id), fullScanHistoryId = "100", fullMessagesById = mapOf(handoffEmail.id to handoffEmail)),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.trackingNumbersLinkedToExistingPackages).isEqualTo(1)
        assertThat(result.packagesCreated).isEqualTo(0)
        assertThat(packageRepo.packages).hasSize(1)
        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value })
            .containsExactly("LP00123456789012", "RR123456785CN")
    }

    @Test
    fun `product name is left null rather than falling back to the sender or store name, and a carrier sender never becomes the store`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "noReply@postil.co.il",
            senderName = "דואר ישראל",
            subject = "הודעה על משלוח",
            bodyPlainText = "משלוח מספר RU1122334455W בדרכו אליך",
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        val created = packageRepo.packages.single()
        assertThat(created.productName).isNull()
        // Israel Post is the carrier, not the store it was bought from - storeId stays null so
        // EnrichPackageDetailsUseCase can still find the real store later.
        assertThat(created.storeId).isNull()
    }

    @Test
    fun `a second email with the same tracking number enriches the existing package instead of being skipped`() = runTest {
        // Carrier email (Israel Post) has no product details.
        val carrierEmail = testEmail(
            id = "msg-1",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "Package RS9876543210Q is on its way",
        )
        // Store email (AliExpress) has the product details, same tracking number.
        val storeEmail = testEmail(
            id = "msg-2",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            bodyHtml = "<p>Package details . Phone Case x1</p>",
            bodyPlainText = "Your package RS9876543210Q has shipped!",
        )
        val packageRepo = FakePackageRepository()
        val mailSource = FakeMailSource(
            fullScanIds = listOf(carrierEmail.id, storeEmail.id),
            fullScanHistoryId = "100",
            fullMessagesById = mapOf(carrierEmail.id to carrierEmail, storeEmail.id to storeEmail),
        )
        val useCase = buildUseCase(mailSource = mailSource, packageRepository = packageRepo)

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
        val pkg = packageRepo.packages.single()
        assertThat(pkg.productName).isEqualTo("Phone Case")
        assertThat(pkg.storeId).isEqualTo("aliexpress")
        assertThat(pkg.trackingNumbers.map { it.value }).containsExactly("RS9876543210Q")
    }

    @Test
    fun `an email-derived status change on an existing package is returned as a notifiable status change`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Phone Case", "aliexpress", null, null, "msg-0", 0L, "RS9876543210Q", Carrier.ISRAEL_POST)
        }
        val readyForPickupEmail = testEmail(
            id = "msg-1",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "Package RS9876543210Q מוכן לאיסוף בסניף הקרוב",
            receivedAtEpochMillis = 1_000L,
        )
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(readyForPickupEmail.id), fullScanHistoryId = "100", fullMessagesById = mapOf(readyForPickupEmail.id to readyForPickupEmail)),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        val pkg = packageRepo.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(result.statusChanges).hasSize(1)
        assertThat(result.statusChanges.single().packageId).isEqualTo(pkg.id)
        assertThat(result.statusChanges.single().newStatus).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
    }

    @Test
    fun `a repeated email-derived status that doesn't actually change anything produces no status change`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Phone Case", "aliexpress", null, null, "msg-0", 0L, "RS9876543210Q", Carrier.ISRAEL_POST, NormalizedStatus.READY_FOR_PICKUP)
        }
        val repeatedEmail = testEmail(
            id = "msg-1",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "Package RS9876543210Q מוכן לאיסוף בסניף הקרוב",
            receivedAtEpochMillis = 1_000L,
        )
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(repeatedEmail.id), fullScanHistoryId = "100", fullMessagesById = mapOf(repeatedEmail.id to repeatedEmail)),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.statusChanges).isEmpty()
    }

    @Test
    fun `a new tracking number co-occurring with an already-linked number in one email is linked to the same package`() = runTest {
        val packageRepo = FakePackageRepository().apply {
            create(USER_ID, "Phone Case", "aliexpress", null, null, "msg-0", 0L, "LP00123456789012", Carrier.CAINIAO)
        }
        val handoffEmail = testEmail(
            id = "msg-1",
            senderEmail = "noReply@postil.co.il",
            senderName = "Israel Post",
            bodyPlainText = "Your package LP00123456789012 has a new carrier tracking number: RR123456785CN",
        )
        val mailSource = FakeMailSource(fullScanIds = listOf(handoffEmail.id), fullScanHistoryId = "100", fullMessagesById = mapOf(handoffEmail.id to handoffEmail))
        val useCase = buildUseCase(mailSource = mailSource, packageRepository = packageRepo)

        val result = useCase.scan(USER_ID)

        assertThat(result.trackingNumbersLinkedToExistingPackages).isEqualTo(1)
        assertThat(result.packagesCreated).isEqualTo(0)
        assertThat(packageRepo.packages).hasSize(1)
        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value })
            .containsExactly("LP00123456789012", "RR123456785CN")
    }

    @Test
    fun `a rejected tracking number is never suggested again`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "tracking@fedex.com",
            senderName = "FedEx",
            bodyPlainText = "123456789012",
        )
        val suggestionRepo = FakeSuggestionRepository().apply { rejected += "123456789012" }
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            suggestionRepository = suggestionRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.suggestionsCreated).isEqualTo(0)
        assertThat(suggestionRepo.suggestions).isEmpty()
    }

    @Test
    fun `an already-scanned email is skipped entirely`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            bodyPlainText = "Tracking ID: TBA123456789012",
        )
        val packageRepo = FakePackageRepository()
        val scannedRepo = FakeScannedEmailRepository().apply { scanned += "msg-1" }
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
            scannedEmailRepository = scannedRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.emailsScanned).isEqualTo(0)
        assertThat(packageRepo.packages).isEmpty()
    }

    @Test
    fun `an expired history id falls back to a full scan`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            bodyPlainText = "Tracking ID: TBA123456789012",
        )
        val mailSource = FakeMailSource(
            fullScanIds = listOf(email.id),
            fullScanHistoryId = "200",
            incremental = MailIdListResult(emptyList(), null, historyExpired = true),
            fullMessagesById = mapOf(email.id to email),
        )
        val syncRepo = FakeSyncStateRepository().apply { historyId = "100" }
        val useCase = buildUseCase(mailSource = mailSource, syncStateRepository = syncRepo)

        val result = useCase.scan(USER_ID)

        assertThat(mailSource.fullScanCallCount).isEqualTo(1)
        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(syncRepo.historyId).isEqualTo("200")
    }

    @Test
    fun `an incremental scan does not re-fetch recent messages when the history id is still valid`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            bodyPlainText = "Tracking ID: TBA123456789012",
        )
        val mailSource = FakeMailSource(
            fullScanIds = emptyList(),
            incremental = MailIdListResult(listOf(email.id), "150", historyExpired = false),
            fullMessagesById = mapOf(email.id to email),
        )
        val syncRepo = FakeSyncStateRepository().apply { historyId = "100" }
        val useCase = buildUseCase(mailSource = mailSource, syncStateRepository = syncRepo)

        val result = useCase.scan(USER_ID)

        assertThat(mailSource.fullScanCallCount).isEqualTo(0)
        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(syncRepo.historyId).isEqualTo("150")
    }

    // ---- Cost reduction: metadata-first filtering (SPEC.md section 4) ----

    @Test
    fun `an irrelevant email from an unknown sender is skipped without ever being fully fetched`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "friend@example.com",
            senderName = "A Friend",
            subject = "Dinner tonight?",
            bodyPlainText = "Are we still on for dinner tonight at 8?",
        )
        val packageRepo = FakePackageRepository()
        val scannedRepo = FakeScannedEmailRepository()
        val mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email))
        val useCase = buildUseCase(mailSource = mailSource, packageRepository = packageRepo, scannedEmailRepository = scannedRepo)

        val result = useCase.scan(USER_ID)

        assertThat(mailSource.fetchFullMessagesCallCount).isEqualTo(0)
        assertThat(result.packagesCreated).isEqualTo(0)
        assertThat(scannedRepo.scanned).contains("msg-1")
    }

    @Test
    fun `a tracking email from an unrecognized sender is still fully fetched`() = runTest {
        // the tracking number appears in the subject, which is all a metadata-only stub has -
        // this must not be dropped just because the sender isn't a known store.
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shop@random-unknown-store.example",
            senderName = "Random Store",
            subject = "Your package RS9876543210Q has shipped!",
            bodyPlainText = "More details about your shipment.",
        )
        val mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email))
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(mailSource = mailSource, packageRepository = packageRepo)

        val result = useCase.scan(USER_ID)

        assertThat(mailSource.fetchFullMessagesCallCount).isEqualTo(1)
        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(packageRepo.packages.single().trackingNumbers.single().value).isEqualTo("RS9876543210Q")
    }

    // ---- Resumability (SPEC.md section 4) ----

    @Test
    fun `a message id pending from a previously interrupted scan is fetched directly without being re-decided`() = runTest {
        val pendingEmail = testEmail(
            id = "msg-pending",
            senderEmail = "shipment-tracking@amazon.com",
            bodyPlainText = "Tracking ID: TBA999999999999",
        )
        val progressRepo = FakeScanProgressRepository().apply { pending[USER_ID] = mutableListOf("msg-pending") }
        val mailSource = FakeMailSource(fullScanIds = emptyList(), fullScanHistoryId = "100", fullMessagesById = mapOf(pendingEmail.id to pendingEmail))
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(mailSource = mailSource, packageRepository = packageRepo, scanProgressRepository = progressRepo)

        val result = useCase.scan(USER_ID)

        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(packageRepo.packages.single().trackingNumbers.single().value).isEqualTo("TBA999999999999")
        assertThat(progressRepo.getPendingMessageIds(USER_ID)).isEmpty()
    }

    @Test
    fun `a shipping email that already reports delivery creates the package as DELIVERED without ever registering it`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "transaction@notice.aliexpress.com",
            senderName = "AliExpress",
            subject = "Your package has been delivered",
            bodyPlainText = "Tracking Number: LP00123456789012. Your package was delivered on Dec 1.",
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        val created = packageRepo.packages.single()
        assertThat(created.normalizedStatus).isEqualTo(NormalizedStatus.DELIVERED)
        assertThat(created.isRegisteredForTracking).isFalse()
    }

    @Test
    fun `progress never exceeds the total and ends exactly at it, even when a message needs a full fetch`() = runTest {
        val skipped = testEmail(id = "msg-skip", senderEmail = "friend@example.com", senderName = "A Friend", subject = "Dinner?", bodyPlainText = "Still on for 8?")
        val fetched = testEmail(id = "msg-fetch", senderEmail = "shipment-tracking@amazon.com", bodyPlainText = "Tracking ID: TBA123456789012")
        val mailSource = FakeMailSource(
            fullScanIds = listOf(skipped.id, fetched.id),
            fullScanHistoryId = "100",
            fullMessagesById = mapOf(skipped.id to skipped, fetched.id to fetched),
        )
        val useCase = buildUseCase(mailSource = mailSource)
        val progressUpdates = mutableListOf<Pair<Int, Int>>()

        useCase.scan(USER_ID) { processed, total -> progressUpdates += processed to total }

        assertThat(progressUpdates).isNotEmpty()
        assertThat(progressUpdates.map { it.second }.distinct()).containsExactly(2)
        assertThat(progressUpdates.all { (processed, total) -> processed <= total }).isTrue()
        assertThat(progressUpdates.last().first).isEqualTo(2)
    }

    @Test
    fun `an Amazon shipped email with no tracking number creates a package keyed by order and shipment id`() = runTest {
        val email = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 2 items: 3D Printing Supplies",
            bodyPlainText = """
                Order #
                111-1234567-1234567
                Track package
                https://www.amazon.com/progress-tracker/package?_encoding=UTF8&orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123&vt=NOTIFICATIONS
            """.trimIndent(),
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(fullScanIds = listOf(email.id), fullScanHistoryId = "100", fullMessagesById = mapOf(email.id to email)),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.packagesCreated).isEqualTo(1)
        val created = packageRepo.packages.single()
        assertThat(created.productName).isEqualTo("3D Printing Supplies")
        assertThat(created.orderNumber).isEqualTo("111-1234567-1234567")
        assertThat(created.normalizedStatus).isEqualTo(NormalizedStatus.IN_TRANSIT)
        assertThat(created.trackingNumbers.single().carrier).isEqualTo(Carrier.AMAZON_ORDER)
        assertThat(created.externalTrackingUrl).contains("shipmentId=ShipID123")
    }

    @Test
    fun `a second Amazon email for the same shipment updates status instead of creating a duplicate package`() = runTest {
        val shipped = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
            receivedAtEpochMillis = 1_700_000_000_000L,
        )
        val outForDelivery = testEmail(
            id = "msg-2",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Your Amazon package is out for delivery",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
            receivedAtEpochMillis = 1_700_000_001_000L,
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(
                fullScanIds = listOf(shipped.id, outForDelivery.id),
                fullScanHistoryId = "100",
                fullMessagesById = mapOf(shipped.id to shipped, outForDelivery.id to outForDelivery),
            ),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
        val pkg = packageRepo.packages.single()
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.OUT_FOR_DELIVERY)
        assertThat(pkg.trackingNumbers).hasSize(1)
    }

    @Test
    fun `a second Amazon email that advances status is returned as a notifiable status change`() = runTest {
        val shipped = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
            receivedAtEpochMillis = 1_700_000_000_000L,
        )
        val outForDelivery = testEmail(
            id = "msg-2",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Your Amazon package is out for delivery",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
            receivedAtEpochMillis = 1_700_000_001_000L,
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(
                fullScanIds = listOf(shipped.id, outForDelivery.id),
                fullScanHistoryId = "100",
                fullMessagesById = mapOf(shipped.id to shipped, outForDelivery.id to outForDelivery),
            ),
            packageRepository = packageRepo,
        )

        val result = useCase.scan(USER_ID)

        // The first (shipped/created) email has no prior status to transition from - only the
        // second (out-for-delivery) email is a real transition worth notifying.
        assertThat(result.statusChanges).hasSize(1)
        assertThat(result.statusChanges.single().newStatus).isEqualTo(NormalizedStatus.OUT_FOR_DELIVERY)
        assertThat(result.statusChanges.single().packageId).isEqualTo(packageRepo.packages.single().id)
    }

    @Test
    fun `an Amazon email naming a real tracking number attaches it to the existing order's package`() = runTest {
        val shipped = testEmail(
            id = "msg-1",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Shipped 1 item: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nhttps://www.amazon.com/progress-tracker/package?orderId=111-1234567-1234567&packageIndex=0&shipmentId=ShipID123",
            receivedAtEpochMillis = 1_000L,
        )
        val withCarrierNumber = testEmail(
            id = "msg-2",
            senderEmail = "shipment-tracking@amazon.com",
            subject = "Your package has left the customs facility: Phone Case",
            bodyPlainText = "Order #\n111-1234567-1234567\nTracking Number: LP00123456789012",
            receivedAtEpochMillis = 2_000L,
        )
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = FakeMailSource(
                fullScanIds = listOf(shipped.id, withCarrierNumber.id),
                fullScanHistoryId = "100",
                fullMessagesById = mapOf(shipped.id to shipped, withCarrierNumber.id to withCarrierNumber),
            ),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
        val pkg = packageRepo.packages.single()
        assertThat(pkg.trackingNumbers.map { it.value }).containsExactly("AMZN-111-1234567-1234567-ShipID123", "LP00123456789012")
    }

    private fun aliExpressOrder(id: String, stage: String, at: Long, order: String = "1124000000000001") = testEmail(
        id = id,
        senderEmail = "transaction@notice.aliexpress.com",
        senderName = "AliExpress",
        subject = "Order $order: $stage",
        bodyHtml = "<p>Your order $order</p><a href='https://www.aliexpress.com/'>Track order</a><p>Desk Lamp</p><p>x1</p>" +
            "<img src=\"https://ae01.alicdn.com/kf/lamp.jpg\"/><p>Order total</p>",
        receivedAtEpochMillis = at,
    )

    private fun aliExpressParcel(id: String, number: String, at: Long, vararg orders: String) = testEmail(
        id = id,
        senderEmail = "transaction@notice.aliexpress.com",
        senderName = "AliExpress",
        subject = "Package $number has an update",
        bodyHtml = "<a href=\"https://a.example/x?o_ids=${orders.joinToString(",")}\">Track</a>",
        receivedAtEpochMillis = at,
    )

    private fun sourceOf(vararg emails: EmailMessage) =
        FakeMailSource(fullScanIds = emails.map { it.id }, fullScanHistoryId = "100", fullMessagesById = emails.associateBy { it.id })

    @Test
    fun `an AliExpress order with no tracking number opens one package that follows the order's emails`() = runTest {
        val packageRepo = FakePackageRepository()
        val suggestionRepo = FakeSuggestionRepository()
        val useCase = buildUseCase(
            mailSource = sourceOf(aliExpressOrder("m1", "order confirmed", 1_000L), aliExpressOrder("m2", "order shipped", 2_000L)),
            packageRepository = packageRepo,
            suggestionRepository = suggestionRepo,
        )

        val result = useCase.scan(USER_ID)

        assertThat(result.packagesCreated).isEqualTo(1)
        assertThat(suggestionRepo.suggestions).isEmpty()
        val pkg = packageRepo.packages.single()
        assertThat(pkg.productName).isEqualTo("Desk Lamp")
        assertThat(pkg.orderNumber).isEqualTo("1124000000000001")
        assertThat(pkg.storeId).isEqualTo("aliexpress")
        assertThat(pkg.productImageLocalPath).isNotNull()
        assertThat(pkg.trackingNumbers.single().carrier).isEqualTo(Carrier.STORE_ORDER)
        assertThat(pkg.normalizedStatus).isEqualTo(NormalizedStatus.IN_TRANSIT)
    }

    @Test
    fun `the real tracking number joins the order's package instead of opening a second one`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = sourceOf(
                aliExpressOrder("m1", "order confirmed", 1_000L),
                aliExpressParcel("m2", "RS9876543210Q", 2_000L, "1124000000000001"),
            ),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        val pkg = packageRepo.packages.single()
        assertThat(pkg.trackingNumbers.map { it.value }).containsExactly("ORDER:ALIEXPRESS:1124000000000001", "RS9876543210Q")
        assertThat(pkg.productName).isEqualTo("Desk Lamp")
    }

    @Test
    fun `two orders shipped in one parcel end up as one package`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = sourceOf(
                aliExpressOrder("m1", "order confirmed", 1_000L, "1124000000000001"),
                aliExpressOrder("m2", "order confirmed", 1_100L, "1124000000000002"),
                aliExpressParcel("m3", "RS9876543210Q", 2_000L, "1124000000000001", "1124000000000002"),
            ),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages.single().trackingNumbers.map { it.value })
            .containsExactly("ORDER:ALIEXPRESS:1124000000000001", "ORDER:ALIEXPRESS:1124000000000002", "RS9876543210Q")
    }

    @Test
    fun `an order email arriving after its parcel is already tracked opens nothing new`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(
            mailSource = sourceOf(
                aliExpressParcel("m1", "RS9876543210Q", 1_000L, "1124000000000001"),
                aliExpressOrder("m2", "how did it go?", 9_000L),
            ),
            packageRepository = packageRepo,
        )

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages).hasSize(1)
    }

    @Test
    fun `a review request for an unknown order creates nothing`() = runTest {
        val packageRepo = FakePackageRepository()
        val useCase = buildUseCase(mailSource = sourceOf(aliExpressOrder("m1", "how did it go?", 1_000L)), packageRepository = packageRepo)

        useCase.scan(USER_ID)

        assertThat(packageRepo.packages).isEmpty()
    }

    @Test
    fun `an unrecognized store's order becomes one suggestion, not a package`() = runTest {
        fun email(id: String) = testEmail(
            id = id,
            senderEmail = "orders@smallshop.example",
            senderName = "Small Shop",
            subject = "Order confirmation",
            bodyPlainText = "Order number: 21874. Shipping address: hidden",
        )
        val packageRepo = FakePackageRepository()
        val suggestionRepo = FakeSuggestionRepository()
        val useCase = buildUseCase(mailSource = sourceOf(email("m1"), email("m2")), packageRepository = packageRepo, suggestionRepository = suggestionRepo)

        val result = useCase.scan(USER_ID)

        assertThat(result.suggestionsCreated).isEqualTo(1)
        assertThat(packageRepo.packages).isEmpty()
        val suggestion = suggestionRepo.suggestions.single()
        assertThat(suggestion.carrier).isEqualTo(Carrier.STORE_ORDER)
        assertThat(suggestion.snippet).isEqualTo("Small Shop\nOrder confirmation")
    }

    private fun buildUseCase(
        mailSource: MailSource,
        packageRepository: PackageRepository = FakePackageRepository(),
        suggestionRepository: SuggestionRepository = FakeSuggestionRepository(),
        scannedEmailRepository: ScannedEmailRepository = FakeScannedEmailRepository(),
        syncStateRepository: SyncStateRepository = FakeSyncStateRepository(),
        scanProgressRepository: ScanProgressRepository = FakeScanProgressRepository(),
        trackingEventRepository: TrackingEventRepository = FakeTrackingEventRepository(),
    ): ScanMailboxUseCase = ScanMailboxUseCase(
        mailSource = mailSource,
        detector = DefaultTrackingNumberDetector(),
        packageRepository = packageRepository,
        suggestionRepository = suggestionRepository,
        scannedEmailRepository = scannedEmailRepository,
        syncStateRepository = syncStateRepository,
        scanProgressRepository = scanProgressRepository,
        imageCacheRepository = FakeImageCacheRepository(),
        trackingEventRepository = trackingEventRepository,
        timeProvider = object : TimeProvider {
            override fun nowEpochMillis(): Long = 1_700_000_000_000L
        },
    )

    private class FakeTrackingEventRepository : TrackingEventRepository {
        val appendedEvents = mutableListOf<Pair<Long, TrackingEventData>>()

        override fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>> = flowOf(emptyList())
        override suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>) {
            events.forEach { appendedEvents += trackingNumberId to it }
        }
        override suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long? = null
        override suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData? = null
    }

    private class FakeMailSource(
        private val fullScanIds: List<String> = emptyList(),
        private val fullScanHistoryId: String? = null,
        private val incremental: MailIdListResult? = null,
        private val fullMessagesById: Map<String, EmailMessage> = emptyMap(),
        stubsById: Map<String, EmailMessage>? = null,
    ) : MailSource {
        var fullScanCallCount = 0
        var fetchFullMessagesCallCount = 0

        // Metadata-only stubs default to "subject/sender kept, body stripped", mirroring what a
        // real format=metadata Gmail response looks like once mapped to EmailMessage.
        private val stubs: Map<String, EmailMessage> = stubsById
            ?: fullMessagesById.mapValues { (_, email) -> email.copy(bodyPlainText = "", bodyHtml = "") }

        override suspend fun listRecentMessageIds(sinceEpochMillis: Long): MailIdListResult {
            fullScanCallCount++
            return MailIdListResult(fullScanIds, fullScanHistoryId, historyExpired = false)
        }

        override suspend fun listMessageIdsSinceHistoryId(historyId: String): MailIdListResult =
            incremental ?: MailIdListResult(emptyList(), historyId, historyExpired = false)

        override suspend fun fetchMessageStubs(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> {
            val results = messageIds.mapNotNull { stubs[it] }
            results.forEach { onFetched(it) }
            return results
        }

        override suspend fun fetchFullMessages(messageIds: List<String>, onFetched: suspend (EmailMessage) -> Unit): List<EmailMessage> {
            fetchFullMessagesCallCount += messageIds.size
            val results = messageIds.mapNotNull { fullMessagesById[it] }
            results.forEach { onFetched(it) }
            return results
        }

        override suspend fun searchMessageIds(terms: List<String>, sinceEpochMillis: Long): List<String> = emptyList()
        override suspend fun searchMessageIdsFromSenders(senderDomains: List<String>, sinceEpochMillis: Long): List<String> = emptyList()
    }

    private class FakePackageRepository : PackageRepository {
        val packages = mutableListOf<Package>()
        private var nextId = 1L
        private var nextTrackingId = 1L

        override fun observeActive(userId: String): Flow<List<Package>> = flowOf(packages.filter { !it.isArchived })
        override fun observeArchived(userId: String): Flow<List<Package>> = flowOf(packages.filter { it.isArchived })
        override fun observeById(id: Long): Flow<Package?> = flowOf(packages.firstOrNull { it.id == id })

        override suspend fun getAllActive(userId: String): List<Package> = packages.filter { !it.isArchived }
        override suspend fun getAll(userId: String): List<Package> = packages

        override suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package? =
            packages.firstOrNull { it.storeId == storeId && it.orderNumber == orderNumber }

        override suspend fun findByTrackingNumber(value: String): Package? =
            packages.firstOrNull { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun trackingNumberExists(value: String): Boolean =
            packages.any { pkg -> pkg.trackingNumbers.any { it.value == value } }

        override suspend fun findTrackingNumberId(value: String): Long? =
            packages.firstNotNullOfOrNull { pkg -> pkg.trackingNumbers.firstOrNull { it.value == value }?.id }

        override suspend fun getIncomplete(userId: String): List<Package> =
            packages.filter { !it.isArchived && (it.productName.isNullOrBlank() || it.productImageLocalPath == null) }

        override suspend fun create(
            userId: String,
            productName: String?,
            storeId: String?,
            orderNumber: String?,
            productImageLocalPath: String?,
            sourceEmailMessageId: String?,
            createdAtEpochMillis: Long,
            initialTrackingNumber: String,
            initialCarrier: Carrier,
            initialNormalizedStatus: NormalizedStatus,
            externalTrackingUrl: String?,
        ): Long {
            val id = nextId++
            packages += Package(
                id = id,
                userId = userId,
                productName = productName,
                storeId = storeId,
                orderNumber = orderNumber,
                productImageLocalPath = productImageLocalPath,
                normalizedStatus = initialNormalizedStatus,
                isArchived = false,
                isStale = false,
                createdAtEpochMillis = createdAtEpochMillis,
                lastUpdateAtEpochMillis = createdAtEpochMillis,
                lastUpdateDescription = null,
                sourceEmailMessageId = sourceEmailMessageId,
                trackingNumbers = listOf(
                    TrackingNumberRecord(nextTrackingId++, initialTrackingNumber, initialCarrier, createdAtEpochMillis),
                ),
                externalTrackingUrl = externalTrackingUrl,
            )
            return id
        }

        override suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers + TrackingNumberRecord(nextTrackingId++, value, carrier, addedAtEpochMillis),
            )
        }

        override suspend fun setTrackerId(trackingNumberId: Long, providerId: String, trackerId: String) {
            val index = packages.indexOfFirst { pkg -> pkg.trackingNumbers.any { it.id == trackingNumberId } }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                trackingNumbers = existing.trackingNumbers.map {
                    if (it.id == trackingNumberId) it.copy(trackerId = trackerId, providerId = providerId) else it
                },
            )
        }

        override suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier) = Unit

        override suspend fun updateDetails(
            packageId: Long,
            productName: String?,
            storeId: String?,
            orderNumber: String?,
            productImageLocalPath: String?,
            externalTrackingUrl: String?,
        ) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            val existing = packages[index]
            packages[index] = existing.copy(
                productName = productName ?: existing.productName,
                storeId = storeId ?: existing.storeId,
                orderNumber = orderNumber ?: existing.orderNumber,
                productImageLocalPath = productImageLocalPath ?: existing.productImageLocalPath,
                externalTrackingUrl = externalTrackingUrl ?: existing.externalTrackingUrl,
            )
        }

        override suspend fun updateProductNameManually(packageId: Long, productName: String) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(productName = productName)
        }

        override suspend fun clearProductImage(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(productImageLocalPath = null)
        }

        override suspend fun markRegisteredForTracking(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isRegisteredForTracking = true)
        }

        override suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(
                normalizedStatus = normalizedStatus,
                lastUpdateDescription = lastUpdateDescription,
                lastUpdateAtEpochMillis = lastUpdateAtEpochMillis,
            )
        }

        override suspend fun markStale(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isStale = true, normalizedStatus = NormalizedStatus.STALE)
        }

        override suspend fun resumeTracking(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isStale = false)
        }

        override suspend fun archive(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isArchived = true)
        }

        override suspend fun unarchive(packageId: Long) {
            val index = packages.indexOfFirst { it.id == packageId }
            if (index == -1) return
            packages[index] = packages[index].copy(isArchived = false)
        }

        override suspend fun delete(packageId: Long) {
            packages.removeAll { it.id == packageId }
        }
    }

    private class FakeSuggestionRepository : SuggestionRepository {
        val suggestions = mutableListOf<Suggestion>()
        val rejected = mutableSetOf<String>()
        private var nextId = 1L

        override fun observePending(userId: String): Flow<List<Suggestion>> = flowOf(suggestions)
        override suspend fun getPending(userId: String): List<Suggestion> = suggestions.toList()
        override suspend fun isRejected(userId: String, value: String): Boolean = value in rejected
        override suspend fun existsPendingOrApproved(userId: String, value: String): Boolean =
            suggestions.any { it.trackingNumberValue == value }
        override suspend fun getById(suggestionId: Long): Suggestion? = suggestions.find { it.id == suggestionId }

        override suspend fun create(
            userId: String,
            value: String,
            carrier: Carrier,
            storeId: String?,
            sourceEmailMessageId: String,
            snippet: String,
            createdAtEpochMillis: Long,
        ): Long {
            val id = nextId++
            suggestions += Suggestion(id, value, carrier, storeId, sourceEmailMessageId, snippet, createdAtEpochMillis)
            return id
        }

        override suspend fun markApproved(suggestionId: Long) {
            suggestions.removeAll { it.id == suggestionId }
        }

        override suspend fun markRejected(suggestionId: Long) {
            suggestions.firstOrNull { it.id == suggestionId }?.let { rejected += it.trackingNumberValue }
            suggestions.removeAll { it.id == suggestionId }
        }

        override suspend fun updateStoreId(suggestionId: Long, storeId: String) {
            val index = suggestions.indexOfFirst { it.id == suggestionId }
            if (index >= 0) suggestions[index] = suggestions[index].copy(storeId = storeId)
        }
    }

    private class FakeScannedEmailRepository : ScannedEmailRepository {
        val scanned = mutableSetOf<String>()
        override suspend fun isScanned(messageId: String): Boolean = messageId in scanned
        override suspend fun markScanned(messageId: String, userId: String, scannedAtEpochMillis: Long) {
            scanned += messageId
        }
    }

    private class FakeSyncStateRepository : SyncStateRepository {
        var historyId: String? = null
        var lastSyncAt: Long? = null
        override suspend fun getLastHistoryId(userId: String): String? = historyId
        override suspend fun setLastHistoryId(userId: String, historyId: String) {
            this.historyId = historyId
        }
        override suspend fun getLastSyncAtEpochMillis(userId: String): Long? = lastSyncAt
        override suspend fun setLastSyncAtEpochMillis(userId: String, epochMillis: Long) {
            lastSyncAt = epochMillis
        }
    }

    private class FakeScanProgressRepository : ScanProgressRepository {
        val pending = mutableMapOf<String, MutableList<String>>()
        private val totals = mutableMapOf<String, Int>()

        override suspend fun getPendingMessageIds(userId: String): List<String> = pending[userId]?.toList() ?: emptyList()
        override suspend fun setPendingMessageIds(userId: String, ids: List<String>) {
            pending[userId] = ids.toMutableList()
        }
        override suspend fun removePendingMessageId(userId: String, id: String) {
            pending[userId]?.remove(id)
        }
        override suspend fun getTotalCount(userId: String): Int = totals[userId] ?: 0
        override suspend fun setTotalCount(userId: String, total: Int) {
            totals[userId] = total
        }
        override suspend fun clear(userId: String) {
            pending.remove(userId)
            totals.remove(userId)
        }
    }

    private class FakeImageCacheRepository : ImageCacheRepository {
        override suspend fun downloadAndCache(imageUrl: String): String? = "cached:$imageUrl"
        override suspend fun isValidProductImage(localPath: String): Boolean = true
    }
}
