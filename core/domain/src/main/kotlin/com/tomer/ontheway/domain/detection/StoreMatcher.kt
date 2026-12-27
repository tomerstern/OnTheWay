package com.tomer.ontheway.domain.detection

import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.StoreDefinition

/** Identifies the sender's store/carrier from [KnownStores] (SPEC.md section 5.3). */
object StoreMatcher {
    fun match(senderEmail: String, senderName: String): StoreDefinition? {
        val emailLower = senderEmail.lowercase()
        val nameLower = senderName.lowercase()
        return KnownStores.all.firstOrNull { store ->
            store.senderDomains.any { domain -> emailLower.contains(domain.lowercase()) } ||
                store.senderNameContains.any { hint -> nameLower.contains(hint.lowercase()) }
        }
    }

    /**
     * Scans free text (e.g. a Ship24 tracking event's description, which can say something like
     * "shipped from Amazon") for a known **store** name - deliberately never matches a carrier,
     * since a carrier's name appearing in event text says who is delivering it, not who it was
     * bought from.
     */
    fun matchStoreInText(text: String): StoreDefinition? {
        val lower = text.lowercase()
        return KnownStores.all.firstOrNull { store ->
            store.category == StoreCategory.STORE && store.senderNameContains.any { hint -> lower.contains(hint.lowercase()) }
        }
    }

    /**
     * Scans free text for a known **carrier** name explicitly mentioned next to a tracking number
     * (e.g. "...via FedEx", "משלוח ... בר כל הארץ") - the counterpart to [matchStoreInText], used so
     * an ambiguous bare-digit pattern's carrier guess can be confirmed by the email actually naming
     * that carrier, not just by sender domain (SPEC.md section 5.1: a bare-digit number must never
     * be labeled a specific carrier on pattern shape alone).
     */
    fun matchCarrierInText(text: String): StoreDefinition? {
        val lower = text.lowercase()
        return KnownStores.all.firstOrNull { store ->
            store.category == StoreCategory.CARRIER && store.senderNameContains.any { hint -> lower.contains(hint.lowercase()) }
        }
    }
}
