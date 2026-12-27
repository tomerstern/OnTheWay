package com.tomer.ontheway.domain.model

/**
 * Platform-independent view of an email, produced by a [com.tomer.ontheway.domain.mail.MailSource]
 * implementation (e.g. GmailMailSource maps Gmail API responses into this shape).
 */
data class EmailMessage(
    val id: String,
    val subject: String,
    val senderEmail: String,
    val senderName: String,
    val bodyPlainText: String,
    val bodyHtml: String,
    val receivedAtEpochMillis: Long,
)
