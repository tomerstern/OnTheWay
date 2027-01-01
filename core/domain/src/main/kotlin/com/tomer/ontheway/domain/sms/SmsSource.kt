package com.tomer.ontheway.domain.sms

data class SmsMessage(val sender: String, val body: String, val receivedAtEpochMillis: Long)

/** Reads the phone's text messages (implemented by :core:data). */
interface SmsSource {
    /** Received messages newer than [sinceEpochMillis], oldest first. Empty when the user hasn't granted access. */
    suspend fun receivedSince(sinceEpochMillis: Long): List<SmsMessage>
}
