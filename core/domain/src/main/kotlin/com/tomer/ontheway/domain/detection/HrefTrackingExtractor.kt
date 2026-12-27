package com.tomer.ontheway.domain.detection

/**
 * Pulls candidate tracking-number values out of link query parameters, e.g.
 * `...?trackingNumber=LP00123456789012` or `...#nums=LP00123456789012,1Z999AA10123456784`
 * (SPEC.md section 5.1).
 */
object HrefTrackingExtractor {
    /** Also used by [DefaultTrackingNumberDetector] to drop a number it finds glued to `paramName=` in plain
     * visible text (e.g. a raw URL shown as a clickable link) - the same "only a known tracking param counts" rule. */
    val interestingParamNames = setOf(
        "tracking", "trackingnumber", "trackingno", "trackingnum", "tracknumber",
        "trknum", "nums", "waybill", "awb", "track", "barcode", "itemcode",
    )

    /** [href] is a raw `href` attribute value; query params may appear after '?' or after '#'. */
    fun extractValues(href: String): List<String> {
        val queryLike = href.substringAfter('?', "") + "&" + href.substringAfter('#', "")
        if (queryLike.isBlank()) return emptyList()
        val results = mutableListOf<String>()
        for (pair in queryLike.split('&', ';')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx).lowercase()
            if (key !in interestingParamNames) continue
            val decoded = percentDecode(pair.substring(idx + 1))
            results += decoded.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }
        }
        return results
    }

    /** Minimal percent-decoder using only kotlin.text (no java.net.*) to stay KMP-portable. */
    private fun percentDecode(value: String): String {
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c == '%' && i + 2 < value.length -> {
                    val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        bytes.add(hex.toByte())
                        i += 3
                    } else {
                        bytes.add(c.code.toByte())
                        i += 1
                    }
                }
                c == '+' -> {
                    bytes.add(' '.code.toByte())
                    i += 1
                }
                else -> {
                    for (b in c.toString().encodeToByteArray()) bytes.add(b)
                    i += 1
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }
}
