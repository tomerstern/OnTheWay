package com.tomer.ontheway.domain.model

/**
 * Extensible registry of known stores and carrier-senders (SPEC.md section 5.3). To add a store,
 * add an entry here and append it to [all] - nothing else needs to change.
 */
object KnownStores {
    val ALIEXPRESS = StoreDefinition(
        id = "aliexpress",
        displayName = "AliExpress",
        category = StoreCategory.STORE,
        senderDomains = listOf("aliexpress.com"),
        senderNameContains = listOf("aliexpress"),
    )
    val AMAZON = StoreDefinition(
        id = "amazon",
        displayName = "Amazon",
        category = StoreCategory.STORE,
        senderDomains = listOf("amazon.com", "amazon.co.uk", "amazon.de"),
        senderNameContains = listOf("amazon"),
    )
    val TEMU = StoreDefinition(
        id = "temu",
        displayName = "Temu",
        category = StoreCategory.STORE,
        senderDomains = listOf("temu.com"),
        senderNameContains = listOf("temu"),
    )
    val SHEIN = StoreDefinition(
        id = "shein",
        displayName = "Shein",
        category = StoreCategory.STORE,
        senderDomains = listOf("shein.com", "sheinnotice.com"),
        senderNameContains = listOf("shein"),
    )
    val IHERB = StoreDefinition(
        id = "iherb",
        displayName = "iHerb",
        category = StoreCategory.STORE,
        senderDomains = listOf("iherb.com"),
        senderNameContains = listOf("iherb"),
    )
    val EBAY = StoreDefinition(
        id = "ebay",
        displayName = "eBay",
        category = StoreCategory.STORE,
        senderDomains = listOf("ebay.com"),
        senderNameContains = listOf("ebay"),
    )
    val KSP = StoreDefinition(
        id = "ksp",
        displayName = "KSP",
        category = StoreCategory.STORE,
        senderDomains = listOf("ksp.co.il"),
        senderNameContains = listOf("ksp"),
    )
    val ISRAEL_POST = StoreDefinition(
        id = "israel_post",
        displayName = "דואר ישראל",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("israelpost.co.il", "postil.com", "postil.co.il"),
        senderNameContains = listOf("israel post", "דואר ישראל"),
        carrier = Carrier.ISRAEL_POST,
    )
    val UPS = StoreDefinition(
        id = "ups",
        displayName = "UPS",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("ups.com"),
        senderNameContains = listOf("ups"),
        carrier = Carrier.UPS,
    )
    val DHL = StoreDefinition(
        id = "dhl",
        displayName = "DHL",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("dhl.com"),
        senderNameContains = listOf("dhl"),
        carrier = Carrier.DHL,
    )
    val FEDEX = StoreDefinition(
        id = "fedex",
        displayName = "FedEx",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("fedex.com"),
        senderNameContains = listOf("fedex"),
        carrier = Carrier.FEDEX,
    )
    val CHEETAH = StoreDefinition(
        id = "cheetah",
        displayName = "Cheetah",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("cheetah.co.il"),
        senderNameContains = listOf("cheetah", "צ'יטה"),
    )
    val HFD = StoreDefinition(
        id = "hfd",
        displayName = "HFD",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("hfd.co.il"),
        senderNameContains = listOf("hfd"),
    )
    val CAINIAO = StoreDefinition(
        id = "cainiao",
        displayName = "Cainiao",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("cainiao.com"),
        senderNameContains = listOf("cainiao"),
    )
    val BAR_LTD = StoreDefinition(
        id = "bar_ltd",
        displayName = "בר הפצה",
        category = StoreCategory.CARRIER,
        senderDomains = listOf("bar-ltd.co.il"),
        senderNameContains = listOf("בר הפצה", "בר כל הארץ"),
        carrier = Carrier.BAR_LTD,
    )

    val all: List<StoreDefinition> = listOf(
        ALIEXPRESS, AMAZON, TEMU, SHEIN, IHERB, EBAY, KSP, ISRAEL_POST,
        UPS, DHL, FEDEX, CHEETAH, HFD, CAINIAO, BAR_LTD,
    )

    fun findById(id: String?): StoreDefinition? = id?.let { wanted -> all.firstOrNull { it.id == wanted } }
}
