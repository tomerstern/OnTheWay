package com.tomer.ontheway.core.data.gmail

import kotlinx.serialization.Serializable

@Serializable
data class GmailMessageListResponse(
    val messages: List<GmailMessageRef> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class GmailMessageRef(
    val id: String,
    val threadId: String? = null,
)

@Serializable
data class GmailMessageResponse(
    val id: String,
    val threadId: String? = null,
    val internalDate: String? = null,
    val labelIds: List<String> = emptyList(),
    val payload: GmailMessagePart? = null,
)

@Serializable
data class GmailMessagePart(
    val mimeType: String? = null,
    val filename: String? = null,
    val headers: List<GmailHeader> = emptyList(),
    val body: GmailMessagePartBody? = null,
    val parts: List<GmailMessagePart>? = null,
)

@Serializable
data class GmailHeader(
    val name: String,
    val value: String,
)

@Serializable
data class GmailMessagePartBody(
    val size: Int = 0,
    val data: String? = null,
)

@Serializable
data class GmailHistoryListResponse(
    val history: List<GmailHistoryRecord> = emptyList(),
    val nextPageToken: String? = null,
    val historyId: String? = null,
)

@Serializable
data class GmailHistoryRecord(
    val messagesAdded: List<GmailHistoryMessageAdded> = emptyList(),
)

@Serializable
data class GmailHistoryMessageAdded(
    val message: GmailMessageRef,
)

@Serializable
data class GmailProfileResponse(
    val emailAddress: String? = null,
    val historyId: String? = null,
)
