package com.tomer.ontheway.domain.detection

/**
 * Hebrew/English phrases used to adjust confidence around an otherwise-ambiguous tracking-number
 * match (SPEC.md section 5.1). Matching is simple case-insensitive substring search within a
 * window around the candidate token - this is a heuristic, not NLP.
 */
object ContextKeywords {
    val positiveEnglish: List<String> = listOf(
        "tracking number",
        "tracking no",
        "tracking id",
        "track your package",
        "track your order",
        "track your shipment",
        "track package",
        "has shipped",
        "shipped",
        "on its way",
        "out for delivery",
        "dispatched",
        "waybill",
        "awb",
    )

    val positiveHebrew: List<String> = listOf(
        "מספר מעקב",
        "מספר משלוח",
        "נשלח",
        "המשלוח בדרך",
        "בדרך אליך",
        "לעקוב אחרי המשלוח",
        "ניתן לעקוב",
        "מעקב אחר המשלוח",
        "יצא למשלוח",
        "השליח בדרך",
    )

    val negativeEnglish: List<String> = listOf(
        "order number",
        "order id",
        "order #",
        "invoice number",
        "invoice #",
        "coupon code",
        "promo code",
        "phone number",
        "reference number",
        // Address/postal context - a ZIP or suite number next to an address line is not a
        // tracking number, even when it happens to be 9-10 digits long.
        "zip code",
        "postal code",
        "p.o. box",
        "po box",
        "suite",
        "apt.",
        // Email footer/legal boilerplate - numbers there (unsubscribe ids, policy section
        // numbers, ...) are never tracking numbers.
        "unsubscribe",
        "privacy policy",
        "terms of service",
        "all rights reserved",
    )

    val negativeHebrew: List<String> = listOf(
        "מספר הזמנה",
        "מספר חשבונית",
        "קוד קופון",
        "מספר טלפון",
        "מספר לקוח",
        "מיקוד",
        "ת.ד.",
        "תא דואר",
        "להסרה מרשימת התפוצה",
        "כל הזכויות שמורות",
    )

    val allPositive: List<String> = positiveEnglish + positiveHebrew
    val allNegative: List<String> = negativeEnglish + negativeHebrew

    fun containsPositive(text: String): Boolean {
        val lower = text.lowercase()
        return allPositive.any { lower.contains(it.lowercase()) }
    }

    fun containsNegative(text: String): Boolean {
        val lower = text.lowercase()
        return allNegative.any { lower.contains(it.lowercase()) }
    }
}
