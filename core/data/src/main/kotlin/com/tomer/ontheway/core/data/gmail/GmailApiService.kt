package com.tomer.ontheway.core.data.gmail

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Gmail REST API (SPEC.md section 2), scope `gmail.readonly`. Base URL is set in NetworkModule.
 * Always operates on the signed-in user, hence the literal "me" path segments.
 */
interface GmailApiService {

    @GET("users/me/messages")
    suspend fun listMessages(
        @Query("q") query: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("maxResults") maxResults: Int = 100,
    ): GmailMessageListResponse

    @GET("users/me/messages/{id}")
    suspend fun getMessage(
        @Path("id") id: String,
        @Query("format") format: String = "full",
        @Query("metadataHeaders") metadataHeaders: List<String> = emptyList(),
    ): GmailMessageResponse

    @GET("users/me/history")
    suspend fun listHistory(
        @Query("startHistoryId") startHistoryId: String,
        @Query("historyTypes") historyTypes: String = "messageAdded",
        @Query("pageToken") pageToken: String? = null,
    ): GmailHistoryListResponse

    @GET("users/me/profile")
    suspend fun getProfile(): GmailProfileResponse
}
