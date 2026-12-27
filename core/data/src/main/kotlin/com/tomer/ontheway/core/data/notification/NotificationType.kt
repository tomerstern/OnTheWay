package com.tomer.ontheway.core.data.notification

/** The 8 notification types (SPEC.md section 8), each its own channel with its own on/off toggle. */
enum class NotificationType(val channelId: String) {
    NEW_PACKAGE("new_package"),
    NEW_SUGGESTION("new_suggestion"),
    IN_TRANSIT("in_transit"),
    ARRIVED_OR_CUSTOMS("arrived_or_customs"),
    OUT_FOR_DELIVERY("out_for_delivery"),
    READY_FOR_PICKUP("ready_for_pickup"),
    DELIVERED("delivered"),
    PROBLEM("problem"),
}
