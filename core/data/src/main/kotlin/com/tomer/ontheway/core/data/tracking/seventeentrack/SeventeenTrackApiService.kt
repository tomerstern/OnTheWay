package com.tomer.ontheway.core.data.tracking.seventeentrack

import retrofit2.http.Body
import retrofit2.http.POST

/**
 * 17TRACK API v2.4 (SPEC.md section 7 Phase 7), base URL set in NetworkModule. Both endpoints take
 * a top-level JSON array (not a wrapped object) per the live docs - up to 40 items per request,
 * though this app only ever sends one shipment at a time per call site here.
 */
interface SeventeenTrackApiService {

    @POST("track/v2.4/register")
    suspend fun register(@Body items: List<SeventeenTrackRegisterItem>): SeventeenTrackRegisterResponse

    @POST("track/v2.4/gettrackinfo")
    suspend fun getTrackInfo(@Body items: List<SeventeenTrackQueryItem>): SeventeenTrackGetTrackInfoResponse
}
