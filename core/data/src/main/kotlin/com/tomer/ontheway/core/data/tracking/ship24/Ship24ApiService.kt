package com.tomer.ontheway.core.data.tracking.ship24

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Ship24 Tracking API (SPEC.md section 7), base URL set in NetworkModule. Both endpoints here are
 * tagged under the "per-shipment" plan in Ship24's live OpenAPI spec (docs.ship24.com/assets/
 * openapi/ship24-tracking-api.yaml) - creation is documented idempotent (a second POST for the
 * same trackingNumber never creates or bills a second Tracker). The combined "create and get
 * results" shortcut (`POST /public/v1/trackers/track`) and the per-call-only `/public/v1/tracking/
 * search` endpoint are deliberately not used here - this provider follows the plain per-shipment
 * shape instead: create once, then fetch by the trackerId that creation returned.
 */
interface Ship24ApiService {

    @POST("public/v1/trackers")
    suspend fun createTracker(@Body request: Ship24TrackerCreateRequest): Ship24CreateResponse

    @GET("public/v1/trackers/{trackerId}/results")
    suspend fun getTrackerResults(@Path("trackerId") trackerId: String): Ship24TrackResponse
}
