package com.tomer.ontheway.core.data.tracking.ship24

import kotlinx.serialization.Serializable

@Serializable
data class Ship24TrackerCreateRequest(val trackingNumber: String)

@Serializable
data class Ship24CreateResponse(val data: Ship24CreateData? = null)

@Serializable
data class Ship24CreateData(val tracker: Ship24Tracker? = null)

@Serializable
data class Ship24Tracker(val trackerId: String, val trackingNumber: String)

@Serializable
data class Ship24TrackResponse(val data: Ship24TrackData? = null)

@Serializable
data class Ship24TrackData(val trackings: List<Ship24Tracking> = emptyList())

@Serializable
data class Ship24Tracking(
    val tracker: Ship24Tracker? = null,
    val shipment: Ship24Shipment? = null,
    val events: List<Ship24Event> = emptyList(),
)

@Serializable
data class Ship24Shipment(
    val statusCode: String? = null,
    val statusCategory: String? = null,
    val statusMilestone: String? = null,
    val trackingNumbers: List<Ship24TrackingNumberRef> = emptyList(),
)

@Serializable
data class Ship24TrackingNumberRef(val tn: String)

@Serializable
data class Ship24Event(
    val occurrenceDatetime: String? = null,
    val location: String? = null,
    val status: String? = null,
    val statusCode: String? = null,
    val statusMilestone: String? = null,
    val courierCode: String? = null,
)
