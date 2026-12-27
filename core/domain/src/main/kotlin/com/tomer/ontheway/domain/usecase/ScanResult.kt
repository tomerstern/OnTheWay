package com.tomer.ontheway.domain.usecase

data class ScanResult(
    val emailsScanned: Int,
    val packagesCreated: Int,
    val trackingNumbersLinkedToExistingPackages: Int,
    val suggestionsCreated: Int,
    /** Set only when exactly one suggestion was created this scan - lets the notification deep-link
     * straight to it with Approve/Reject actions, instead of just an aggregate count. */
    val singleNewSuggestionId: Long? = null,
    /** Zero-provider-quota status changes detected directly from scanned emails (SPEC.md section
     * 7.1) - e.g. an Israel Post/Cainiao status email, or an Amazon order-status email - as opposed
     * to [RefreshResult.statusChanges], which come from the tracking provider. Both are notified the
     * same way by [com.tomer.ontheway.core.data.worker.ScanMailboxWorker]. */
    val statusChanges: List<PackageStatusChange> = emptyList(),
)
