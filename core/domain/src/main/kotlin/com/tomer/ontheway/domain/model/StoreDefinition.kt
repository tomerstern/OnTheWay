package com.tomer.ontheway.domain.model

/**
 * A known store or carrier that can send shipment emails. Used to identify the sender and pick
 * a display icon (SPEC.md section 5.3). The registry in [KnownStores] is the "configuration
 * file" the spec asks for - add an entry there to support a new store, no detector changes needed.
 */
data class StoreDefinition(
    val id: String,
    val displayName: String,
    val category: StoreCategory,
    val senderDomains: List<String> = emptyList(),
    val senderNameContains: List<String> = emptyList(),
    /**
     * Set only for a [StoreCategory.CARRIER] whose own tracking-number shape is ambiguous (ties to
     * a [Carrier] enum value a non-distinctive [com.tomer.ontheway.domain.detection.CarrierPattern]
     * can only guess at, never confirm by shape alone - see
     * [com.tomer.ontheway.domain.detection.DefaultTrackingNumberDetector]). Null for a STORE, and
     * for a CARRIER with no such ambiguity to resolve (Cheetah/HFD have no numeric pattern at all;
     * Cainiao's own LP/CN patterns are already distinctive).
     */
    val carrier: Carrier? = null,
)

/**
 * SPEC.md section 5.3 explicitly lists stores and carriers as separate categories. A carrier's
 * own notification email (e.g. Israel Post) must never be used as [com.tomer.ontheway.domain.model.Package.storeId]
 * - it identifies who is *delivering* the package, not who it was *bought from*.
 */
enum class StoreCategory { STORE, CARRIER }
