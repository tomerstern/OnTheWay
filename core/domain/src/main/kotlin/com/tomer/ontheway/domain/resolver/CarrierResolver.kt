package com.tomer.ontheway.domain.resolver

import com.tomer.ontheway.domain.model.Carrier

/** Identifies the carrier of a bare tracking number by pattern/prefix (SPEC.md section 7). */
interface CarrierResolver {
    fun resolve(trackingNumber: String): Carrier

    /**
     * True when [trackingNumber] matches a known, high-confidence tracking-number shape, even if
     * [resolve] itself would return [Carrier.UNKNOWN] for it - some real shapes (e.g. the
     * AliExpress/Cainiao-to-Israel "RS...Y"/"RU...Z" format) are deliberately carrier-UNKNOWN
     * because the shape alone doesn't say which carrier handles it, not because the shape is
     * unrecognized. A caller that only wants "does this look like a tracking number at all"
     * (clipboard detection, SPEC.md section 6) must use this, not `resolve(...) != UNKNOWN`,
     * or every carrier-UNKNOWN-by-design shape is wrongly treated as unrecognized.
     */
    fun looksLikeTrackingNumber(trackingNumber: String): Boolean
}
