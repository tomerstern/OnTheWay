package com.tomer.ontheway.domain.model

/**
 * The value stored in place of a tracking number for an order that doesn't have one yet
 * ([Carrier.STORE_ORDER]): "ORDER:<store id or sender domain>:<order number>". Scoped by store
 * because order numbers are only unique within the store that issued them. ':' never appears in a
 * real tracking number, so it can't be mistaken for one.
 */
object StoreOrderReference {
    private const val PREFIX = "ORDER:"

    fun value(storeKey: String, orderNumber: String): String = "$PREFIX${storeKey.uppercase()}:${orderNumber.uppercase()}"

    /** The bare order number out of a [value], or null when this is an ordinary tracking number. */
    fun orderNumberOf(value: String): String? =
        value.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.substringAfter(':')
}
