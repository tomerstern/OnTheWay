package com.tomer.ontheway.domain.model

/** Shipping carriers recognized by [com.tomer.ontheway.domain.resolver.CarrierResolver]. */
enum class Carrier {
    UPU_POST,
    UPS,
    FEDEX,
    DHL,
    USPS,
    AMAZON_LOGISTICS,
    CAINIAO,
    YANWEN,
    ISRAEL_POST,
    /**
     * בר הפצה / Bar Ltd (bar-ltd.co.il) - an Israeli local-distribution courier whose own shipment
     * numbers are a bare, ambiguous digit shape ([com.tomer.ontheway.domain.detection.TrackingPatterns.FEDEX_12]-
     * shaped by coincidence). Needs its own enum value so [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase]
     * can key its "never register with a provider that doesn't support this courier" rule off the
     * carrier, since [com.tomer.ontheway.domain.model.Package.storeId] deliberately never records a
     * carrier (see [StoreCategory.CARRIER]).
     */
    BAR_LTD,
    /** צ'יטה - set on a package opened from Cheetah's own text message (SPEC.md section 4.1). Followed by its messages only, never registered with a provider. */
    CHEETAH,
    /** HFD and its pickup-point service Epost - set from its own text messages, and treated like [CHEETAH]. */
    HFD,
    /** Parcel Home, Cainiao's pickup shops - set from its own text messages, and treated like [CHEETAH]. */
    PARCEL_HOME,
    /**
     * Not a real carrier - Amazon's own internal order+shipment reference, for an order whose
     * email never names an actual external carrier tracking number at all (confirmed against real
     * sample emails, test-emails/: the "Track package" link is Amazon's own login-gated
     * progress-tracker page, keyed by Amazon's order id and an internal shipment id, not a
     * conventional carrier shipment id). [com.tomer.ontheway.domain.detection.AmazonOrderEmailDetector]
     * is the only place this value is ever produced. Distinct from [AMAZON_LOGISTICS], which stays
     * reserved for a genuine `TBA\d{12}`-shaped tracking number (SPEC.md section 5.1) - a tracking
     * provider can plausibly track that one as a real courier; it can never track this one, so
     * [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] must tell the two apart.
     */
    AMAZON_ORDER,
    /** Not a real carrier either - any other store's order with no tracking number yet (SPEC.md section 5.2.2). The value is a [StoreOrderReference]. */
    STORE_ORDER,
    UNKNOWN,
    ;

    /** True when the "tracking number" is really a store's own order reference: never shown as a tracking number, never sent to a tracking provider. */
    val isOrderReference: Boolean get() = this == AMAZON_ORDER || this == STORE_ORDER
}
